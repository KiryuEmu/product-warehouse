package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.productwarehouse.agent.Models.*;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Opt-in LAN peer discovery. Devices exchange small signed UDP beacons that carry only public routing
 * metadata (node/network display names, advertise URLs, the public node certificate and a protocol
 * version). Discovery never establishes trust by itself: joining still requires an invite secret and
 * linking/associating a discovered node is confirmed over mTLS against the trusted network root.
 */
final class DiscoveryService {
    static final int DEFAULT_PORT = 18445;
    static final int TTL_SECONDS = 20;
    static final int SCAN_INTERVAL_SECONDS = 5;
    private static final int MAX_REQUEST_BYTES = 1024;
    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final int MAX_PEERS = 128;
    private static final long BEACON_MAX_SKEW_MS = 60_000;
    private static final long NONCE_TTL_MS = 30_000;
    private static final int RATE_LIMIT_PER_WINDOW = 30;
    private static final long RATE_WINDOW_MS = 5_000;
    private static final Pattern HEX = Pattern.compile("^[0-9a-f]{16,64}$");
    private static final Pattern HEX64 = Pattern.compile("^[0-9a-f]{64}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private record SeenPeer(String nodeId, String nodeCode, String nodeName, String role, String networkId,
                            String networkName, String networkFingerprint, String rootUrl, String advertiseUrl,
                            String certificateFingerprint, String protocolVersion, String address, int port,
                            long lastSeen, long expiresAt) {}

    private final AgentStore store;
    private final AgentStore.AgentConfig config;
    private final Path cacheFile;
    private final Object lifecycle = new Object();
    private final Object sendLock = new Object();
    private final Map<String, SeenPeer> peers = new ConcurrentHashMap<>();
    private final Map<String, Long> pendingNonces = new ConcurrentHashMap<>();
    private final Map<String, long[]> sourceHits = new ConcurrentHashMap<>();
    private volatile boolean enabled;
    private volatile boolean stopped;
    private DatagramSocket socket;
    private Thread receiver;
    private ScheduledExecutorService scheduler;

    DiscoveryService(AgentStore store) {
        this.store = store;
        this.config = store.config();
        this.cacheFile = config.dataDir().resolve("discovered.json");
        loadCache();
    }

    // ------------------------------------------------------------------ lifecycle

    void start() {
        synchronized (lifecycle) {
            if (stopped) return;
            if (config.discoveryEnabled() && config.discoveryPort() > 0) {
                enabled = true;
                open();
            }
        }
    }

    void stop() {
        synchronized (lifecycle) {
            stopped = true;
            enabled = false;
            close();
            peers.clear();
        }
    }

