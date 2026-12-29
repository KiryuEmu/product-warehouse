package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.shop.entity.ShopWeChatCredential;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import com.productwarehouse.shop.service.CredentialCipher;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Verifies the WeChat Shop stable access-token flow: official payload shape, format checks,
 * real HTTP detection before saving, encrypted storage, blank-secret update semantics and
 * that distributed shop recipients cannot see credential metadata.
 *
 * <p>The WeChat endpoint is replaced by a local HTTP server that speaks the documented
 * getStableAccessToken JSON contract. No real AppID/AppSecret is needed.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeChatCredentialIntegrationTest {

    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final String INVALID_SECRET = "00000000000000000000000000000000";
    private static final String VALID_SECRET = "0123456789abcdef0123456789ABCDEF";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<JsonNode> REQUESTS = new ArrayList<>();
    private static final AtomicInteger TOKEN_SEQUENCE = new AtomicInteger();
    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static final HttpServer SERVER;
    private static final int PORT;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            SERVER.createContext("/cgi-bin/stable_token", WeChatCredentialIntegrationTest::handleToken);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void handleToken(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "{\"errcode\":43002,\"errmsg\":\"require POST method\"}");
            return;
        }
        // The real WeChat gateway rejects chunked POST bodies (no Content-Length) with an
        // empty HTTP 412; the local stub must enforce the same wire requirement so a
        // regression to streaming/chunked writes cannot pass this suite again.
        String contentLength = exchange.getRequestHeaders().getFirst("Content-Length");
        String transferEncoding = exchange.getRequestHeaders().getFirst("Transfer-Encoding");
        if (contentLength == null || contentLength.isBlank()
                || (transferEncoding != null && transferEncoding.toLowerCase().contains("chunked"))) {
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(412, -1);
            exchange.close();
            return;
        }
        JsonNode body = MAPPER.readTree(exchange.getRequestBody());
        synchronized (REQUESTS) {
            REQUESTS.add(body);
        }
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().contains("application/json")) {
            respond(exchange, 200, "{\"errcode\":47001,\"errmsg\":\"content type invalid\"}");
            return;
        }
        if (INVALID_SECRET.equals(body.path("secret").asText())) {
            respond(exchange, 200, "{\"errcode\":40125,\"errmsg\":\"invalid appsecret\"}");
            return;
        }
        String token = (body.path("force_refresh").asBoolean(false) ? "TEST_REFRESHED_TOKEN_" : "TEST_ACCESS_TOKEN_")
                + TOKEN_SEQUENCE.incrementAndGet();
        respond(exchange, 200, "{\"access_token\":\"" + token + "\",\"expires_in\":7200}");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    @DynamicPropertySource
    static void wechatProperties(DynamicPropertyRegistry registry) {
        registry.add("app.wechat.stable-token-url",
                () -> "http://127.0.0.1:" + PORT + "/cgi-bin/stable_token");
        registry.add("app.wechat.timeout-seconds", () -> "2");
        registry.add("app.wechat.credential-key", () -> "integration-test-wechat-master-key-0123456789");
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private ShopWeChatCredentialRepository credentialRepository;

    @Autowired
    private CredentialCipher credentialCipher;

    @BeforeEach
    void clearRequests() {
        synchronized (REQUESTS) {
            REQUESTS.clear();
        }
    }

    @Test
    void checkValidatesFormatCallsWeChatAndNeverPersistsOrLeaksSecrets() throws Exception {
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        long credentialsBefore = credentialRepository.count();

        JsonNode badFormat = body(mockMvc.perform(post("/api/shops/wechat-credential/check")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("appId", "wx-too-short", "appSecret", VALID_SECRET))))
                .andReturn());
        assertThat(badFormat.path("code").asInt()).isEqualTo(400);
        assertThat(badFormat.path("message").asText()).contains("appid 格式不正确");
        assertThat(requests()).isEmpty();

        MvcResult ok = mockMvc.perform(post("/api/shops/wechat-credential/check")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("appId", appId(), "appSecret", VALID_SECRET))))
                .andReturn();
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        String raw = ok.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(raw).doesNotContain(VALID_SECRET).doesNotContain("TEST_ACCESS_TOKEN_");
        JsonNode data = objectMapper.readTree(raw).path("data");
        assertThat(data.path("success").asBoolean()).isTrue();
        assertThat(data.path("expiresIn").asLong()).isEqualTo(7200);
        assertThat(data.path("apiMode").asText()).isEqualTo("STABLE_TOKEN");
        assertThat(data.path("tokenValidUntil").isNull()).isFalse();
        assertThat(data.path("checkedAt").isNull()).isFalse();
        assertThat(credentialRepository.count()).isEqualTo(credentialsBefore);

        List<JsonNode> sent = requests();
        assertThat(sent).hasSize(1);
        JsonNode request = sent.get(0);
        List<String> fields = new ArrayList<>();
        Iterator<String> names = request.fieldNames();
        names.forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("grant_type", "appid", "secret", "force_refresh");
        assertThat(request.path("grant_type").asText()).isEqualTo("client_credential");
        assertThat(request.path("secret").asText()).isEqualTo(VALID_SECRET);
        assertThat(request.path("force_refresh").asBoolean()).isFalse();

        assertThat(mockMvc.perform(post("/api/shops/wechat-credential/check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("appId", appId(), "appSecret", VALID_SECRET))))
                .andReturn().getResponse().getStatus()).isEqualTo(401);

        String memberToken = loginToken("member", DEMO_PASSWORD);
        assertThat(mockMvc.perform(post("/api/shops/wechat-credential/check")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("appId", appId(), "appSecret", VALID_SECRET))))
                .andReturn().getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void createWithValidCredentialStoresOnlyEncryptedValuesAndReturnsSafeMetadata() throws Exception {
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        String appId = appId();
        String platformShopId = "WX-QA-" + uniqueBase();
        long shopId = -1;
        try {
            MvcResult created = postJson("/api/shops", adminToken,
                    shopBody("微信凭据验收-" + uniqueBase(), "WECHAT", platformShopId,
                            credential(appId, VALID_SECRET, false)));
            assertThat(created.getResponse().getStatus()).isEqualTo(200);
            String raw = created.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(raw).doesNotContain(VALID_SECRET).doesNotContain("TEST_ACCESS_TOKEN_");
            JsonNode data = objectMapper.readTree(raw).path("data");
            shopId = data.path("id").asLong();
            JsonNode info = data.path("wechatCredential");
            assertThat(info.path("appId").asText()).isEqualTo(appId);
            assertThat(info.path("configured").asBoolean()).isTrue();
            assertThat(info.path("verified").asBoolean()).isTrue();
            assertThat(info.path("tokenValid").asBoolean()).isTrue();
            assertThat(info.path("apiMode").asText()).isEqualTo("STABLE_TOKEN");
            assertThat(info.path("tokenValidUntil").isNull()).isFalse();
            assertThat(info.has("accessToken")).isFalse();
            assertThat(info.has("appSecret")).isFalse();
            assertThat(info.has("appSecretCipher")).isFalse();

            ShopWeChatCredential stored = credentialRepository.findByShopId(shopId).orElseThrow();
            assertThat(stored.getAppId()).isEqualTo(appId);
            assertThat(stored.getAppSecretCipher()).startsWith("v1:").doesNotContain(VALID_SECRET);
            assertThat(stored.getAccessTokenCipher()).startsWith("v1:").doesNotContain("TEST_ACCESS_TOKEN_");
            assertThat(credentialCipher.decrypt(stored.getAppSecretCipher())).isEqualTo(VALID_SECRET);
            String decryptedToken = credentialCipher.decrypt(stored.getAccessTokenCipher());
            assertThat(decryptedToken).startsWith("TEST_ACCESS_TOKEN_");
            assertThat(stored.getTokenExpiresAt()).isAfter(stored.getVerifiedAt());
            assertThat(stored.getVerifiedAt()).isNotNull();

            MvcResult detail = mockMvc.perform(get("/api/shops/" + shopId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andReturn();
            assertThat(detail.getResponse().getStatus()).isEqualTo(200);
            String detailRaw = detail.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(detailRaw).doesNotContain(VALID_SECRET).doesNotContain(decryptedToken);
            assertThat(objectMapper.readTree(detailRaw).path("data").path("wechatCredential").path("appId").asText())
                    .isEqualTo(appId);
        } finally {
            if (shopId > 0) {
                deleteShop(adminToken, shopId);
            }
        }
    }

    @Test
    void failedDetectionIsRejectedBeforeAnyShopOrCredentialIsSaved() throws Exception {
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        long shopsBefore = shopRepository.count();
        long credentialsBefore = credentialRepository.count();
        String platformShopId = "WX-BAD-" + uniqueBase();

        MvcResult result = postJson("/api/shops", adminToken,
                shopBody("微信失败验收-" + uniqueBase(), "WECHAT", platformShopId,
                        credential(appId(), INVALID_SECRET, false)));

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(raw).doesNotContain(INVALID_SECRET);
        JsonNode parsed = objectMapper.readTree(raw);
        assertThat(parsed.path("message").asText())
                .contains("微信接口检测未通过").contains("40125").contains("AppSecret");
        assertThat(shopRepository.count()).isEqualTo(shopsBefore);
        assertThat(credentialRepository.count()).isEqualTo(credentialsBefore);
        assertThat(shopRepository.findByPlatformAndPlatformShopId(PlatformType.WECHAT, platformShopId)).isEmpty();
    }

    @Test
    void updateKeepsSavedSecretWhenBlank_refreshesWithIt_andDeletesItWhenPlatformChanges() throws Exception {
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        String appId1 = appId();
        String platformShopId = "WX-UPD-" + uniqueBase();
        long shopId = -1;
        try {
            MvcResult created = postJson("/api/shops", adminToken,
                    shopBody("微信更新验收-" + uniqueBase(), "WECHAT", platformShopId,
                            credential(appId1, VALID_SECRET, false)));
            assertThat(created.getResponse().getStatus()).isEqualTo(200);
            shopId = data(created).path("id").asLong();
            ShopWeChatCredential original = credentialRepository.findByShopId(shopId).orElseThrow();
            String originalSecretCipher = original.getAppSecretCipher();
            String originalToken = credentialCipher.decrypt(original.getAccessTokenCipher());
            int callsAfterCreate = requests().size();

            // Unrelated edits with a blank secret must not call WeChat or change stored ciphertext.
            MvcResult renamed = putJson("/api/shops/" + shopId, adminToken,
                    shopBody("微信更新验收-改名-" + uniqueBase(), "WECHAT", platformShopId,
                            credential(appId1, "", false)));
            assertThat(renamed.getResponse().getStatus()).isEqualTo(200);
            assertThat(requests()).hasSize(callsAfterCreate);
            ShopWeChatCredential afterRename = credentialRepository.findByShopId(shopId).orElseThrow();
            assertThat(afterRename.getAppSecretCipher()).isEqualTo(originalSecretCipher);
            assertThat(afterRename.getAccessTokenCipher()).isEqualTo(original.getAccessTokenCipher());
            assertThat(data(renamed).path("wechatCredential").path("configured").asBoolean()).isTrue();

            // Switching AppID requires a new secret.
            MvcResult missingNewSecret = putJson("/api/shops/" + shopId, adminToken,
                    shopBody("不应被保存", "WECHAT", platformShopId,
                            credential(appId(), "", false)));
            assertThat(missingNewSecret.getResponse().getStatus()).isEqualTo(400);
            assertThat(objectMapper.readTree(missingNewSecret.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("message").asText()).contains("更换 appid 时必须同时填写新的 secret");
            assertThat(data(mockMvc.perform(get("/api/shops/" + shopId)
                            .header("Authorization", "Bearer " + adminToken)).andReturn())
                    .path("name").asText()).doesNotStartWith("不应被保存");
            assertThat(credentialRepository.findByShopId(shopId).orElseThrow().getAppId()).isEqualTo(appId1);

            // Force refresh reuses the decrypted stored secret without ever returning it to the browser.
            MvcResult refreshed = putJson("/api/shops/" + shopId, adminToken,
                    shopBody("微信更新验收-强制刷新-" + uniqueBase(), "WECHAT", platformShopId,
                            credential(appId1, "", true)));
            assertThat(refreshed.getResponse().getStatus()).isEqualTo(200);
            assertThat(refreshed.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .doesNotContain(VALID_SECRET).doesNotContain("TEST_REFRESHED_TOKEN_");
            assertThat(requests()).hasSize(callsAfterCreate + 1);
            JsonNode refreshRequest = requests().get(requests().size() - 1);
            assertThat(refreshRequest.path("appid").asText()).isEqualTo(appId1);
            assertThat(refreshRequest.path("secret").asText()).isEqualTo(VALID_SECRET);
            assertThat(refreshRequest.path("force_refresh").asBoolean()).isTrue();
            ShopWeChatCredential afterRefresh = credentialRepository.findByShopId(shopId).orElseThrow();
            String refreshedToken = credentialCipher.decrypt(afterRefresh.getAccessTokenCipher());
            assertThat(refreshedToken).startsWith("TEST_REFRESHED_TOKEN_").isNotEqualTo(originalToken);
            assertThat(afterRefresh.getAppSecretCipher()).isNotEqualTo(originalSecretCipher);

            // Changing to a non-WeChat platform removes the credential row (DB cascade also covers delete).
            MvcResult changedPlatform = putJson("/api/shops/" + shopId, adminToken,
                    Map.of("name", "微信更新验收-转平台-" + uniqueBase(), "platform", "DOUYIN",
                            "platformShopId", platformShopId));
            assertThat(changedPlatform.getResponse().getStatus()).isEqualTo(200);
            assertThat(data(changedPlatform).path("wechatCredential").isNull()).isTrue();
            assertThat(credentialRepository.findByShopId(shopId)).isEmpty();
        } finally {
            if (shopId > 0) {
                deleteShop(adminToken, shopId);
            }
        }
    }

    @Test
    void distributedRecipientCannotSeeWechatCredentialMetadataOrCallCheck() throws Exception {
        String supervisorToken = loginToken("supervisor", DEMO_PASSWORD);
        String memberToken = loginToken("member", DEMO_PASSWORD);
        long memberId = me(memberToken).path("id").asLong();
        String platformShopId = "WX-DIST-" + uniqueBase();
        long shopId = -1;
        try {
            MvcResult created = postJson("/api/shops", supervisorToken,
                    shopBody("微信下发保密验收-" + uniqueBase(), "WECHAT", platformShopId,
                            credential(appId(), VALID_SECRET, false)));
            assertThat(created.getResponse().getStatus()).isEqualTo(200);
            shopId = data(created).path("id").asLong();
            assertThat(data(created).path("wechatCredential").path("configured").asBoolean()).isTrue();

            MvcResult distribution = postJson("/api/shop-distributions", supervisorToken,
                    Map.of("shopIds", List.of(shopId), "recipientIds", List.of(memberId), "note", "仅用于上架"));
            assertThat(distribution.getResponse().getStatus()).isEqualTo(200);
            assertThat(data(distribution).path("created").size()).isEqualTo(1);

            MvcResult detail = mockMvc.perform(get("/api/shops/" + shopId)
                    .header("Authorization", "Bearer " + memberToken)).andReturn();
            assertThat(detail.getResponse().getStatus()).isEqualTo(200);
            JsonNode memberView = data(detail);
            assertThat(memberView.path("manageable").asBoolean()).isFalse();
            assertThat(memberView.path("distributed").asBoolean()).isTrue();
            assertThat(memberView.path("wechatCredential").isNull()).isTrue();
            assertThat(detail.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .doesNotContain("appSecret").doesNotContain(VALID_SECRET);

            // Editing or checking credentials remains forbidden for the recipient.
            assertThat(mockMvc.perform(put("/api/shops/" + shopId)
                            .header("Authorization", "Bearer " + memberToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(shopBody("篡改", "WECHAT", platformShopId, null))))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
            assertThat(mockMvc.perform(post("/api/shops/wechat-credential/check")
                            .header("Authorization", "Bearer " + memberToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("appId", appId(), "appSecret", VALID_SECRET))))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        } finally {
            if (shopId > 0) {
                deleteShop(supervisorToken, shopId);
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private String appId() {
        return "wx" + String.format("%016d", Math.abs(System.nanoTime()) % 10_000_000_000_000_000L);
    }

    private String uniqueBase() {
        return Long.toString(System.currentTimeMillis(), 36) + COUNTER.incrementAndGet();
    }

    private Map<String, Object> credential(String appId, String appSecret, boolean forceRefresh) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("appId", appId);
        map.put("appSecret", appSecret);
        map.put("forceRefresh", forceRefresh);
        return map;
    }

    private Map<String, Object> shopBody(String name, String platform, String platformShopId,
                                         Map<String, Object> credential) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("platform", platform);
        map.put("platformShopId", platformShopId);
        map.put("remark", "wechat credential test");
        if (credential != null) {
            map.put("wechatCredential", credential);
        }
        return map;
    }

    private MvcResult postJson(String path, String token, Object body) throws Exception {
        return mockMvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andReturn();
    }

    private MvcResult putJson(String path, String token, Object body) throws Exception {
        return mockMvc.perform(put(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andReturn();
    }

    private void deleteShop(String token, long shopId) throws Exception {
        mockMvc.perform(delete("/api/shops/" + shopId).header("Authorization", "Bearer " + token)).andReturn();
    }

    private String loginToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200))
                .andReturn();
        return data(result).path("accessToken").asText();
    }

    private JsonNode me(String token) throws Exception {
        return data(mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andReturn());
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode data(MvcResult result) throws Exception {
        return body(result).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private List<JsonNode> requests() {
        synchronized (REQUESTS) {
            return new ArrayList<>(REQUESTS);
        }
    }
}
