package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.productwarehouse.agent.Models.*;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.TrustManagerFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loopback control API for the local backend and a certificate-authenticated LAN peer API.
 * The control API is the only way for the backend to ask the agent to sign or decrypt anything.
 */
final class AgentServer {
    private static final Pattern UID_STATUS = Pattern.compile("^/control/accounts/([^/]+)/status$");
    private static final Pattern INBOX_ACK = Pattern.compile("^/control/inbox/([^/]+)/ack$");

    private final AgentStore store;
    private final AgentStore.AgentConfig config;
    private final DiscoveryService discovery;
    private final Object lifecycle = new Object();
    private HttpServer controlServer;
    private HttpsServer peerServer;
    private ExecutorService controlPool;
    private ExecutorService peerPool;
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    AgentServer(AgentStore store) {
        this.store = store;
        this.config = store.config();
        this.discovery = new DiscoveryService(store);
    }

    void start() throws IOException {
        controlPool = Executors.newFixedThreadPool(4, daemonOrNamed("pw-agent-control"));
        controlServer = HttpServer.create(new InetSocketAddress("127.0.0.1", config.controlPort()), 32);
        controlServer.createContext("/", this::handleControl);
        controlServer.setExecutor(controlPool);
        controlServer.start();
        ensurePeerStarted();
        discovery.start();
    }