    private void open() {
        if (socket != null || config.discoveryPort() <= 0 || config.discoveryPort() > 65535) return;
        try {
            DatagramSocket s = new DatagramSocket(null);
            s.setReuseAddress(true);
            try { s.setOption(java.net.StandardSocketOptions.SO_REUSEPORT, true); }
            catch (Throwable ignored) { /* Windows does not support SO_REUSEPORT; SO_REUSEADDR is enough there */ }
            s.setBroadcast(true);
            s.bind(new InetSocketAddress(config.discoveryPort()));
            s.setSoTimeout(400);
            socket = s;
            receiver = new Thread(() -> receiveLoop(s), "pw-agent-discovery-rx");
            receiver.setDaemon(true);
            receiver.start();
            if (scheduler == null) {
                scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "pw-agent-discovery-tick");
                    t.setDaemon(true);
                    return t;
                });
                scheduler.scheduleWithFixedDelay(this::tick, 1, 2, TimeUnit.SECONDS);
            }
        } catch (IOException ex) {
            closeSocketOnly();
            throw AgentException.conflict("无法在 UDP 端口 " + config.discoveryPort() + " 启动局域网发现: " + ex.getMessage());
        }
    }

    private void close() {
        closeSocketOnly();
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    private void closeSocketOnly() {
        DatagramSocket s = socket;
        socket = null;
        if (s != null) s.close();
        receiver = null;
    }

    private void tick() {
        try {
            if (!enabled) return;
            pruneExpired();
            pruneNonces();
            sendDiscover();
            persistCache();
        } catch (Throwable ignored) { /* discovery must never kill the scheduler */ }
    }

    // ------------------------------------------------------------------ control-facing operations

    synchronized DiscoveryState state() {
        pruneExpired();
        long now = System.currentTimeMillis();
        String localFp = store.localNetworkFingerprint();
        String localNode = store.localNodeId();
        List<DiscoveryPeer> list = new ArrayList<>();
        for (SeenPeer p : peers.values()) {
            if (p.expiresAt() <= now) continue;
            boolean sameNetwork = localFp != null && localNode != null && !localNode.equals(p.nodeId())
                    && localFp.equals(p.networkFingerprint());
            boolean trusted = sameNetwork && store.isTrustedNode(p.nodeId(), p.certificateFingerprint());
            DiscoveryPeer view = toPeer(p, trusted ? "ASSOCIATED" : "DISCOVERED");
            if (trusted) store.ensureAssociation(view);
            list.add(view);
        }
        list.sort(Comparator.comparingLong(DiscoveryPeer::lastSeen).reversed().thenComparing(DiscoveryPeer::nodeCode));
        return new DiscoveryState(true, enabled, config.discoveryPort(), socket != null, TTL_SECONDS,
                SCAN_INTERVAL_SECONDS, List.copyOf(list));
    }

    synchronized DiscoveryState setEnabled(Boolean value) {
        synchronized (lifecycle) {
            if (Boolean.TRUE.equals(value)) {
                if (stopped) throw AgentException.conflict("认证助手正在停止，无法开启局域网发现");
                if (config.discoveryPort() <= 0 || config.discoveryPort() > 65535) {
                    throw AgentException.badRequest("未配置有效的发现端口");
                }
                enabled = true;
                open();
            } else {
                enabled = false;
                close();
                peers.clear();
                pendingNonces.clear();
                persistCache();
            }
        }
        return state();
    }

    synchronized DiscoveryState scanNow() {
        if (!enabled || socket == null) return state();
        pruneExpired();
        sendDiscover();
        long deadline = System.currentTimeMillis() + 1_400;
        int lastCount = peers.size();
        int stableTicks = 0;
        while (System.currentTimeMillis() < deadline) {
            try { Thread.sleep(100); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
            pruneExpired();
            int count = peers.size();
            if (count == lastCount) stableTicks++;
            else { lastCount = count; stableTicks = 0; }
            if (count > 0 && stableTicks >= 3) break;
        }
        persistCache();
        return state();
    }

    synchronized Status joinDiscovered(DiscoveryJoinRequest request) {
        if (request == null || request.inviteCode() == null || request.inviteCode().isBlank()) {
            throw AgentException.badRequest("加入已发现设备需要邀请码");
        }
        if (store.localNodeId() != null) throw AgentException.conflict("本节点已经加入网络，不能重复加入");
        pruneExpired();
        SeenPeer target = peers.get(request.nodeId() == null ? "" : request.nodeId().trim());
        if (target == null) throw AgentException.notFound("未发现该局域网设备，请先刷新发现列表");
        String rootUrl = "ROOT".equals(target.role()) ? target.advertiseUrl() : target.rootUrl();
        if (rootUrl == null || rootUrl.isBlank()) throw AgentException.badRequest("发现的设备未提供根节点地址");
        String nodeName = request.nodeName() == null ? "" : request.nodeName().trim();
        if (nodeName.isEmpty()) throw AgentException.badRequest("请填写本机设备名称");
        Status status;
        try {
            status = store.joinNetworkDiscovered(request.inviteCode(), nodeName, rootUrl, target.networkFingerprint());
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        DiscoveryState refreshed = scanAfterJoin();
        return status;
    }

    private DiscoveryState scanAfterJoin() {
        try { Thread.sleep(300); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        return state();
    }

    synchronized DiscoveryState associate(String nodeId) {
        pruneExpired();
        SeenPeer target = peers.get(nodeId == null ? "" : nodeId.trim());
        if (target == null) throw AgentException.notFound("未发现该局域网设备，请先刷新发现列表");
        store.associateDiscovered(target.nodeId(), target.advertiseUrl(), target.certificateFingerprint());
        return state();
    }

    synchronized List<AssociationRecord> associations() {
        return store.associations();
    }

    // ------------------------------------------------------------------ UDP send / receive

    private void sendDiscover() {
        if (socket == null || socket.isClosed()) return;
        String nonce = randomHex(16);
        pendingNonces.put(nonce, System.currentTimeMillis());
        ObjectNode request = Crypto.JSON.createObjectNode();
        request.put("v", Models.PROTOCOL_VERSION);
        request.put("type", "pw-lan-discover");
        request.put("nonce", nonce);
        byte[] bytes;
        try { bytes = Crypto.JSON.writeValueAsBytes(request); } catch (Exception ex) { return; }
        for (InetSocketAddress target : targets()) sendDatagram(bytes, target);
    }

    private void sendDatagram(byte[] bytes, InetSocketAddress target) {
        if (target == null || target.getAddress() == null) return;
        synchronized (sendLock) {
            DatagramSocket s = socket;
            if (s == null || s.isClosed()) return;
            try { s.send(new DatagramPacket(bytes, bytes.length, target.getAddress(), target.getPort())); }
            catch (IOException | RuntimeException ignored) { /* interface may be down or broadcast blocked */ }
        }
    }

    private List<InetSocketAddress> targets() {
        List<InetSocketAddress> result = new ArrayList<>();
        if (config.discoveryTargets() != null && !config.discoveryTargets().isEmpty()) {
            for (String raw : config.discoveryTargets()) {
                if (raw == null || raw.isBlank()) continue;
                String value = raw.trim();
                int port = config.discoveryPort();
                String host = value;
                int idx = value.lastIndexOf(':');
                if (idx > 0 && value.indexOf(':') == idx) {
                    try { port = Integer.parseInt(value.substring(idx + 1)); host = value.substring(0, idx); }
                    catch (NumberFormatException ignored) { /* treat whole value as host */ }
                }
                try { result.add(new InetSocketAddress(InetAddress.getByName(host), port)); }
                catch (Exception ignored) { /* skip unresolvable target */ }
            }
            return result;
        }
        int port = config.discoveryPort();
        try { result.add(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port)); } catch (Exception ignored) {}
        boolean anyBroadcast = false;
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nic = interfaces.nextElement();
                try {
                    if (!nic.isUp() || nic.isLoopback()) continue;
                    for (InterfaceAddress ia : nic.getInterfaceAddresses()) {
                        InetAddress broadcast = ia.getBroadcast();
                        if (broadcast != null) {
                            result.add(new InetSocketAddress(broadcast, port));
                            anyBroadcast = true;
                        }
                    }
                } catch (SocketException ignored) { /* skip interface */ }
            }
        } catch (SocketException ignored) { /* no interfaces visible */ }
        if (!anyBroadcast) {
            try { result.add(new InetSocketAddress(InetAddress.getByName("255.255.255.255"), port)); } catch (Exception ignored) {}
        }
        return result;
    }

    private void receiveLoop(DatagramSocket s) {
        byte[] buf = new byte[8192];
        while (!s.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buf, buf.length);
            try {
                s.receive(packet);
                if (packet.getLength() <= 0 || packet.getLength() > MAX_RESPONSE_BYTES) continue;
                byte[] data = Arrays.copyOfRange(packet.getData(), packet.getOffset(), packet.getOffset() + packet.getLength());
                handle(data, packet.getAddress(), packet.getPort(), s);
            } catch (SocketTimeoutException timeout) {
                /* poll closed state */
            } catch (IOException io) {
                if (s.isClosed()) break;
            } catch (Exception ignored) {
                /* malformed or hostile datagram: ignore without replying */
            }
        }
    }

    private void handle(byte[] data, InetAddress from, int fromPort, DatagramSocket s) throws Exception {
        JsonNode node = Crypto.JSON.readTree(data);
        if (node == null || !node.isObject()) return;
        String type = node.path("type").asText("");
        if ("pw-lan-discover".equals(type)) handleDiscover(node, data.length, from, fromPort, s);
        else if ("pw-lan-announce".equals(type)) handleAnnounce(node, from, fromPort);
    }

    private void handleDiscover(JsonNode node, int length, InetAddress from, int fromPort, DatagramSocket s) throws Exception {
        if (length > MAX_REQUEST_BYTES) return;
        if (!Models.PROTOCOL_VERSION.equals(node.path("v").asText())) return;
        String nonce = node.path("nonce").asText("");
        if (!HEX.matcher(nonce).matches()) return;
        if (!allowSource(from)) return;
        if (store.localNodeId() == null) return; // uninitialized nodes have nothing to advertise
        ObjectNode beacon = store.discoveryBeacon("pw-lan-announce", nonce);
        byte[] bytes = Crypto.JSON.writeValueAsBytes(beacon);
        if (bytes.length > MAX_RESPONSE_BYTES) return;
        synchronized (sendLock) {
            if (s.isClosed()) return;
            try { s.send(new DatagramPacket(bytes, bytes.length, from, fromPort)); } catch (IOException ignored) {}
        }
    }

    private void handleAnnounce(JsonNode node, InetAddress from, int fromPort) {
        try {
            if (!Models.PROTOCOL_VERSION.equals(reqText(node, "v", 8))) return;
            if (!Models.PROTOCOL_VERSION.equals(reqText(node, "protocolVersion", 8))) return;
            String nonce = reqText(node, "nonce", 64);
            if (!HEX.matcher(nonce).matches()) return;
            Long sentAt = pendingNonces.get(nonce);
            if (sentAt == null || System.currentTimeMillis() - sentAt > NONCE_TTL_MS) return;
            long ts = node.path("ts").asLong(0);
            long now = System.currentTimeMillis();
            if (ts <= 0 || Math.abs(now - ts) > BEACON_MAX_SKEW_MS) return;
            String nodeId = reqText(node, "nodeId", 64);
            String nodeCode = reqText(node, "nodeCode", 32);
            String nodeName = reqText(node, "nodeName", 80);
            String role = reqText(node, "role", 16);
            if (!"ROOT".equals(role) && !"MEMBER".equals(role)) return;
            String networkId = reqText(node, "networkId", 64);
            String networkName = reqText(node, "networkName", 80);
            String networkFingerprint = reqText(node, "networkFingerprint", 64);
            if (!HEX64.matcher(networkFingerprint).matches()) return;
            String rootUrl = httpsUrl(node, "rootUrl", 512);
            String advertiseUrl = httpsUrl(node, "advertiseUrl", 512);
            String certificateFingerprint = reqText(node, "certificateFingerprint", 64);
            if (!HEX64.matcher(certificateFingerprint).matches()) return;
            String nodeCertPem = reqText(node, "nodeCertPem", 4096);
            String signature = reqText(node, "signature", 512);
            X509Certificate cert = Crypto.certFromPem(nodeCertPem);
            cert.checkValidity();
            if (!Crypto.fingerprint(cert).equals(certificateFingerprint)) return;
            ObjectNode unsigned = ((ObjectNode) node).deepCopy();
            unsigned.remove("signature");
            if (!Crypto.verify(unsigned, signature, cert.getPublicKey())) return;
            String localNode = store.localNodeId();
            if (localNode != null && localNode.equals(nodeId)) return; // ignore our own announcement
            if (!peers.containsKey(nodeId) && peers.size() >= MAX_PEERS) return;
            long expiresAt = now + TTL_SECONDS * 1000L;
            peers.put(nodeId, new SeenPeer(nodeId, nodeCode, nodeName, role, networkId, networkName,
                    networkFingerprint, rootUrl, advertiseUrl, certificateFingerprint, Models.PROTOCOL_VERSION,
                    from.getHostAddress(), fromPort, now, expiresAt));
        } catch (Exception ignored) {
            /* invalid, unsigned or expired beacon: dropped silently */
        }
    }

    private boolean allowSource(InetAddress from) {
        long now = System.currentTimeMillis();
        long[] window = sourceHits.computeIfAbsent(from.getHostAddress(), k -> new long[]{now, 0});
        synchronized (window) {
            if (now - window[0] > RATE_WINDOW_MS) { window[0] = now; window[1] = 0; }
            if (window[1] >= RATE_LIMIT_PER_WINDOW) return false;
            window[1]++;
        }
        if (sourceHits.size() > 512) sourceHits.clear();
        return true;
    }

    private void pruneExpired() {
        long now = System.currentTimeMillis();
        boolean removed = peers.values().removeIf(p -> p.expiresAt() <= now);
        if (removed) persistCache();
    }

    private void pruneNonces() {
        long now = System.currentTimeMillis();
        pendingNonces.values().removeIf(at -> now - at > NONCE_TTL_MS);
    }

    // ------------------------------------------------------------------ persistence (hint cache only)

    private void loadCache() {
        try {
            if (!Files.exists(cacheFile)) return;
            JsonNode root = Crypto.JSON.readTree(cacheFile.toFile());
            JsonNode list = root.path("peers");
            if (!list.isArray()) return;
            long now = System.currentTimeMillis();
            for (JsonNode p : list) {
                try {
                    long expiresAt = p.path("expiresAt").asLong(0);
                    if (expiresAt <= now) continue;
                    SeenPeer seen = new SeenPeer(reqText(p, "nodeId", 64), reqText(p, "nodeCode", 32),
                            reqText(p, "nodeName", 80), reqText(p, "role", 16), reqText(p, "networkId", 64),
                            reqText(p, "networkName", 80), reqText(p, "networkFingerprint", 64),
                            reqText(p, "rootUrl", 512), reqText(p, "advertiseUrl", 512),
                            reqText(p, "certificateFingerprint", 64), Models.PROTOCOL_VERSION,
                            reqText(p, "address", 64), p.path("port").asInt(0),
                            p.path("lastSeen").asLong(now), expiresAt);
                    if (peers.size() < MAX_PEERS) peers.put(seen.nodeId(), seen);
                } catch (Exception ignored) { /* skip malformed cache row */ }
            }
        } catch (Exception ignored) { /* cache is best-effort */ }
    }

    private void persistCache() {
        try {
            ObjectNode root = Crypto.JSON.createObjectNode();
            root.put("version", 1);
            root.put("savedAt", System.currentTimeMillis());
            var list = root.putArray("peers");
            long now = System.currentTimeMillis();
            for (SeenPeer p : peers.values()) {
                if (p.expiresAt() <= now) continue;
                ObjectNode n = list.addObject();
                n.put("nodeId", p.nodeId());
                n.put("nodeCode", p.nodeCode());
                n.put("nodeName", p.nodeName());
                n.put("role", p.role());
                n.put("networkId", p.networkId());
                n.put("networkName", p.networkName());
                n.put("networkFingerprint", p.networkFingerprint());
                n.put("rootUrl", p.rootUrl());
                n.put("advertiseUrl", p.advertiseUrl());
                n.put("certificateFingerprint", p.certificateFingerprint());
                n.put("address", p.address());
                n.put("port", p.port());
                n.put("lastSeen", p.lastSeen());
                n.put("expiresAt", p.expiresAt());
            }
            Path tmp = cacheFile.resolveSibling("discovered.json.tmp");
            Files.writeString(tmp, Crypto.JSON.writeValueAsString(root), StandardCharsets.UTF_8);
            try { Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (IOException atomicUnsupported) { Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING); }
        } catch (Exception ignored) { /* hint cache is best-effort */ }
    }

    // ------------------------------------------------------------------ helpers

    private DiscoveryPeer toPeer(SeenPeer p, String status) {
        return new DiscoveryPeer(p.nodeId(), p.nodeCode(), p.nodeName(), p.role(), p.networkId(), p.networkName(),
                p.networkFingerprint(), p.rootUrl(), p.advertiseUrl(), p.certificateFingerprint(), p.protocolVersion(),
                p.address(), p.port(), p.lastSeen(), p.expiresAt(), status, false);
    }

    private static String reqText(JsonNode node, String field, int max) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) throw new IllegalArgumentException("missing " + field);
        String text = value.asText().trim();
        if (text.isEmpty() || text.length() > max) throw new IllegalArgumentException("invalid " + field);
        return text;
    }

    private static String httpsUrl(JsonNode node, String field, int max) {
        String value = reqText(node, field, max);
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null) {
                throw new IllegalArgumentException("invalid " + field);
            }
            return value.replaceAll("/+$", "");
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static String randomHex(int bytes) {
        byte[] raw = new byte[bytes];
        RANDOM.nextBytes(raw);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte b : raw) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
