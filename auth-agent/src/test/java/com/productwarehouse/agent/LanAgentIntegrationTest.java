package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.productwarehouse.agent.Models.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LanAgentIntegrationTest {
    private static final String TOKEN = "test-agent-ipc-token-0123456789";
    private static final String PASSWORD = "Admin@12345678";
    private final List<AgentServer> servers = new ArrayList<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    @AfterEach
    void tearDown() {
        for (AgentServer server : servers) server.stop();
        servers.clear();
    }

    private record Node(AgentStore store, AgentServer server, int controlPort, AgentStore.AgentConfig config) {}

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private Node startNode(Path dataDir) throws Exception {
        int peerPort = freePort();
        int controlPort = freePort();
        AgentStore.AgentConfig config = new AgentStore.AgentConfig(dataDir, "https://127.0.0.1:" + peerPort,
                peerPort, controlPort, TOKEN, 8 * 1024 * 1024);
        AgentStore store = new AgentStore(config);
        AgentServer server = new AgentServer(store);
        server.start();
        servers.add(server);
        return new Node(store, server, controlPort, config);
    }

    private JsonNode call(Node node, String method, String path, Object body) throws Exception {
        return call(node.controlPort(), method, path, body);
    }

    private JsonNode call(int controlPort, String method, String path, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + controlPort + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + TOKEN)
                .header("Content-Type", "application/json");
        if ("GET".equals(method)) builder.GET();
        else builder.POST(HttpRequest.BodyPublishers.ofByteArray(Crypto.JSON.writeValueAsBytes(body == null ? java.util.Map.of() : body)));
        HttpResponse<byte[]> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        return Crypto.JSON.readTree(response.body());
    }

    private static <T> T convert(JsonNode node, Class<T> type) {
        try { return Crypto.JSON.treeToValue(node, type); }
        catch (Exception ex) { throw new AssertionError(ex); }
    }

    @Test
    void enrollCrossNodeLoginSyncAndDirectoryProtection(@TempDir Path tmp) throws Exception {
        Node root = startNode(tmp.resolve("root"));
        Status initialized = convert(call(root, "POST", "/control/network/init", new InitRequest(
                "产品仓库局域网", "总部主机", "admin", "系统管理员", PASSWORD)), Status.class);
        assertTrue(initialized.initialized());
        assertEquals("ROOT", initialized.role());
        assertTrue(initialized.rootUrl().startsWith("https://127.0.0.1:"));

        // A second init on the same root is rejected.
        JsonNode duplicateInit = call(root, "POST", "/control/network/init", new InitRequest(
                "另一个网络", "总部主机", "admin2", "管理员", PASSWORD));
        assertEquals("CONFLICT", duplicateInit.path("error").asText(), "duplicate init: " + duplicateInit);

        JsonNode inviteJson = call(root, "POST", "/control/network/invites", java.util.Map.of("ttlSeconds", 600));
        InviteInfo invite = convert(inviteJson, InviteInfo.class);
        assertTrue(invite.code().startsWith("PW1."));
        assertNull(invite.usedAt());

        Node member = startNode(tmp.resolve("member"));
        // The member's peer HTTPS service is lazily started after join.
        JsonNode joinedJson = call(member, "POST", "/control/network/join", new JoinRequest(invite.code(), "一号门店主机"));
        Status joined = convert(joinedJson, Status.class);
        assertTrue(joined.initialized(), "join failed: " + joinedJson);
        assertEquals("MEMBER", joined.role());
        assertEquals(initialized.networkId(), joined.networkId());
        assertNotEquals(initialized.nodeId(), joined.nodeId());
        assertNotEquals(initialized.nodeCode(), joined.nodeCode());

        // Invite is single-use.
        Node third = startNode(tmp.resolve("third"));
        JsonNode reuse = call(third, "POST", "/control/network/join", new JoinRequest(invite.code(), "第三台"));
        assertEquals("CONFLICT", reuse.path("error").asText(), "reuse result: " + reuse);
        assertFalse(reuse.has("nodeId"));
        third.server().stop();

        // Wrong password is rejected over the cross-node verification path.
        JsonNode wrong = call(member, "POST", "/control/login", new LoginRequest("admin@" + initialized.nodeCode(), "Wrong-password-123"));
        assertEquals("UNAUTHORIZED", wrong.path("error").asText(), "wrong password: " + wrong);

        JsonNode rootLoginJson = call(root, "POST", "/control/login", new LoginRequest("admin", PASSWORD));
        assertTrue(rootLoginJson.hasNonNull("account"), "root login failed: " + rootLoginJson);
        LoginResponse rootLogin = convert(rootLoginJson, LoginResponse.class);
        assertEquals("ADMIN", rootLogin.account().role());
        assertEquals(initialized.nodeId(), rootLogin.account().homeNodeId());
        assertEquals(initialized.nodeId(), rootLogin.assertion().issuerNodeId());
        assertEquals(initialized.nodeId(), rootLogin.assertion().audienceNodeId());
        long firstIssuedAt = rootLogin.assertion().iat();
        assertTrue(rootLogin.assertion().signature() != null && !rootLogin.assertion().signature().isBlank());

        // Root creates a supervisor; the member's next sync receives the root-signed account record.
        AccountRecord supervisor = convert(call(root, "POST", "/control/accounts/create",
                new CreateAccountRequest(rootLogin.account().accountUid(), "super1", "运营主管", "Supervisor@123")), AccountRecord.class);
        assertEquals("SUPERVISOR", supervisor.role());
        assertEquals(rootLogin.account().accountUid(), supervisor.parentUid());
        assertEquals("super1@" + initialized.nodeCode().toLowerCase(), supervisor.handle());
        JsonNode sync = call(member, "POST", "/control/network/sync", null);
        assertTrue(sync.path("initialized").asBoolean(), "sync result: " + sync);

        JsonNode accounts = call(member, "GET", "/control/accounts", null);
        boolean hasSupervisor = false;
        for (JsonNode account : accounts) if (supervisor.accountUid().equals(account.path("accountUid").asText())) hasSupervisor = true;
        assertTrue(hasSupervisor, "root account not synced: " + accounts);

        // Cross-node login: member verifies the supervisor's password at the home node and checks the
        // signed audience-bound assertion before accepting it.
        JsonNode remoteLoginJson = call(member, "POST", "/control/login",
                new LoginRequest("super1@" + initialized.nodeCode(), "Supervisor@123"));
        LoginResponse remoteLogin = convert(remoteLoginJson, LoginResponse.class);
        assertEquals(supervisor.accountUid(), remoteLogin.account().accountUid());
        assertEquals(initialized.nodeId(), remoteLogin.assertion().issuerNodeId());
        assertEquals(joined.nodeId(), remoteLogin.assertion().audienceNodeId());
        assertEquals(remoteLogin.account().role(), remoteLogin.assertion().role());
        assertNotEquals(rootLogin.assertion().nonce(), remoteLogin.assertion().nonce());
        assertNotEquals(firstIssuedAt, remoteLogin.assertion().iat());
        JsonNode memberAccounts = call(member, "GET", "/control/accounts", null);
        for (JsonNode account : memberAccounts) {
            if (supervisor.accountUid().equals(account.path("accountUid").asText())) {
                assertEquals("SUPERVISOR", account.path("role").asText());
            }
        }

        // Disable the supervisor at the home node: remote login must then fail.
        AccountRecord disabled = convert(call(root, "POST", "/control/accounts/" + supervisor.accountUid() + "/status",
                new UpdateStatusRequest(rootLogin.account().accountUid(), "DISABLED")), AccountRecord.class);
        assertEquals(supervisor.accountUid(), disabled.accountUid());
        assertEquals("DISABLED", disabled.status());
        JsonNode disabledLogin = call(member, "POST", "/control/login",
                new LoginRequest("super1@" + initialized.nodeCode(), "Supervisor@123"));
        assertEquals("UNAUTHORIZED", disabledLogin.path("error").asText(), "disabled login: " + disabledLogin);
    }

    @Test
    void transferIsSignedQuarantinedIdempotentAndAckable(@TempDir Path tmp) throws Exception {
        Node root = startNode(tmp.resolve("root"));
        Status rootStatus = convert(call(root, "POST", "/control/network/init", new InitRequest(
                "产品仓库局域网", "总部主机", "admin", "系统管理员", PASSWORD)), Status.class);
        InviteInfo invite = convert(call(root, "POST", "/control/network/invites", java.util.Map.of()), InviteInfo.class);
        Node member = startNode(tmp.resolve("member"));
        Status memberStatus = convert(call(member, "POST", "/control/network/join", new JoinRequest(invite.code(), "门店主机")), Status.class);
        assertTrue(memberStatus.initialized());
        JsonNode loginJson = call(root, "POST", "/control/login", new LoginRequest("admin", PASSWORD));
        assertTrue(loginJson.hasNonNull("account"), "root login failed: " + loginJson);
        LoginResponse login = convert(loginJson, LoginResponse.class);
        assertEquals("ADMIN", login.account().role());

        byte[] image = "fake-png-bytes-for-agent-test".getBytes(StandardCharsets.UTF_8);
        String sha = Crypto.sha256(image);
        ObjectNode manifest = Crypto.JSON.createObjectNode();
        manifest.put("productNo", "P-LAN-0001");
        manifest.putArray("items").addObject().put("title", "LAN 下发商品").put("stock", 12);
        manifest.putArray("media").addObject().put("sha256", sha).put("mediaType", "image/png")
                .put("size", image.length).put("fileName", "cover.png");
        String transferId = UUID.randomUUID().toString();
        SendRequest send = new SendRequest(transferId, memberStatus.nodeId(), login.account().accountUid(), manifest,
                List.of(new Blob(sha, "image/png", image.length, Crypto.base64(image))));
        Receipt receipt = convert(call(root, "POST", "/control/transfers/send", send), Receipt.class);
        assertTrue(receipt.accepted());
        assertEquals(transferId, receipt.transferId());
        assertFalse(receipt.manifestHash().isBlank());
        assertTrue(receipt.receivedAt() > 0);

        JsonNode inbox = call(member, "GET", "/control/inbox", null);
        assertEquals(1, inbox.size(), "inbox: " + inbox);
        assertEquals(transferId, inbox.get(0).path("transferId").asText());
        assertEquals("P-LAN-0001", inbox.get(0).path("manifest").path("productNo").asText());
        assertEquals("LAN 下发商品", inbox.get(0).path("manifest").path("items").get(0).path("title").asText());
        assertEquals(sha, inbox.get(0).path("blobs").get(0).path("sha256").asText());
        assertEquals(Crypto.base64(image), inbox.get(0).path("blobs").get(0).path("data").asText());
        // Quarantine on disk contains package.json and content-addressed blob.
        Path q = tmp.resolve("member").resolve("quarantine").resolve(transferId);
        assertTrue(java.nio.file.Files.exists(q.resolve("package.json")));
        assertTrue(java.nio.file.Files.exists(q.resolve(sha + ".blob")));

        // Same id + identical manifest: idempotent, no duplicate inbox record.
        Receipt repeated = convert(call(root, "POST", "/control/transfers/send", send), Receipt.class);
        assertEquals(receipt.receivedAt(), repeated.receivedAt());
        assertEquals(1, call(member, "GET", "/control/inbox", null).size());

        // Same id + different content: conflict, never silently overwritten.
        ObjectNode changed = manifest.deepCopy();
        changed.withArray("items").addObject().put("title", "篡改后的商品");
        JsonNode conflict = call(root, "POST", "/control/transfers/send",
                new SendRequest(transferId, memberStatus.nodeId(), login.account().accountUid(), changed, send.blobs()));
        assertEquals("CONFLICT", conflict.path("error").asText(), "conflict: " + conflict);

        // Payload tampering is rejected before anything reaches the quarantine directory.
        byte[] wrong = "different-bytes".getBytes(StandardCharsets.UTF_8);
        String badId = UUID.randomUUID().toString();
        ObjectNode bad = Crypto.JSON.createObjectNode();
        bad.put("productNo", "P-LAN-0002");
        bad.putArray("items").addObject().put("title", "坏包");
        bad.putArray("media").addObject().put("sha256", sha).put("mediaType", "image/png").put("size", image.length);
        JsonNode rejected = call(root, "POST", "/control/transfers/send",
                new SendRequest(badId, memberStatus.nodeId(), login.account().accountUid(), bad,
                        List.of(new Blob(sha, "image/png", image.length, Crypto.base64(wrong)))));
        assertEquals("BAD_REQUEST", rejected.path("error").asText(), "tampered payload should be rejected: " + rejected);
        assertFalse(java.nio.file.Files.exists(tmp.resolve("member").resolve("quarantine").resolve(badId)));
        assertEquals(1, call(member, "GET", "/control/inbox", null).size());

        JsonNode ack = call(member, "POST", "/control/inbox/" + transferId + "/ack", null);
        assertTrue(ack.path("ok").asBoolean());
        assertEquals(0, call(member, "GET", "/control/inbox", null).size());
        assertFalse(java.nio.file.Files.exists(q));
        assertNotEquals(rootStatus.nodeId(), memberStatus.nodeId());
    }
}
