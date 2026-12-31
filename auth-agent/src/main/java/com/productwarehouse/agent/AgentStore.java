package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.productwarehouse.agent.Models.*;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.security.KeyPair;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The trust boundary of a PW-LAN node. It owns the root/node private keys (AES-GCM encrypted at rest
 * with the IPC token), account password verifiers, signed directory records and transfer quarantine.
 */
final class AgentStore {
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final Pattern USERNAME = Pattern.compile("^[a-z][a-z0-9_.-]{2,31}$");
    static final Pattern TRANSFER_ID = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    static final Set<String> MEDIA_TYPES = Set.of("image/png", "image/jpeg", "image/webp", "image/gif",
            "image/svg+xml", "video/mp4", "video/webm");
    static final long ASSERTION_TTL_MS = 120_000;

    /**
     * Agent configuration. Discovery is opt-in and off by default; {@code discoveryTargets} optionally
     * overrides the broadcast/loopback target list with explicit {@code host:port} entries (useful for
     * directed broadcast, multi-NIC setups and tests).
     */
    record AgentConfig(Path dataDir, String advertiseUrl, int peerPort, int controlPort, String token,
                       long maxTransferBytes, boolean discoveryEnabled, int discoveryPort,
                       List<String> discoveryTargets) {
        AgentConfig(Path dataDir, String advertiseUrl, int peerPort, int controlPort, String token,
                    long maxTransferBytes) {
            this(dataDir, advertiseUrl, peerPort, controlPort, token, maxTransferBytes, false, 18445, List.of());
        }

        AgentConfig(Path dataDir, String advertiseUrl, int peerPort, int controlPort, String token,
                    long maxTransferBytes, boolean discoveryEnabled, int discoveryPort) {
            this(dataDir, advertiseUrl, peerPort, controlPort, token, maxTransferBytes, discoveryEnabled,
                    discoveryPort, List.of());
        }
    }
    record PeerTlsMaterial(X509Certificate nodeCert, X509Certificate rootCert, PrivateKey nodeKey) {}

    private final AgentConfig config;
    private final Path stateFile;
    private final Path vaultFile;
    private final Path quarantineDir;
    private final Path auditFile;
    private State state;
    private Vault vault;

    AgentStore(AgentConfig config) {
        this.config = config;
        this.stateFile = config.dataDir().resolve("state.json");
        this.vaultFile = config.dataDir().resolve("vault.json");
        this.quarantineDir = config.dataDir().resolve("quarantine");
        this.auditFile = config.dataDir().resolve("audit.log");
        try {
            Files.createDirectories(config.dataDir());
            Files.createDirectories(quarantineDir);
            if (Files.exists(stateFile)) state = Crypto.JSON.readValue(stateFile.toFile(), State.class);
            else state = new State();
            if (Files.exists(vaultFile)) vault = Crypto.JSON.readValue(vaultFile.toFile(), Vault.class);
            else vault = new Vault();
        } catch (IOException ex) {
            throw new IllegalStateException("无法读取认证助手数据目录 " + config.dataDir(), ex);
        }
    }

    AgentConfig config() { return config; }
    synchronized PeerTlsMaterial peerTlsMaterial() {
        ensureInitialized();
        return new PeerTlsMaterial(nodeCert(), rootCert(), privateKey("node"));
    }