    private void ensurePeerStarted() throws IOException {
        synchronized (lifecycle) {
            if (peerServer != null || stopped.get()) return;
            if (!store.status().initialized()) return;
            try {
                AgentStore.PeerTlsMaterial material = store.peerTlsMaterial();
                char[] password = "pw-agent-server".toCharArray();
                KeyStore keyStore = KeyStore.getInstance("PKCS12");
                keyStore.load(null, null);
                keyStore.setKeyEntry("node", material.nodeKey(), password,
                        new Certificate[]{material.nodeCert(), material.rootCert()});
                KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                kmf.init(keyStore, password);
                KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
                trustStore.load(null, null);
                trustStore.setCertificateEntry("root", material.rootCert());
                TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                tmf.init(trustStore);
                SSLContext sslContext = SSLContext.getInstance("TLSv1.3");
                sslContext.init(kmf.getKeyManagers(), tmf.getTrustManagers(), new SecureRandom());
                HttpsServer server = HttpsServer.create(new InetSocketAddress(config.peerPort()), 64);
                server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
                    @Override
                    public void configure(HttpsParameters params) {
                        SSLParameters parameters = getSSLContext().getDefaultSSLParameters();
                        parameters.setProtocols(new String[]{"TLSv1.3"});
                        parameters.setWantClientAuth(true);
                        params.setSSLParameters(parameters);
                    }
                });
                peerPool = Executors.newFixedThreadPool(8, daemonOrNamed("pw-agent-peer"));
                server.createContext("/", this::handlePeer);
                server.setExecutor(peerPool);
                server.start();
                peerServer = server;
            } catch (IOException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IOException("无法启动节点局域网 TLS 服务", ex);
            }
        }
    }

    void stop() {
        if (!stopped.compareAndSet(false, true)) return;
        synchronized (lifecycle) {
            discovery.stop();
            if (controlServer != null) controlServer.stop(0);
            if (peerServer != null) peerServer.stop(0);
            if (controlPool != null) controlPool.shutdownNow();
            if (peerPool != null) peerPool.shutdownNow();
        }
    }

    private static java.util.concurrent.ThreadFactory daemonOrNamed(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        };
    }

    // ------------------------------------------------------------------ control API

    private void handleControl(HttpExchange exchange) {
        try {
            if (!authorized(exchange)) {
                throw AgentException.unauthorized("本机认证助手 token 无效");
            }
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("GET".equals(method) && "/control/health".equals(path)) {
                send(exchange, 200, java.util.Map.of("ok", true));
                return;
            }
            if ("GET".equals(method) && "/control/status".equals(path)) {
                send(exchange, 200, store.status());
                return;
            }
            if ("GET".equals(method) && "/control/nodes".equals(path)) {
                send(exchange, 200, store.nodes());
                return;
            }
            if ("GET".equals(method) && "/control/accounts".equals(path)) {
                send(exchange, 200, store.accounts());
                return;
            }
            if ("GET".equals(method) && "/control/directory".equals(path)) {
                send(exchange, 200, store.directorySnapshot());
                return;
            }
            if ("GET".equals(method) && "/control/discovery".equals(path)) {
                send(exchange, 200, discovery.state());
                return;
            }
            if ("POST".equals(method) && "/control/discovery/config".equals(path)) {
                Models.DiscoveryConfigRequest request = body(exchange, Models.DiscoveryConfigRequest.class);
                if (request.enabled() == null) throw AgentException.badRequest("缺少 enabled");
                send(exchange, 200, discovery.setEnabled(request.enabled()));
                return;
            }
            if ("POST".equals(method) && "/control/discovery/scan".equals(path)) {
                send(exchange, 200, discovery.scanNow());
                return;
            }
            if ("POST".equals(method) && "/control/discovery/join".equals(path)) {
                Status status = discovery.joinDiscovered(body(exchange, Models.DiscoveryJoinRequest.class));
                ensurePeerStarted();
                send(exchange, 200, status);
                return;
            }
            if ("POST".equals(method) && "/control/discovery/associate".equals(path)) {
                Models.DiscoveryAssociateRequest request = body(exchange, Models.DiscoveryAssociateRequest.class);
                send(exchange, 200, discovery.associate(request.nodeId()));
                return;
            }
            if ("GET".equals(method) && "/control/associations".equals(path)) {
                send(exchange, 200, discovery.associations());
                return;
            }
            if ("POST".equals(method) && "/control/network/init".equals(path)) {
                Status status = store.initRoot(body(exchange, InitRequest.class));
                ensurePeerStarted();
                send(exchange, 200, status);
                return;
            }
            if ("POST".equals(method) && "/control/network/join".equals(path)) {
                Status status = store.joinNetwork(body(exchange, JoinRequest.class));
                ensurePeerStarted();
                send(exchange, 200, status);
                return;
            }
            if ("POST".equals(method) && "/control/network/invites".equals(path)) {
                JsonNode request = rawBody(exchange);
                long ttl = request.path("ttlSeconds").asLong(600);
                send(exchange, 200, store.createInvite(ttl));
                return;
            }
            if ("POST".equals(method) && "/control/network/sync".equals(path)) {
                store.syncFromRoot();
                store.pushLocalAccounts();
                send(exchange, 200, store.status());
                return;
            }
            if ("POST".equals(method) && "/control/login".equals(path)) {
                send(exchange, 200, store.login(body(exchange, LoginRequest.class)));
                return;
            }
            if ("POST".equals(method) && "/control/accounts/create".equals(path)) {
                send(exchange, 200, store.createAccount(body(exchange, CreateAccountRequest.class)));
                return;
            }
            Matcher status = UID_STATUS.matcher(path);
            if ("POST".equals(method) && status.matches()) {
                UpdateStatusRequest request = body(exchange, UpdateStatusRequest.class);
                send(exchange, 200, store.updateAccountStatus(request.actorUid(), status.group(1), request.status()));
                return;
            }
            if ("POST".equals(method) && "/control/transfers/send".equals(path)) {
                send(exchange, 200, store.sendTransfer(body(exchange, SendRequest.class)));
                return;
            }
            if ("GET".equals(method) && "/control/inbox".equals(path)) {
                send(exchange, 200, store.listInbox());
                return;
            }
            Matcher ack = INBOX_ACK.matcher(path);
            if ("POST".equals(method) && ack.matches()) {
                store.ackInbox(ack.group(1));
                send(exchange, 200, java.util.Map.of("ok", true));
                return;
            }
            throw AgentException.notFound("认证助手接口不存在");
        } catch (AgentException ex) {
            sendError(exchange, ex.status(), ex.code(), ex.getMessage());
        } catch (Throwable ex) {
            ex.printStackTrace(System.err);
            sendError(exchange, 500, "AGENT_INTERNAL_ERROR", "认证助手处理请求失败");
        } finally {
            exchange.close();
        }
    }

    private boolean authorized(HttpExchange exchange) {
        List<String> headers = exchange.getRequestHeaders().get("Authorization");
        if (headers == null || headers.isEmpty()) return false;
        String header = headers.get(0);
        String expected = "Bearer " + config.token();
        return MessageDigest.isEqual(header.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ peer API (TLS + mTLS)

    private void handlePeer(HttpExchange exchange) {
        try {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("POST".equals(method) && "/peer/v1/enroll".equals(path)) {
                send(exchange, 200, store.enrollFromInvite(body(exchange, EnrollRequest.class)));
                return;
            }
            NodeInfo peer = requirePeer(exchange);
            if ("GET".equals(method) && "/peer/v1/identity".equals(path)) {
                send(exchange, 200, store.identity());
                return;
            }
            if ("GET".equals(method) && "/peer/v1/directory/snapshot".equals(path)) {
                send(exchange, 200, store.directorySnapshot());
                return;
            }
            if ("POST".equals(method) && "/peer/v1/directory/accounts".equals(path)) {
                DirectoryPushRequest push = body(exchange, DirectoryPushRequest.class);
                store.acceptPeerAccount(peer.nodeId(), push.account());
                send(exchange, 200, java.util.Map.of("ok", true));
                return;
            }
            if ("POST".equals(method) && "/peer/v1/auth/verify".equals(path)) {
                VerifyRequest request = body(exchange, VerifyRequest.class);
                send(exchange, 200, store.verifyRemote(request));
                return;
            }
            if ("POST".equals(method) && "/peer/v1/transfers".equals(path)) {
                X509Certificate cert = peerCertificate(exchange);
                Envelope envelope = body(exchange, Envelope.class);
                send(exchange, 200, store.receiveTransfer(envelope, cert, peer.nodeId()));
                return;
            }
            throw AgentException.notFound("节点协作接口不存在");
        } catch (AgentException ex) {
            sendError(exchange, ex.status(), ex.code(), ex.getMessage());
        } catch (Throwable ex) {
            ex.printStackTrace(System.err);
            sendError(exchange, 500, "AGENT_INTERNAL_ERROR", "认证助手处理节点请求失败");
        } finally {
            exchange.close();
        }
    }

    private X509Certificate peerCertificate(HttpExchange exchange) {
        try {
            if (exchange instanceof HttpsExchange https) {
                Certificate[] chain = https.getSSLSession().getPeerCertificates();
                if (chain != null && chain.length > 0 && chain[0] instanceof X509Certificate cert) return cert;
            }
        } catch (SSLPeerUnverifiedException ignored) { /* no client certificate */ }
        return null;
    }

    private NodeInfo requirePeer(HttpExchange exchange) {
        X509Certificate cert = peerCertificate(exchange);
        if (cert == null) throw AgentException.unauthorized("节点接口需要有效的 mTLS 客户端证书");
        String fingerprint = Crypto.fingerprint(cert);
        return store.nodes().stream().filter(n -> n.certificateFingerprint().equals(fingerprint)).findFirst()
                .orElseThrow(() -> AgentException.forbidden("客户端证书不属于当前网络中的可信节点"));
    }

    // ------------------------------------------------------------------ HTTP helpers

    private JsonNode rawBody(HttpExchange exchange) throws IOException {
        byte[] bytes = readLimited(exchange.getRequestBody(), maxBodyBytes());
        if (bytes.length == 0) return Crypto.JSON.createObjectNode();
        try {
            JsonNode node = Crypto.JSON.readTree(bytes);
            if (node == null || !node.isObject()) throw new IOException("body must be object");
            return node;
        } catch (IOException ex) {
            throw AgentException.badRequest("请求体不是有效的 JSON 对象");
        }
    }

    private <T> T body(HttpExchange exchange, Class<T> type) throws IOException {
        byte[] bytes = readLimited(exchange.getRequestBody(), maxBodyBytes());
        if (bytes.length == 0) throw AgentException.badRequest("请求体不能为空");
        try {
            return Crypto.JSON.readValue(bytes, type);
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw AgentException.badRequest("请求体格式无效");
        }
    }

    private long maxBodyBytes() {
        return Math.max(4L * 1024 * 1024, config.maxTransferBytes() * 2 + 8L * 1024 * 1024);
    }

    private static byte[] readLimited(InputStream in, long max) throws IOException {
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16_384];
            long total = 0;
            int n;
            while ((n = in.read(buffer)) >= 0) {
                total += n;
                if (total > max) throw new AgentException(413, "PAYLOAD_TOO_LARGE", "请求体超过节点允许的大小上限");
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private void send(HttpExchange exchange, int status, Object value) {
        try {
            byte[] bytes = Crypto.JSON.writeValueAsBytes(value);
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "application/json; charset=utf-8");
            headers.set("Cache-Control", "no-store");
            headers.set("X-Content-Type-Options", "nosniff");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        } catch (Throwable ex) {
            ex.printStackTrace(System.err);
        }
    }

    private void sendError(HttpExchange exchange, int status, String code, String message) {
        try {
            ObjectNode error = Crypto.JSON.createObjectNode();
            error.put("error", code);
            error.put("message", message);
            byte[] bytes = Crypto.JSON.writeValueAsBytes(error);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        } catch (Throwable ignored) {}
    }

}