    State stateSnapshot() {
        try {
            return Crypto.JSON.treeToValue(Crypto.JSON.valueToTree(state), State.class);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void saveState() {
        try {
            Path tmp = stateFile.resolveSibling("state.json.tmp");
            Files.writeString(tmp, Crypto.JSON.writeValueAsString(state), StandardCharsets.UTF_8);
            try { Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (IOException atomicUnsupported) { Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException ex) {
            throw new IllegalStateException("保存节点状态失败", ex);
        }
    }

    private void saveVault() {
        try {
            Path tmp = vaultFile.resolveSibling("vault.json.tmp");
            Files.writeString(tmp, Crypto.JSON.writeValueAsString(vault), StandardCharsets.UTF_8);
            try { Files.move(tmp, vaultFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (IOException atomicUnsupported) { Files.move(tmp, vaultFile, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException ex) {
            throw new IllegalStateException("保存密钥库失败", ex);
        }
    }

    private PrivateKey privateKey(String alias) {
        String encoded = vault.keys.get(alias);
        if (encoded == null) throw new AgentException(409, "NETWORK_NOT_INITIALIZED", "尚未创建或加入网络");
        return Crypto.decodePrivate(encoded, config.token());
    }

    private void ensureInitialized() {
        if (!state.initialized) throw new AgentException(409, "NETWORK_NOT_INITIALIZED", "认证助手尚未初始化网络");
    }

    synchronized Status status() {
        return new Status(true, state.initialized, state.nodeId, state.nodeCode, state.nodeName, state.networkId,
                state.networkName, state.role, state.rootUrl, state.advertiseUrl, state.certificateFingerprint,
                state.nodes == null ? 0 : state.nodes.size(), state.accounts == null ? 0 : state.accounts.size(),
                Models.PROTOCOL_VERSION, state.createdAt);
    }

    synchronized List<NodeInfo> nodes() {
        ensureInitialized();
        return state.nodes.stream().filter(n -> !state.revokedNodeIds.contains(n.nodeId())).toList();
    }

    synchronized List<AccountRecord> accounts() {
        ensureInitialized();
        return List.copyOf(state.accounts);
    }

    // ------------------------------------------------------------------ network bootstrap
    synchronized Status initRoot(InitRequest request) {
        if (state.initialized) throw AgentException.conflict("本节点已经初始化，不能再次创建网络");
        String networkName = cleanText(request.networkName(), "网络名称", 2, 80);
        String nodeName = cleanText(request.nodeName(), "节点名称", 2, 80);
        String username = validateUsername(request.adminUsername());
        String displayName = cleanText(request.adminDisplayName(), "管理员姓名", 1, 120);
        validatePassword(request.adminPassword());
        URI advertise = httpsUri(config.advertiseUrl(), "本机 advertise URL");
        KeyPair rootKey = Crypto.generateEcKey();
        KeyPair nodeKey = Crypto.generateEcKey();
        X509Certificate rootCert = Crypto.generateRootCert(rootKey);
        String now = Instant.now().toString();
        String nodeId = Crypto.uuidv7();
        String networkId = Crypto.uuidv7();
        String nodeCode = uniqueNodeCode();
        X509Certificate nodeCert = Crypto.issueNodeCert(nodeKey, nodeId, config.advertiseUrl(), rootCert, rootKey.getPrivate());

        vault.keys.put("root", Crypto.encodePrivate(rootKey.getPrivate(), config.token()));
        vault.keys.put("node", Crypto.encodePrivate(nodeKey.getPrivate(), config.token()));
        vault.publicKeys.put("root", Crypto.encodePublic(rootKey.getPublic()));
        vault.publicKeys.put("node", Crypto.encodePublic(nodeKey.getPublic()));

        long nowMs = System.currentTimeMillis();
        state = new State();
        state.protocolVersion = Models.PROTOCOL_VERSION;
        state.networkId = networkId;
        state.networkName = networkName;
        state.nodeId = nodeId;
        state.nodeCode = nodeCode;
        state.nodeName = nodeName;
        state.role = "ROOT";
        state.rootUrl = normalizeUrl(config.advertiseUrl());
        state.advertiseUrl = state.rootUrl;
        state.rootCertPem = Crypto.certToPem(rootCert);
        state.nodeCertPem = Crypto.certToPem(nodeCert);
        state.certificateFingerprint = Crypto.fingerprint(nodeCert);
        state.createdAt = nowMs;
        state.initialized = true;
        state.nodes.add(new NodeInfo(nodeId, nodeCode, nodeName, "ROOT", state.advertiseUrl,
                state.certificateFingerprint, state.nodeCertPem, nowMs));

        String uid = Crypto.uuidv7();
        AccountRecord admin = new AccountRecord(uid, username, username + "@" + nodeCode.toLowerCase(Locale.ROOT), displayName, "ADMIN",
                null, nodeId, nodeCode, "ACTIVE", 1, nowMs, null);
        admin = signAccount(admin);
        state.accounts.add(admin);
        state.verifiers.put(uid, new VerifierRecord(Crypto.argon2(request.adminPassword()), 0, 0, nowMs));
        saveVault();
        saveState();
        audit("network_created", "node=" + nodeCode + " network=" + networkName);
        return status();
    }

    synchronized Status joinNetwork(JoinRequest request) {
        return joinNetwork(request, null);
    }

    /**
     * Joins the network described by the invite. When the invite does not embed a root URL the address
     * discovered on the LAN is used as a hint; trust still comes only from the invite's pinned root
     * certificate and one-time secret, never from the discovery beacon itself.
     */
    synchronized Status joinNetworkDiscovered(String inviteCode, String nodeName, String discoveredRootUrl,
                                              String expectedNetworkFingerprint) {
        InvitePayload invite = decodeInvite(inviteCode);
        if (expectedNetworkFingerprint != null && !expectedNetworkFingerprint.isBlank()
                && !Crypto.sha256Text(invite.rootCertPem()).equals(expectedNetworkFingerprint)) {
            throw AgentException.badRequest("邀请码与发现的设备不属于同一网络");
        }
        return joinNetwork(new JoinRequest(inviteCode, nodeName), discoveredRootUrl);
    }

    private synchronized Status joinNetwork(JoinRequest request, String discoveredRootUrl) {
        if (state.initialized) throw AgentException.conflict("本节点已经初始化，不能重复加入网络");
        String nodeName = cleanText(request.nodeName(), "节点名称", 2, 80);
        InvitePayload invite = decodeInvite(request.inviteCode());
        X509Certificate offeredRoot = Crypto.certFromPem(invite.rootCertPem());
        if (!offeredRoot.getSubjectX500Principal().equals(offeredRoot.getIssuerX500Principal())) {
            throw AgentException.badRequest("邀请码中的根证书无效");
        }
        try { offeredRoot.verify(offeredRoot.getPublicKey()); } catch (Exception ex) { throw AgentException.badRequest("邀请码中的根证书无效"); }
        String rootUrl;
        if (invite.rootUrl() != null && !invite.rootUrl().isBlank()) {
            rootUrl = normalizeUrl(invite.rootUrl());
        } else if (discoveredRootUrl != null && !discoveredRootUrl.isBlank()) {
            rootUrl = normalizeUrl(discoveredRootUrl);
        } else {
            throw AgentException.badRequest("邀请码缺少根地址，且未通过局域网发现到对应设备");
        }
        if (config.advertiseUrl() == null || config.advertiseUrl().isBlank()) {
            throw AgentException.badRequest("本机缺少 advertise URL，无法入网");
        }
        httpsUri(config.advertiseUrl(), "本机 advertise URL");
        KeyPair nodeKey;
        if (vault.keys.containsKey("node")) nodeKey = new KeyPair(Crypto.decodePublic(vault.publicKeys.get("node")), privateKey("node"));
        else {
            nodeKey = Crypto.generateEcKey();
            vault.keys.put("node", Crypto.encodePrivate(nodeKey.getPrivate(), config.token()));
            vault.publicKeys.put("node", Crypto.encodePublic(nodeKey.getPublic()));
            saveVault();
        }
        EnrollRequest enroll = new EnrollRequest(invite.inviteId(), invite.secret(), nodeName, config.advertiseUrl(),
                Crypto.encodePublic(nodeKey.getPublic()));
        EnrollResponse response = PeerClient.enroll(rootUrl + "/peer/v1/enroll", invite.rootCertPem(), enroll, EnrollResponse.class);
        if (!Models.PROTOCOL_VERSION.equals(response.protocolVersion())) throw AgentException.upstream("对端协议版本不兼容");
        if (response.networkId() == null || response.networkId().isBlank()) throw AgentException.upstream("入网响应缺少网络标识");
        X509Certificate rootCert;
        X509Certificate nodeCert;
        try {
            rootCert = Crypto.certFromPem(response.rootCertPem());
            nodeCert = Crypto.certFromPem(response.nodeCertPem());
        } catch (Exception ex) { throw AgentException.upstream("入网响应的证书格式无效"); }
        if (!Crypto.sha256Text(response.rootCertPem()).equals(Crypto.sha256Text(invite.rootCertPem()))) {
            throw AgentException.upstream("对端返回的根证书与邀请码不一致");
        }
        if (!Crypto.verifyCertSignedBy(nodeCert, rootCert)) throw AgentException.upstream("节点证书不是由该信任根签发");
        if (!Crypto.encodePublic(nodeCert.getPublicKey()).equals(Crypto.encodePublic(nodeKey.getPublic()))) {
            throw AgentException.upstream("签发证书与本机节点公钥不匹配");
        }
        List<NodeInfo> verifiedNodes = verifiedNodes(response.nodes(), rootCert);
        NodeInfo self = verifiedNodes.stream().filter(n -> n.nodeId().equals(response.nodeId())).findFirst().orElse(null);
        if (self == null) throw AgentException.upstream("目录中没有本节点");
        long nowMs = System.currentTimeMillis();
        state = new State();
        state.protocolVersion = Models.PROTOCOL_VERSION;
        state.networkId = response.networkId();
        state.networkName = response.networkName();
        state.nodeId = response.nodeId();
        state.nodeCode = response.nodeCode();
        state.nodeName = response.nodeName() == null ? nodeName : response.nodeName();
        state.role = "MEMBER";
        state.rootUrl = rootUrl;
        state.advertiseUrl = response.advertiseUrl() == null ? normalizeUrl(config.advertiseUrl()) : response.advertiseUrl();
        state.rootCertPem = Crypto.certToPem(rootCert);
        state.nodeCertPem = Crypto.certToPem(nodeCert);
        state.certificateFingerprint = Crypto.fingerprint(nodeCert);
        state.createdAt = response.createdAt() > 0 ? response.createdAt() : nowMs;
        state.initialized = true;
        state.nodes = new ArrayList<>(verifiedNodes);
        state.accounts = validatedAccounts(response.accounts(), state.nodes);
        // Make sure the joining node sees its own certificate even if the root snapshot was captured earlier.
        replaceNode(state.nodes, self);
        saveState();
        audit("network_joined", "node=" + state.nodeCode + " network=" + state.networkId);
        return status();
    }

    synchronized InviteInfo createInvite(long ttlSeconds) {
        ensureInitialized();
        if (!"ROOT".equals(state.role)) throw AgentException.forbidden("只有根节点可以生成入网邀请码");
        long ttl = Math.max(60, Math.min(ttlSeconds <= 0 ? 600 : ttlSeconds, 86_400));
        String secret = Crypto.randomSecret();
        long now = System.currentTimeMillis();
        InviteRecord invite = new InviteRecord(Crypto.uuidv7(), Crypto.sha256Text(secret), now + ttl * 1000, now, null);
        state.invites.add(invite);
        saveState();
        InvitePayload payload = new InvitePayload(invite.inviteId(), secret, state.rootUrl, state.rootCertPem);
        String code;
        try {
            code = "PW1." + Base64.getUrlEncoder().withoutPadding().encodeToString(Crypto.JSON.writeValueAsBytes(payload));
        } catch (Exception ex) { throw new IllegalStateException(ex); }
        audit("invite_created", "inviteId=" + invite.inviteId() + " ttlSeconds=" + ttl);
        return new InviteInfo(invite.inviteId(), code, invite.expiresAt(), invite.createdAt(), null);
    }

    synchronized InvitePayload decodeInvite(String code) {
        try {
            if (code == null) throw new IllegalArgumentException();
            String raw = code.replaceAll("\\s", "");
            if (!raw.startsWith("PW1.")) throw new IllegalArgumentException();
            byte[] bytes = Base64.getUrlDecoder().decode(raw.substring(4));
            InvitePayload payload = Crypto.JSON.readValue(bytes, InvitePayload.class);
            if (payload.inviteId() == null || payload.secret() == null || payload.rootCertPem() == null) {
                throw new IllegalArgumentException();
            }
            return payload;
        } catch (Exception ex) {
            throw AgentException.badRequest("邀请码格式无效");
        }
    }

    /** Called on the root node for an enrollment request received over TLS without a client certificate. */
    synchronized EnrollResponse enrollFromInvite(EnrollRequest request) {
        ensureInitialized();
        if (!"ROOT".equals(state.role)) throw AgentException.forbidden("只有根节点可以受理入网");
        InviteRecord invite = state.invites.stream().filter(i -> i.inviteId().equals(request.inviteId())).findFirst().orElse(null);
        if (invite == null) throw AgentException.unauthorized("邀请码无效");
        if (invite.usedAt() != null) throw AgentException.conflict("邀请码已使用");
        if (invite.expiresAt() <= System.currentTimeMillis()) throw AgentException.unauthorized("邀请码已过期");
        String rootUrl = normalizeUrl(state.rootUrl);
        String rootCertPem = state.rootCertPem;
        return enrollVerified(request, invite, rootUrl, rootCertPem);
    }

    private EnrollResponse enrollVerified(EnrollRequest request, InviteRecord invite, String rootUrl, String rootCertPem) {
        String suppliedHash = Crypto.sha256Text(request.secret() == null ? "" : request.secret());
        if (!java.security.MessageDigest.isEqual(suppliedHash.getBytes(StandardCharsets.UTF_8), invite.secretHash().getBytes(StandardCharsets.UTF_8))) {
            throw AgentException.unauthorized("邀请码无效或已过期");
        }
        String nodeName = cleanText(request.nodeName(), "节点名称", 2, 80);
        httpsUri(request.advertiseUrl(), "入网节点地址");
        try { Crypto.decodePublic(request.nodePublicKey()); } catch (Exception ex) { throw AgentException.badRequest("节点公钥格式无效"); }
        String nodeId = Crypto.uuidv7();
        String nodeCode = uniqueNodeCode();
        X509Certificate rootCert = Crypto.certFromPem(state.rootCertPem);
        X509Certificate nodeCert = Crypto.issueNodeCert(
                new KeyPair(Crypto.decodePublic(request.nodePublicKey()), null), nodeId,
                request.advertiseUrl(), rootCert, privateKey("root"));
        long now = System.currentTimeMillis();
        NodeInfo node = new NodeInfo(nodeId, nodeCode, nodeName, "MEMBER", normalizeUrl(request.advertiseUrl()),
                Crypto.fingerprint(nodeCert), Crypto.certToPem(nodeCert), now);
        state.nodes.add(node);
        int idx = state.invites.indexOf(invite);
        if (idx >= 0) state.invites.set(idx, new InviteRecord(invite.inviteId(), invite.secretHash(), invite.expiresAt(), invite.createdAt(), now));
        saveState();
        audit("node_enrolled", "node=" + nodeCode + " nodeId=" + nodeId);
        return new EnrollResponse(Models.PROTOCOL_VERSION, state.networkId, state.networkName, state.rootCertPem,
                node.certPem(), nodeId, nodeCode, nodeName, node.advertiseUrl(), rootUrl, state.createdAt,
                List.copyOf(state.nodes), List.copyOf(state.accounts));
    }

    // ------------------------------------------------------------------ directory and accounts
    private List<NodeInfo> verifiedNodes(List<NodeInfo> nodes, X509Certificate rootCert) {
        List<NodeInfo> result = new ArrayList<>();
        if (nodes == null) return result;
        Set<String> ids = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (NodeInfo node : nodes) {
            try {
                X509Certificate cert = Crypto.certFromPem(node.certPem());
                if (!Crypto.verifyCertSignedBy(cert, rootCert)) continue;
                if (!Crypto.fingerprint(cert).equals(node.certificateFingerprint())) continue;
                if (!ids.add(node.nodeId()) || !codes.add(node.nodeCode())) continue;
                result.add(node);
            } catch (Exception ignored) { /* drop malformed node */ }
        }
        return result;
    }

    private List<AccountRecord> validatedAccounts(List<AccountRecord> accounts, List<NodeInfo> nodes) {
        Map<String, NodeInfo> byId = new HashMap<>();
        for (NodeInfo n : nodes) byId.put(n.nodeId(), n);
        List<AccountRecord> result = new ArrayList<>();
        if (accounts == null) return result;
        for (AccountRecord account : accounts) {
            NodeInfo home = byId.get(account.homeNodeId());
            if (home == null) continue;
            try {
                X509Certificate cert = Crypto.certFromPem(home.certPem());
                if (account.signature() == null || !Crypto.verify(account.withSignature(null), account.signature(), cert.getPublicKey())) continue;
                if (!account.accountUid().equals(account.accountUid().toLowerCase(Locale.ROOT))) continue;
                result.add(account);
            } catch (Exception ignored) { /* drop forged record */ }
        }
        return result;
    }

    private void mergeRemoteAccount(AccountRecord account, List<NodeInfo> nodes) {
        if (!validatedAccounts(List.of(account), nodes).isEmpty()) {
            for (int i = 0; i < state.accounts.size(); i++) {
                AccountRecord existing = state.accounts.get(i);
                if (existing.accountUid().equals(account.accountUid())) {
                    if (account.version() > existing.version()) state.accounts.set(i, account);
                    return;
                }
            }
            state.accounts.add(account);
        }
    }

    synchronized void syncFromRoot() {
        ensureInitialized();
        if ("ROOT".equals(state.role)) return;
        DirectorySnapshot snapshot;
        try {
            snapshot = PeerClient.getMtl(state.rootUrl + "/peer/v1/directory/snapshot", nodeCert(), rootCert(), privateKey("node"),
                    DirectorySnapshot.class, false);
        } catch (Exception ex) {
            throw AgentException.upstream("根节点暂时不可达: " + shortMessage(ex));
        }
        if (!state.networkId.equals(snapshot.networkId())) throw AgentException.upstream("目录网络标识不匹配");
        X509Certificate rootCert = rootCert();
        List<NodeInfo> nodes = verifiedNodes(snapshot.nodes(), rootCert);
        NodeInfo self = nodes.stream().filter(n -> n.nodeId().equals(state.nodeId)).findFirst().orElse(null);
        if (self == null) throw AgentException.forbidden("本节点已被移出网络");
        if (snapshot.revokedNodeIds() != null && snapshot.revokedNodeIds().contains(state.nodeId)) {
            throw AgentException.forbidden("本节点已被根节点撤销");
        }
        boolean changed = !state.nodes.equals(nodes);
        state.nodes = new ArrayList<>(nodes);
        if (snapshot.revokedNodeIds() != null) state.revokedNodeIds = new ArrayList<>(snapshot.revokedNodeIds());
        for (AccountRecord account : validatedAccounts(snapshot.accounts(), state.nodes)) {
            if (state.revokedNodeIds.contains(account.homeNodeId())) continue;
            mergeExisting(account);
        }
        if (changed) saveState();
    }

    private void mergeExisting(AccountRecord account) {
        for (int i = 0; i < state.accounts.size(); i++) {
            AccountRecord existing = state.accounts.get(i);
            if (existing.accountUid().equals(account.accountUid())) {
                if (account.version() > existing.version()) {
                    state.accounts.set(i, account);
                    saveState();
                }
                return;
            }
        }
        state.accounts.add(account);
        saveState();
    }

    synchronized DirectorySnapshot directorySnapshot() {
        ensureInitialized();
        return new DirectorySnapshot(Models.PROTOCOL_VERSION, state.networkId, List.copyOf(state.nodes),
                List.copyOf(state.accounts), List.copyOf(state.revokedNodeIds));
    }

    synchronized void pushLocalAccounts() {
        ensureInitialized();
        if ("ROOT".equals(state.role)) return;
        for (AccountRecord account : state.accounts) {
            if (!state.nodeId.equals(account.homeNodeId())) continue;
            try {
                PeerClient.postMtl(state.rootUrl + "/peer/v1/directory/accounts", nodeCert(), rootCert(), privateKey("node"),
                        new DirectoryPushRequest(account), JsonNode.class, false);
            } catch (Exception ex) {
                // Periodic retry: the record is already durable locally and signed.
                return;
            }
        }
    }

    /** Root handler for a home node pushing its own signed account record. */
    synchronized void acceptPeerAccount(String authenticatedNodeId, AccountRecord account) {
        ensureInitialized();
        if (!"ROOT".equals(state.role)) throw AgentException.forbidden("只有根节点接收目录推送");
        NodeInfo peer = state.nodes.stream().filter(n -> n.nodeId().equals(authenticatedNodeId)).findFirst()
                .orElseThrow(() -> AgentException.forbidden("未知节点"));
        if (state.revokedNodeIds.contains(peer.nodeId())) throw AgentException.forbidden("节点已被撤销");
        if (account == null || !peer.nodeId().equals(account.homeNodeId())) throw AgentException.forbidden("只能推送归属本节点的账号");
        if (validatedAccounts(List.of(account), state.nodes).isEmpty()) throw AgentException.badRequest("账号签名无效");
        for (int i = 0; i < state.accounts.size(); i++) {
            AccountRecord existing = state.accounts.get(i);
            if (existing.accountUid().equals(account.accountUid())) {
                if (account.version() <= existing.version()) return;
                state.accounts.set(i, account);
                saveState();
                return;
            }
            if (existing.homeNodeId().equals(account.homeNodeId()) && existing.username().equals(account.username())) {
                throw AgentException.conflict("账号已存在");
            }
        }
        state.accounts.add(account);
        saveState();
    }

    synchronized AccountRecord createAccount(CreateAccountRequest request) {
        ensureInitialized();
        AccountRecord actor = requireActiveActor(request.actorUid());
        String targetRole = switch (actor.role()) {
            case "ADMIN" -> "SUPERVISOR";
            case "SUPERVISOR" -> "TEAM_LEAD";
            case "TEAM_LEAD" -> "MEMBER";
            default -> throw AgentException.forbidden("当前职级不能创建下级账号");
        };
        String username = validateUsername(request.username());
        String displayName = cleanText(request.displayName(), "成员姓名", 1, 120);
        validatePassword(request.password());
        boolean exists = state.accounts.stream().anyMatch(a -> a.homeNodeId().equals(state.nodeId) && a.username().equals(username));
        if (exists) throw AgentException.conflict("用户名已存在");
        long now = System.currentTimeMillis();
        String uid = Crypto.uuidv7();
        AccountRecord account = new AccountRecord(uid, username, username + "@" + state.nodeCode.toLowerCase(Locale.ROOT), displayName, targetRole,
                actor.accountUid(), state.nodeId, state.nodeCode, "ACTIVE", 1, now, null);
        account = signAccount(account);
        state.accounts.add(account);
        state.verifiers.put(uid, new VerifierRecord(Crypto.argon2(request.password()), 0, 0, now));
        saveState();
        audit("account_created", "uid=" + uid + " handle=" + account.handle() + " role=" + targetRole + " by=" + actor.handle());
        return account;
    }

    synchronized AccountRecord updateAccountStatus(String actorUid, String uid, String requestedStatus) {
        ensureInitialized();
        AccountRecord actor = requireActiveActor(actorUid);
        AccountRecord target = state.accounts.stream().filter(a -> a.accountUid().equals(uid)).findFirst()
                .orElseThrow(() -> AgentException.notFound("成员不存在"));
        if (!state.nodeId.equals(target.homeNodeId())) {
            throw AgentException.conflict("该账号归属其他节点，请在归属节点修改状态");
        }
        if (actor.accountUid().equals(target.accountUid())) throw AgentException.conflict("不能修改自己的账号状态");
        if ("ADMIN".equals(target.role())) throw AgentException.forbidden("管理员账号不可停用");
        if (!"ADMIN".equals(actor.role()) && !isAncestor(actor.accountUid(), target.parentUid())) {
            throw AgentException.forbidden("只能管理自己的下辖账号");
        }
        String status = requestedStatus == null ? "" : requestedStatus.trim().toUpperCase(Locale.ROOT);
        if (!status.equals("ACTIVE") && !status.equals("DISABLED")) throw AgentException.badRequest("账号状态无效");
        long now = System.currentTimeMillis();
        AccountRecord updatedTarget = null;
        List<String> affected = new ArrayList<>();
        List<AccountRecord> next = new ArrayList<>();
        for (AccountRecord a : state.accounts) {
            boolean hit = status.equals("DISABLED")
                    ? (a.accountUid().equals(uid) || ("ACTIVE".equals(a.status()) && state.nodeId.equals(a.homeNodeId()) && isDescendant(uid, a.accountUid())))
                    : a.accountUid().equals(uid);
            if (hit && !"DISABLED".equals(a.status())) {
                if (status.equals("ACTIVE") && !ancestorsActive(a.parentUid())) {
                    throw AgentException.conflict("上级账号已停用，请先启用上级账号");
                }
                AccountRecord changed = signAccount(a.withStatus(status, a.version() + 1, now));
                next.add(changed);
                affected.add(a.handle());
                if (a.accountUid().equals(uid)) updatedTarget = changed;
            } else next.add(a);
        }
        if (updatedTarget == null) {
            if (!status.equals("ACTIVE") && "DISABLED".equals(target.status())) updatedTarget = target;
            else throw AgentException.conflict("账号状态未发生变化");
        } else state.accounts = next;
        saveState();
        audit("account_status_changed", "uid=" + uid + " status=" + status + " affected=" + affected);
        return updatedTarget;
    }

    // ------------------------------------------------------------------ authentication
    synchronized LoginResponse login(LoginRequest request) {
        ensureInitialized();
        String rawLogin = request.login() == null ? "" : request.login().trim().toLowerCase(Locale.ROOT);
        if (rawLogin.isBlank()) throw AgentException.unauthorized("账号或密码错误");
        String login = rawLogin.contains("@") ? rawLogin : rawLogin + "@" + state.nodeCode.toLowerCase(Locale.ROOT);
        AccountRecord account = state.accounts.stream().filter(a -> a.handle().equals(login)).findFirst().orElse(null);
        if (account == null) throw AgentException.unauthorized("账号或密码错误");
        String nonce = Crypto.nonce();
        if (state.nodeId.equals(account.homeNodeId())) {
            return new LoginResponse(state.accounts.stream().filter(a -> a.accountUid().equals(account.accountUid())).findFirst().orElse(account),
                    verifyLocal(login, request.password(), state.nodeId, nonce));
        }
        NodeInfo home = state.nodes.stream().filter(n -> n.nodeId().equals(account.homeNodeId())).findFirst().orElse(null);
        if (home == null || state.revokedNodeIds.contains(home.nodeId())) throw AgentException.upstream("账号归属节点不可达");
        VerifyResponse verified;
        try {
            verified = PeerClient.postMtl(home.advertiseUrl() + "/peer/v1/auth/verify", nodeCert(), rootCert(), privateKey("node"),
                    new VerifyRequest(login, request.password(), state.nodeId, nonce), VerifyResponse.class, false);
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw AgentException.upstream("账号归属节点不可达");
        }
        NodeInfo issuer = state.nodes.stream().filter(n -> n.nodeId().equals(verified.account().homeNodeId())).findFirst()
                .orElseThrow(() -> AgentException.upstream("目录中缺少归属节点"));
        X509Certificate cert = Crypto.certFromPem(issuer.certPem());
        AccountRecord returned = verified.account();
        if (returned.signature() == null || !Crypto.verify(returned.withSignature(null), returned.signature(), cert.getPublicKey())) {
            throw AgentException.upstream("归属节点返回的账号签名无效");
        }
        Assertion assertion = verified.assertion();
        if (assertion == null || !validAssertion(assertion, issuer, state.nodeId, nonce)) throw AgentException.unauthorized("身份断言无效或已过期");
        if (!returned.accountUid().equals(assertion.accountUid()) || !returned.homeNodeId().equals(issuer.nodeId())) {
            throw AgentException.upstream("账号记录与身份断言不一致");
        }
        if (!"ACTIVE".equals(returned.status())) throw AgentException.unauthorized("账号已停用");
        mergeExisting(returned);
        audit("login_success", "handle=" + login + " audience=" + state.nodeId + " assertion_issuer=" + issuer.nodeId());
        return new LoginResponse(returned, assertion);
    }

    /** mTLS peer entry: verifies an account homed on this node and returns its signed record + assertion. */
    synchronized VerifyResponse verifyRemote(VerifyRequest request) {
        ensureInitialized();
        String login = request.handle() == null ? "" : request.handle().trim().toLowerCase(Locale.ROOT);
        if (!login.contains("@")) login = login + "@" + state.nodeCode.toLowerCase(Locale.ROOT);
        String resolved = login;
        AccountRecord account = state.accounts.stream().filter(a -> a.handle().equals(resolved)).findFirst()
                .orElseThrow(() -> AgentException.unauthorized("账号或密码错误"));
        Assertion assertion = verifyLocal(request.handle(), request.password(), request.audienceNodeId(), request.nonce());
        return new VerifyResponse(account, assertion);
    }

    /** Home node password verification; callable locally or over mTLS by a peer for its own audience. */
    synchronized Assertion verifyLocal(String login, String password, String audience, String nonce) {
        ensureInitialized();
        if (login == null || password == null || audience == null || nonce == null || nonce.isBlank() || nonce.length() > 256) {
            throw AgentException.unauthorized("账号或密码错误");
        }
        String rawHandle = login.trim().toLowerCase(Locale.ROOT);
        String handle = rawHandle.contains("@") ? rawHandle : rawHandle + "@" + state.nodeCode.toLowerCase(Locale.ROOT);
        AccountRecord account = state.accounts.stream().filter(a -> a.handle().equals(handle)).findFirst().orElse(null);
        // Always perform one KDF when the account is unknown, so timing does not reveal account existence.
        if (account == null) {
            Crypto.verifyArgon2(password, Crypto.argon2("invalid-account-placeholder"));
            throw AgentException.unauthorized("账号或密码错误");
        }
        if (!state.nodeId.equals(account.homeNodeId())) throw AgentException.unauthorized("账号不属于本节点");
        VerifierRecord verifier = state.verifiers.get(account.accountUid());
        long now = System.currentTimeMillis();
        if (verifier == null) throw AgentException.unauthorized("账号或密码错误");
        if (verifier.lockedUntil() > now) throw AgentException.unauthorized("登录失败次数过多，请稍后再试");
        boolean valid = "ACTIVE".equals(account.status()) && ancestorsActive(account.parentUid())
                && Crypto.verifyArgon2(password, verifier.encoded());
        if (!valid) {
            int failures = verifier.failures() + 1;
            long locked = failures >= 5 ? now + 60_000 : 0;
            state.verifiers.put(account.accountUid(), new VerifierRecord(verifier.encoded(), failures >= 5 ? 0 : failures, locked, now));
            saveState();
            audit("login_failed", "handle=" + handle + " audience=" + audience);
            throw AgentException.unauthorized("账号或密码错误");
        }
        state.verifiers.put(account.accountUid(), new VerifierRecord(verifier.encoded(), 0, 0, now));
        saveState();
        Assertion unsigned = new Assertion(state.nodeId, state.nodeCode, audience, nonce, account.accountUid(),
                account.handle(), account.role(), account.parentUid(), account.version(), "ACTIVE", now, now + ASSERTION_TTL_MS, null);
        Assertion signed = unsigned.withSignature(Crypto.sign(unsigned.unsigned(), privateKey("node")));
        audit("assertion_issued", "handle=" + handle + " audience=" + audience);
        return signed;
    }

    private boolean validAssertion(Assertion assertion, NodeInfo issuer, String expectedAudience, String expectedNonce) {
        long now = System.currentTimeMillis();
        if (!issuer.nodeId().equals(assertion.issuerNodeId())) return false;
        if (!expectedAudience.equals(assertion.audienceNodeId())) return false;
        if (!expectedNonce.equals(assertion.nonce())) return false;
        if (!"ACTIVE".equals(assertion.status())) return false;
        if (assertion.exp() <= now || assertion.exp() - assertion.iat() > ASSERTION_TTL_MS || assertion.iat() > now + 5000) return false;
        try {
            return Crypto.verify(assertion.unsigned(), assertion.signature(), Crypto.certFromPem(issuer.certPem()).getPublicKey());
        } catch (Exception ex) { return false; }
    }

    // ------------------------------------------------------------------ LAN product transfers
    synchronized Receipt sendTransfer(SendRequest request) {
        ensureInitialized();
        AccountRecord actor = requireActiveActor(request.actorUid());
        if (request.manifest() == null || !request.manifest().isObject()) throw AgentException.badRequest("传输清单格式无效");
        if (!TRANSFER_ID.matcher(request.transferId() == null ? "" : request.transferId()).matches()) throw AgentException.badRequest("transferId 无效");
        NodeInfo target = state.nodes.stream().filter(n -> n.nodeId().equals(request.targetNodeId())).findFirst().orElse(null);
        if (target == null) throw AgentException.notFound("目标设备不存在");
        if (state.revokedNodeIds.contains(target.nodeId())) throw AgentException.forbidden("目标设备已被撤销");
        ObjectNode manifest = request.manifest().deepCopy();
        if (manifest.hasNonNull("transferId") && !request.transferId().equals(manifest.get("transferId").asText())) {
            throw AgentException.badRequest("传输编号与清单不一致");
        }
        manifest.put("protocolVersion", Models.PROTOCOL_VERSION);
        manifest.put("transferId", request.transferId());
        manifest.put("senderNodeId", state.nodeId);
        manifest.put("senderNodeCode", state.nodeCode);
        manifest.put("senderNodeName", state.nodeName);
        manifest.put("senderAccountUid", actor.accountUid());
        manifest.put("senderHandle", actor.handle());
        manifest.put("targetNodeId", target.nodeId());
        if (!manifest.hasNonNull("createdAt")) manifest.put("createdAt", outboundCreatedAt(request.transferId()));
        JsonNode signed = Crypto.signManifest(manifest, privateKey("node"));
        List<Blob> blobs = request.blobs() == null ? List.of() : request.blobs();
        Receipt receipt;
        try {
            receipt = PeerClient.postMtl(target.advertiseUrl() + "/peer/v1/transfers", nodeCert(), rootCert(), privateKey("node"),
                    new Envelope(signed, blobs), Receipt.class, false);
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw AgentException.upstream("目标设备暂时不可达或传输中断: " + shortMessage(ex));
        }
        if (receipt == null || !receipt.accepted() || !request.transferId().equals(receipt.transferId())) {
            throw AgentException.upstream("目标节点未确认接收");
        }
        audit("transfer_delivered", "transferId=" + request.transferId() + " target=" + target.nodeCode() + " actor=" + actor.handle());
        return receipt;
    }

    synchronized Receipt receiveTransfer(Envelope envelope, X509Certificate peerCert, String peerNodeId) {
        ensureInitialized();
        if (envelope == null || envelope.manifest() == null || !envelope.manifest().isObject()) throw AgentException.badRequest("传输包格式无效");
        NodeInfo peer = state.nodes.stream().filter(n -> n.nodeId().equals(peerNodeId)).findFirst().orElse(null);
        if (peer == null || state.revokedNodeIds.contains(peer.nodeId())) throw AgentException.forbidden("发送节点不在信任网络中");
        if (peerCert == null || !photoMatches(peerCert, peer)) throw AgentException.forbidden("节点证书与目录不一致");
        JsonNode manifest = envelope.manifest();
        if (!Crypto.verifyManifest(manifest, peerCert.getPublicKey())) throw AgentException.forbidden("传输清单签名无效");
        if (!state.nodeId.equals(text(manifest, "targetNodeId"))) throw AgentException.forbidden("该传输不是发送给本节点的");
        if (!peer.nodeId().equals(text(manifest, "senderNodeId"))) throw AgentException.forbidden("发送节点身份不一致");
        if (!Models.PROTOCOL_VERSION.equals(text(manifest, "protocolVersion"))) throw AgentException.conflict("协议版本不兼容");
        String transferId = text(manifest, "transferId");
        if (!TRANSFER_ID.matcher(transferId).matches()) throw AgentException.badRequest("transferId 无效");
        if (!manifest.path("items").isArray() || manifest.path("items").size() > 100) throw AgentException.badRequest("清单商品数量无效");
        long now = System.currentTimeMillis();
        long createdAt = manifest.path("createdAt").asLong(0);
        if (createdAt > now + 300_000 || createdAt < now - 7L * 24 * 3600_000) throw AgentException.badRequest("传输清单已过期");
        String manifestHash = manifestHash(manifest);
        Path targetDir = quarantineDir.resolve(transferId).normalize();
        if (!targetDir.getParent().equals(quarantineDir)) throw AgentException.badRequest("transferId 无效");
        Path packageFile = targetDir.resolve("package.json");
        if (Files.exists(packageFile)) {
            try {
                JsonNode existing = Crypto.JSON.readTree(packageFile.toFile());
                if (manifestHash.equals(existing.path("manifestHash").asText())) {
                    return new Receipt(true, transferId, manifestHash, existing.path("receivedAt").asLong());
                }
            } catch (Exception ignored) { /* verify below and overwrite only after full validation */ }
            throw AgentException.conflict("transferId 已存在且内容不同");
        }
        Map<String, JsonNode> media = new HashMap<>();
        JsonNode mediaNode = manifest.path("media");
        if (!mediaNode.isArray() || mediaNode.size() > 64) throw AgentException.badRequest("媒体清单无效");
        long declaredTotal = 0;
        for (JsonNode m : mediaNode) {
            String sha = m.path("sha256").asText("");
            String type = m.path("mediaType").asText("");
            long size = m.path("size").asLong(-1);
            if (!sha.matches("^[0-9a-f]{64}$") || !MEDIA_TYPES.contains(type) || size <= 0 || size > config.maxTransferBytes()) {
                throw AgentException.badRequest("媒体条目无效");
            }
            if (media.put(sha, m) != null) throw AgentException.badRequest("媒体清单包含重复条目");
            declaredTotal += size;
        }
        if (declaredTotal > config.maxTransferBytes()) throw AgentException.badRequest("传输包超过节点允许的大小上限");
        List<Blob> blobs = envelope.blobs() == null ? List.of() : envelope.blobs();
        if (blobs.size() != media.size()) throw AgentException.badRequest("媒体内容数量与清单不一致");
        List<DecodedBlob> decoded = new ArrayList<>();
        long actualTotal = 0;
        Set<String> seen = new HashSet<>();
        for (Blob blob : blobs) {
            JsonNode meta = media.get(blob.sha256());
            if (meta == null || !seen.add(blob.sha256())) throw AgentException.badRequest("媒体内容与清单不匹配");
            if (!meta.path("mediaType").asText().equals(blob.mediaType()) || meta.path("size").asLong() != blob.size()) {
                throw AgentException.badRequest("媒体元数据不一致");
            }
            byte[] bytes;
            try { bytes = Base64.getDecoder().decode(blob.data()); } catch (Exception ex) { throw AgentException.badRequest("媒体内容不是有效 base64"); }
            actualTotal += bytes.length;
            if (actualTotal > config.maxTransferBytes()) throw AgentException.badRequest("传输包超过节点允许的大小上限");
            if (bytes.length != blob.size() || !Crypto.sha256(bytes).equals(blob.sha256())) throw AgentException.badRequest("媒体 SHA-256 校验失败");
            decoded.add(new DecodedBlob(blob, bytes));
        }
        Path staging = quarantineDir.resolve(".staging-" + UUID.randomUUID()).normalize();
        try {
            Files.createDirectories(staging);
            for (DecodedBlob d : decoded) Files.write(staging.resolve(d.blob().sha256() + ".blob"), d.bytes());
            ObjectNode pkg = Crypto.JSON.createObjectNode();
            pkg.put("transferId", transferId);
            pkg.put("manifestHash", manifestHash);
            pkg.put("receivedAt", now);
            pkg.put("senderNodeId", peer.nodeId());
            pkg.put("verified", true);
            pkg.set("manifest", manifest);
            Files.writeString(staging.resolve("package.json"), Crypto.JSON.writeValueAsString(pkg), StandardCharsets.UTF_8);
            Files.move(staging, targetDir, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            deleteRecursively(staging);
            throw new AgentException(500, "QUARANTINE_FAILED", "无法将传输包写入隔离区");
        }
        audit("transfer_quarantined", "transferId=" + transferId + " sender=" + peer.nodeCode() + " bytes=" + actualTotal + " manifest=" + manifestHash);
        return new Receipt(true, transferId, manifestHash, now);
    }

    private record DecodedBlob(Blob blob, byte[] bytes) {}

    synchronized List<InboxPackage> listInbox() {
        ensureInitialized();
        List<InboxPackage> result = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(quarantineDir)) {
            List<Path> sorted = dirs.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .filter(p -> TRANSFER_ID.matcher(p.getFileName().toString()).matches())
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            for (Path dir : sorted) {
                Path pkgFile = dir.resolve("package.json");
                if (!Files.exists(pkgFile)) continue;
                try {
                    JsonNode pkg = Crypto.JSON.readTree(pkgFile.toFile());
                    JsonNode manifest = pkg.get("manifest");
                    List<Blob> blobs = new ArrayList<>();
                    for (JsonNode m : manifest.path("media")) {
                        String sha = m.path("sha256").asText();
                        Path file = dir.resolve(sha + ".blob");
                        if (!Files.exists(file)) throw new IOException("missing blob");
                        blobs.add(new Blob(sha, m.path("mediaType").asText(), m.path("size").asLong(-1), Crypto.base64(Files.readAllBytes(file))));
                    }
                    result.add(new InboxPackage(pkg.path("transferId").asText(), manifest, blobs, pkg.path("receivedAt").asLong()));
                } catch (Exception ex) {
                    audit("quarantine_read_failed", "dir=" + dir.getFileName());
                }
            }
        } catch (IOException ex) {
            throw new AgentException(500, "QUARANTINE_READ_FAILED", "读取隔离区失败");
        }
        return result;
    }

    synchronized void ackInbox(String transferId) {
        ensureInitialized();
        if (!TRANSFER_ID.matcher(transferId).matches()) throw AgentException.badRequest("transferId 无效");
        Path dir = quarantineDir.resolve(transferId).normalize();
        if (!quarantineDir.equals(dir.getParent())) throw AgentException.badRequest("transferId 无效");
        deleteRecursively(dir);
    }

    // ------------------------------------------------------------------ LAN discovery support

    synchronized String localNetworkFingerprint() {
        if (!state.initialized || state.rootCertPem == null) return null;
        return Crypto.sha256Text(state.rootCertPem);
    }

    synchronized String localNodeId() { return state.initialized ? state.nodeId : null; }

    synchronized IdentityResponse identity() {
        ensureInitialized();
        return new IdentityResponse(Models.PROTOCOL_VERSION, state.networkId, Crypto.sha256Text(state.rootCertPem),
                state.nodeId, state.nodeCode, state.nodeName, state.role, state.advertiseUrl, state.certificateFingerprint);
    }

    /**
     * Builds a signed announcement with public routing metadata only: node/network display names, codes,
     * advertise URLs, the public node certificate and protocol version. No account, credential, invite or
     * media data is ever placed in a beacon.
     */
    synchronized ObjectNode discoveryBeacon(String type, String nonce) {
        ensureInitialized();
        ObjectNode beacon = Crypto.JSON.createObjectNode();
        beacon.put("v", Models.PROTOCOL_VERSION);
        beacon.put("type", type);
        beacon.put("networkId", state.networkId);
        beacon.put("networkName", state.networkName);
        beacon.put("networkFingerprint", Crypto.sha256Text(state.rootCertPem));
        beacon.put("rootUrl", state.rootUrl);
        beacon.put("nodeId", state.nodeId);
        beacon.put("nodeCode", state.nodeCode);
        beacon.put("nodeName", state.nodeName);
        beacon.put("role", state.role);
        beacon.put("advertiseUrl", state.advertiseUrl);
        beacon.put("certificateFingerprint", state.certificateFingerprint);
        beacon.put("nodeCertPem", state.nodeCertPem);
        beacon.put("protocolVersion", Models.PROTOCOL_VERSION);
        beacon.put("nonce", nonce);
        beacon.put("ts", System.currentTimeMillis());
        beacon.put("signature", Crypto.sign(beacon.deepCopy(), privateKey("node")));
        return beacon;
    }

    synchronized boolean isTrustedNode(String nodeId, String certificateFingerprint) {
        if (!state.initialized || nodeId == null) return false;
        return state.nodes.stream().anyMatch(n -> n.nodeId().equals(nodeId)
                && !state.revokedNodeIds.contains(n.nodeId())
                && (certificateFingerprint == null || n.certificateFingerprint().equals(certificateFingerprint)));
    }

    /** Records (idempotently) that a discovered peer is already a trusted member of our network. */
    synchronized void ensureAssociation(DiscoveryPeer peer) {
        if (!state.initialized || peer == null) return;
        if (state.associations.stream().anyMatch(a -> a.nodeId().equals(peer.nodeId()))) return;
        NodeInfo node = state.nodes.stream().filter(n -> n.nodeId().equals(peer.nodeId())).findFirst().orElse(null);
        if (node == null || state.revokedNodeIds.contains(node.nodeId())) return;
        if (!node.certificateFingerprint().equals(peer.certificateFingerprint())) return;
        state.associations.add(new AssociationRecord(node.nodeId(), node.nodeCode(), node.nodeName(),
                node.advertiseUrl(), node.certificateFingerprint(), Crypto.sha256Text(state.rootCertPem),
                System.currentTimeMillis()));
        saveState();
    }

    synchronized List<AssociationRecord> associations() {
        ensureInitialized();
        return List.copyOf(state.associations);
    }

    /**
     * Links a discovered peer. The UDP beacon is only a hint: the claimed node is confirmed over mTLS
     * against our trusted root and must be an existing, non-revoked member of our own network.
     */
    synchronized AssociationRecord associateDiscovered(String nodeId, String advertiseUrl, String certificateFingerprint) {
        ensureInitialized();
        NodeInfo node = state.nodes.stream().filter(n -> n.nodeId().equals(nodeId)).findFirst()
                .orElseThrow(() -> AgentException.notFound("该设备不在当前可信网络中，请先使用邀请码加入其网络"));
        if (state.revokedNodeIds.contains(node.nodeId())) throw AgentException.forbidden("设备已被根节点撤销");
        if (certificateFingerprint == null || !node.certificateFingerprint().equals(certificateFingerprint)) {
            throw AgentException.badRequest("发现的设备证书指纹与可信目录不一致");
        }
        String url = normalizeUrl(advertiseUrl);
        IdentityResponse remote;
        try {
            remote = PeerClient.getMtl(url + "/peer/v1/identity", nodeCert(), rootCert(), privateKey("node"),
                    IdentityResponse.class, false);
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw AgentException.upstream("无法验证发现的设备: " + shortMessage(ex));
        }
        String localFingerprint = Crypto.sha256Text(state.rootCertPem);
        if (remote == null || !state.networkId.equals(remote.networkId())
                || !localFingerprint.equals(remote.networkFingerprint())) {
            throw AgentException.forbidden("发现设备的网络身份与本机不一致");
        }
        if (!node.nodeId().equals(remote.nodeId()) || !node.certificateFingerprint().equals(remote.certificateFingerprint())) {
            throw AgentException.forbidden("发现设备的节点身份与可信目录不一致");
        }
        long now = System.currentTimeMillis();
        AssociationRecord record = new AssociationRecord(node.nodeId(), node.nodeCode(), node.nodeName(),
                normalizeUrl(node.advertiseUrl()), node.certificateFingerprint(), localFingerprint, now);
        state.associations.removeIf(a -> a.nodeId().equals(node.nodeId()));
        state.associations.add(record);
        saveState();
        audit("node_associated", "node=" + node.nodeCode() + " nodeId=" + node.nodeId());
        return record;
    }

    // ------------------------------------------------------------------ helpers
    private AccountRecord requireActiveActor(String actorUid) {
        AccountRecord actor = state.accounts.stream().filter(a -> a.accountUid().equals(actorUid)).findFirst()
                .orElseThrow(() -> AgentException.unauthorized("操作账号不存在"));
        if (!"ACTIVE".equals(actor.status()) || !ancestorsActive(actor.parentUid())) {
            throw AgentException.forbidden("操作账号已停用或上级已停用");
        }
        return actor;
    }

    boolean ancestorsActive(String parentUid) {
        String parent = parentUid;
        int depth = 0;
        while (parent != null && depth++ < 32) {
            String current = parent;
            AccountRecord p = state.accounts.stream().filter(a -> a.accountUid().equals(current)).findFirst().orElse(null);
            if (p == null || !"ACTIVE".equals(p.status())) return false;
            parent = p.parentUid();
        }
        return parent == null;
    }

    private boolean isAncestor(String candidateAncestorUid, String parentUid) {
        String current = parentUid;
        int depth = 0;
        while (current != null && depth++ < 32) {
            if (current.equals(candidateAncestorUid)) return true;
            String lookup = current;
            AccountRecord p = state.accounts.stream().filter(a -> a.accountUid().equals(lookup)).findFirst().orElse(null);
            current = p == null ? null : p.parentUid();
        }
        return false;
    }

    private boolean isDescendant(String ancestorUid, String candidateUid) {
        AccountRecord candidate = state.accounts.stream().filter(a -> a.accountUid().equals(candidateUid)).findFirst().orElse(null);
        return candidate != null && isAncestor(ancestorUid, candidate.parentUid());
    }

    private AccountRecord signAccount(AccountRecord account) {
        return account.withSignature(Crypto.sign(account.withSignature(null), privateKey("node")));
    }

    private X509Certificate nodeCert() { return Crypto.certFromPem(state.nodeCertPem); }
    private X509Certificate rootCert() { return Crypto.certFromPem(state.rootCertPem); }

    private boolean photoMatches(X509Certificate provided, NodeInfo info) {
        try {
            return Crypto.fingerprint(provided).equals(info.certificateFingerprint())
                    && Crypto.encodePublic(provided.getPublicKey()).equals(Crypto.encodePublic(Crypto.certFromPem(info.certPem()).getPublicKey()));
        } catch (Exception ex) { return false; }
    }

    private String uniqueNodeCode() {
        for (int attempt = 0; attempt < 50; attempt++) {
            StringBuilder sb = new StringBuilder();
            java.security.SecureRandom random = new java.security.SecureRandom();
            for (int i = 0; i < 6; i++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            String code = sb.toString();
            if (state.nodes == null || state.nodes.stream().noneMatch(n -> n.nodeCode().equals(code))) return code;
        }
        throw new IllegalStateException("无法生成唯一节点码");
    }

    private void replaceNode(List<NodeInfo> nodes, NodeInfo replacement) {
        for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).nodeId().equals(replacement.nodeId())) nodes.set(i, replacement);
    }

    private String validateUsername(String value) {
        String username = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!USERNAME.matcher(username).matches()) throw AgentException.badRequest("用户名需为 3-32 位小写字母开头，可含数字、下划线、点和短横线");
        return username;
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.length() > 128) throw AgentException.badRequest("密码长度需为 12-128 位");
    }

    private String cleanText(String value, String label, int min, int max) {
        String v = value == null ? "" : value.trim();
        if (v.length() < min || v.length() > max) throw AgentException.badRequest(label + "长度需为 " + min + "-" + max + " 个字符");
        return v;
    }

    private URI httpsUri(String url, String label) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawQuery() != null || uri.getRawUserInfo() != null) {
                throw new IllegalArgumentException();
            }
            return uri;
        } catch (Exception ex) { throw AgentException.badRequest(label + " 必须是 https:// 地址"); }
    }

    private String normalizeUrl(String url) {
        String value = url.trim();
        URI uri = httpsUri(value, "节点地址");
        return uri.toString().replaceAll("/+$", "");
    }

    private String text(JsonNode node, String field) { return node.path(field).asText(""); }

    /**
     * Content hash of the signed manifest. The ECDSA signature is intentionally excluded:
     * every signature is randomized, so including it would make an honest retry look like a conflict.
     */
    private String manifestHash(JsonNode manifest) {
        try {
            ObjectNode content = manifest.deepCopy();
            content.remove("signature");
            return Crypto.sha256Text(Crypto.JSON.writeValueAsString(Crypto.canonicalTree(content)));
        }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    /**
     * Reuses the first timestamp for a given outbound transferId. This keeps manifest hashes stable
     * across retries after a lost response, while a changed body under the same id still conflicts.
     */
    private long outboundCreatedAt(String transferId) {
        Path outbox = config.dataDir().resolve("outbox");
        Path entry = outbox.resolve(transferId + ".json");
        try {
            if (Files.exists(entry)) {
                JsonNode existing = Crypto.JSON.readTree(entry.toFile());
                if (existing.path("createdAt").isNumber()) return existing.get("createdAt").asLong();
            }
            long now = System.currentTimeMillis();
            Files.createDirectories(outbox);
            ObjectNode record = Crypto.JSON.createObjectNode();
            record.put("transferId", transferId);
            record.put("createdAt", now);
            Path tmp = outbox.resolve(transferId + ".json.tmp");
            Files.writeString(tmp, Crypto.JSON.writeValueAsString(record), StandardCharsets.UTF_8);
            Files.move(tmp, entry, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return now;
        } catch (IOException ex) {
            throw new AgentException(500, "OUTBOX_FAILED", "无法保存出站传输记录");
        }
    }

    private String shortMessage(Exception ex) { return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage(); }

    private void deleteRecursively(Path path) {
        if (!Files.exists(path)) return;
        try (Stream<Path> stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        } catch (IOException ignored) {}
    }

    private void audit(String event, String detail) {
        try {
            ObjectNode node = Crypto.JSON.createObjectNode();
            node.put("at", Instant.now().toString());
            node.put("event", event);
            node.put("node", state.nodeCode);
            node.put("detail", detail);
            Files.writeString(auditFile, Crypto.JSON.writeValueAsString(node) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) { /* audit must never break the request path */ }
    }
}
