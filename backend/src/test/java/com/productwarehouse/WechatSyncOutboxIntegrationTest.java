package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.platform.wechat.outbox.WechatSyncJob;
import com.productwarehouse.platform.wechat.outbox.WechatSyncJobProcessor;
import com.productwarehouse.platform.wechat.outbox.WechatSyncJobRepository;
import com.productwarehouse.platform.wechat.outbox.WechatSyncJobStatus;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Verifies the durable ASYNC save path against the published WeChat HTTP contract stub.
 * No real merchant app id, secret or access token is used by this test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WechatSyncOutboxIntegrationTest {

    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final String VALID_SECRET = "0123456789abcdef0123456789ABCDEF";
    private static final String APP_ID = "wx0123456789abcdef";
    private static final String TOKEN_PATH = "/cgi-bin/stable_token";
    private static final String ADD_PATH = "/channels/ec/product/add";
    private static final String GET_PATH = "/channels/ec/product/get";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final AtomicInteger ADDS = new AtomicInteger();
    private static final AtomicInteger FAIL_ADDS = new AtomicInteger();
    private static final AtomicInteger REMOTE_SEQ = new AtomicInteger();
    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static final HttpServer SERVER;
    private static final int PORT;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            SERVER.createContext("/", WechatSyncOutboxIntegrationTest::handle);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void asyncProperties(DynamicPropertyRegistry registry) {
        registry.add("app.wechat.api-base-url", () -> "http://127.0.0.1:" + PORT);
        registry.add("app.wechat.stable-token-url", () -> "http://127.0.0.1:" + PORT + TOKEN_PATH);
        registry.add("app.wechat.timeout-seconds", () -> "2");
        registry.add("app.wechat.credential-key", () -> "integration-test-product-sync-master-key-0123456789");
        registry.add("app.wechat.sync-mode", () -> "ASYNC");
        registry.add("app.wechat.sync-worker-enabled", () -> "false");
        registry.add("app.wechat.sync-max-attempts", () -> "2");
        registry.add("app.wechat.sync-retry-backoff-seconds", () -> "10");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private WechatSyncJobRepository jobRepository;
    @Autowired
    private WechatSyncJobProcessor processor;

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @BeforeEach
    void cleanBefore() {
        cleanup();
        ADDS.set(0);
        FAIL_ADDS.set(0);
    }

    @AfterEach
    void cleanAfter() {
        cleanup();
    }

    @Test
    void asyncSaveIsDurableRetriesAndExposesProgressWithoutUsingSecret() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredShop(token);
        try {
            // 1. Saving returns before the remote call; the pending job survives independently.
            long firstId = createProduct(token, "成功");
            assertThat(ADDS.get()).isZero();
            WechatSyncJob firstJob = latestJob(firstId);
            assertThat(firstJob.getStatus()).isEqualTo(WechatSyncJobStatus.PENDING);
            assertThat(firstJob.getAttempts()).isZero();
            assertThat(status(token, firstId).path("state").asText()).isEqualTo("PENDING");
            MvcResult retryWhilePending = mockMvc.perform(post("/api/products/" + firstId + "/wechat-sync/retry")
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(retryWhilePending.getResponse().getStatus()).isEqualTo(409);
            assertThat(message(retryWhilePending)).contains("正在排队或执行中");

            assertThat(processor.process(firstJob.getId())).isTrue();
            assertThat(ADDS.get()).isEqualTo(1);
            WechatSyncJob firstDone = jobRepository.findById(firstJob.getId()).orElseThrow();
            assertThat(firstDone.getStatus()).isEqualTo(WechatSyncJobStatus.SUCCEEDED);
            assertThat(firstDone.getAttempts()).isEqualTo(1);
            assertThat(firstDone.getFinishedAt()).isNotNull();
            JsonNode firstState = status(token, firstId);
            assertThat(firstState.path("state").asText()).isEqualTo("SYNCED");
            assertThat(firstState.path("latestJob").path("status").asText()).isEqualTo("SUCCEEDED");
            String progressText = firstState.toString();
            assertThat(progressText).doesNotContain(VALID_SECRET, "APP_WECHAT_ACCESS_TOKEN", "access_token");
            MvcResult retryAlreadySynced = mockMvc.perform(post("/api/products/" + firstId + "/wechat-sync/retry")
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(retryAlreadySynced.getResponse().getStatus()).isEqualTo(409);
            assertThat(message(retryAlreadySynced)).contains("仅失败");

            // 2. A transient WeChat failure keeps the warehouse product and retries later.
            long retryId = createProduct(token, "重试");
            WechatSyncJob retryJob = latestJob(retryId);
            FAIL_ADDS.set(1);
            assertThat(processor.process(retryJob.getId())).isTrue();
            assertThat(ADDS.get()).isEqualTo(2);
            WechatSyncJob failedOnce = jobRepository.findById(retryJob.getId()).orElseThrow();
            assertThat(failedOnce.getStatus()).isEqualTo(WechatSyncJobStatus.PENDING);
            assertThat(failedOnce.getAttempts()).isEqualTo(1);
            assertThat(failedOnce.getLastError()).contains("模拟微信暂时不可用");
            assertThat(mockMvc.perform(get("/api/products/" + retryId)
                            .header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus())
                    .isEqualTo(200);
            assertThat(status(token, retryId).path("state").asText()).isEqualTo("PENDING");
            makeDue(failedOnce.getId());
            assertThat(processor.process(retryJob.getId())).isTrue();
            assertThat(ADDS.get()).isEqualTo(3);
            WechatSyncJob retryDone = jobRepository.findById(retryJob.getId()).orElseThrow();
            assertThat(retryDone.getStatus()).isEqualTo(WechatSyncJobStatus.SUCCEEDED);
            assertThat(retryDone.getAttempts()).isEqualTo(2);
            assertThat(retryDone.getLastError()).isNull();

            // 3. After the configured maximum attempts the last safe error is visible.
            long exhaustedId = createProduct(token, "耗尽");
            WechatSyncJob exhaustedJob = latestJob(exhaustedId);
            FAIL_ADDS.set(10);
            assertThat(processor.process(exhaustedJob.getId())).isTrue();
            makeDue(exhaustedJob.getId());
            assertThat(processor.process(exhaustedJob.getId())).isTrue();
            assertThat(ADDS.get()).isEqualTo(5);
            WechatSyncJob exhausted = jobRepository.findById(exhaustedJob.getId()).orElseThrow();
            assertThat(exhausted.getStatus()).isEqualTo(WechatSyncJobStatus.FAILED);
            assertThat(exhausted.getAttempts()).isEqualTo(2);
            assertThat(exhausted.getFinishedAt()).isNotNull();
            assertThat(exhausted.getLastError()).contains("模拟微信暂时不可用");
            JsonNode failedState = status(token, exhaustedId);
            assertThat(failedState.path("state").asText()).isEqualTo("FAILED");
            assertThat(failedState.path("latestJob").path("lastError").asText()).contains("模拟微信暂时不可用");
            assertThat(mockMvc.perform(get("/api/products/" + exhaustedId + "/wechat-sync")).andReturn()
                    .getResponse().getStatus()).isEqualTo(401);
            FAIL_ADDS.set(0);

            // 3b. An explicit retry reopens the same durable job with a fresh attempt budget.
            assertThat(mockMvc.perform(post("/api/products/" + exhaustedId + "/wechat-sync/retry")).andReturn()
                    .getResponse().getStatus()).isEqualTo(401);
            MvcResult retried = mockMvc.perform(post("/api/products/" + exhaustedId + "/wechat-sync/retry")
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(retried.getResponse().getStatus()).isEqualTo(200);
            JsonNode retriedState = data(retried);
            assertThat(retriedState.path("state").asText()).isEqualTo("PENDING");
            assertThat(retriedState.path("latestJob").path("id").asLong()).isEqualTo(exhaustedJob.getId());
            assertThat(retriedState.path("latestJob").path("attempts").asInt()).isZero();
            assertThat(retriedState.path("latestJob").path("finishedAt").isNull()).isTrue();
            assertThat(retriedState.path("latestJob").path("lastError").isNull()).isTrue();
            assertThat(retriedState.toString()).doesNotContain(VALID_SECRET, "access_token");
            WechatSyncJob reopened = jobRepository.findById(exhaustedJob.getId()).orElseThrow();
            assertThat(reopened.getStatus()).isEqualTo(WechatSyncJobStatus.PENDING);
            assertThat(reopened.getAttempts()).isZero();
            assertThat(reopened.getLastError()).isNull();
            // DATETIME(6) rounds to microseconds, so allow for sub-millisecond clock skew.
            assertThat(reopened.getNextRunAt()).isBeforeOrEqualTo(Instant.now().plusMillis(1));
            MvcResult doubleRetry = mockMvc.perform(post("/api/products/" + exhaustedId + "/wechat-sync/retry")
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(doubleRetry.getResponse().getStatus()).isEqualTo(409);
            assertThat(message(doubleRetry)).contains("正在排队或执行中");
            assertThat(processor.process(reopened.getId())).isTrue();
            assertThat(ADDS.get()).isEqualTo(6);
            WechatSyncJob manualRetryDone = jobRepository.findById(exhaustedJob.getId()).orElseThrow();
            assertThat(manualRetryDone.getStatus()).isEqualTo(WechatSyncJobStatus.SUCCEEDED);
            assertThat(manualRetryDone.getAttempts()).isEqualTo(1);
            assertThat(status(token, exhaustedId).path("state").asText()).isEqualTo("SYNCED");

            // 4. Deleting an actively queued product is rejected until the worker settles it.
            long queuedId = createProduct(token, "删除保护");
            WechatSyncJob queuedJob = latestJob(queuedId);
            MvcResult blockedDelete = mockMvc.perform(delete("/api/products/" + queuedId)
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(blockedDelete.getResponse().getStatus()).isEqualTo(409);
            assertThat(message(blockedDelete)).contains("正在排队或同步");
            assertThat(mockMvc.perform(get("/api/products/" + queuedId)
                    .header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus()).isEqualTo(200);
            assertThat(processor.process(queuedJob.getId())).isTrue();
            assertThat(jobRepository.findById(queuedJob.getId()).orElseThrow().getStatus())
                    .isEqualTo(WechatSyncJobStatus.SUCCEEDED);

            // 5. A RUNNING lease left by a crashed process is requeued by recovery.
            long crashedId = createProduct(token, "租约恢复");
            WechatSyncJob crashedJob = latestJob(crashedId);
            crashedJob.setStatus(WechatSyncJobStatus.RUNNING);
            crashedJob.setAttempts(1);
            crashedJob.setLastAttemptAt(Instant.now());
            crashedJob.setLeaseUntil(Instant.now().minusSeconds(30));
            jobRepository.saveAndFlush(crashedJob);
            processor.recoverExpiredLeases();
            WechatSyncJob recovered = jobRepository.findById(crashedJob.getId()).orElseThrow();
            assertThat(recovered.getStatus()).isEqualTo(WechatSyncJobStatus.PENDING);
            assertThat(recovered.getNextRunAt()).isBeforeOrEqualTo(Instant.now().plusMillis(1));
            assertThat(recovered.getLastError()).contains("执行超时或进程中断");
            assertThat(processor.process(crashedJob.getId())).isTrue();
            assertThat(jobRepository.findById(crashedJob.getId()).orElseThrow().getStatus())
                    .isEqualTo(WechatSyncJobStatus.SUCCEEDED);
            assertThat(ADDS.get()).isEqualTo(8);
        } finally {
            cleanup();
            jdbcTemplate.update("delete from shop where id = ?", shopId);
        }
    }

    private String loginToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "admin", "password", DEMO_PASSWORD))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return data(result).path("accessToken").asText();
    }

    private long createConfiguredShop(String token) throws Exception {
        String unique = Long.toString(System.currentTimeMillis(), 36) + COUNTER.incrementAndGet();
        Map<String, Object> credential = new LinkedHashMap<>();
        credential.put("appId", APP_ID);
        credential.put("appSecret", VALID_SECRET);
        credential.put("forceRefresh", false);
        Map<String, Object> shop = new LinkedHashMap<>();
        shop.put("name", "异步同步验收-" + unique);
        shop.put("platform", "WECHAT");
        shop.put("platformShopId", "WX-ASYNC-" + unique);
        shop.put("wechatCredential", credential);
        MvcResult result = mockMvc.perform(post("/api/shops")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(shop))).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return data(result).path("id").asLong();
    }

    private long createProduct(String token, String label) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "异步同步验收-" + label);
        payload.put("listingTitle", "异步同步验收-" + label);
        payload.put("listingQuantity", 10);
        payload.put("status", "READY");
        payload.put("wechatInfo", fullWechatInfo());
        payload.put("skus", List.of(sku()));
        MvcResult result = mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(payload))).andReturn();
        assertThat(result.getResponse().getStatus())
                .as("create response: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(200);
        return data(result).path("id").asLong();
    }

    private Map<String, Object> fullWechatInfo() {
        String image1 = "https://mmecimage.cn/p/wx-async/real-shape-1.png";
        String image2 = "https://mmecimage.cn/p/wx-async/real-shape-2.png";
        String image3 = "https://mmecimage.cn/p/wx-async/real-shape-3.png";
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "异步同步验收卫衣");
        info.put("shortTitle", "异步验收");
        info.put("headImages", List.of(image1, image2, image3));
        info.put("descriptionImages", List.of(image1));
        info.put("categoryIds", List.of("10089", "10123", "101234"));
        info.put("attributes", Map.of("材质", "棉"));
        info.put("brandId", "2100000000");
        info.put("deliverMethod", 0);
        info.put("deliverAcctTypes", List.of(3));
        info.put("freightTemplateId", "123456");
        info.put("weightGrams", 500);
        info.put("sevenDayReturn", 1);
        info.put("freightInsurance", 1);
        info.put("afterSalesDesc", "支持七天无理由退换货");
        info.put("afterSaleAddressId", "98765");
        return info;
    }

    private Map<String, Object> sku() {
        Map<String, Object> sku = new LinkedHashMap<>();
        sku.put("skuCode", "WX-ASYNC-001");
        sku.put("name", "红色 M");
        sku.put("price", new BigDecimal("88.00"));
        sku.put("stock", 20);
        sku.put("attributes", Map.of("颜色", "红色", "尺码", "M"));
        return sku;
    }

    private WechatSyncJob latestJob(long productId) {
        List<WechatSyncJob> jobs = jobRepository.findByProductIdOrderByIdDesc(productId);
        assertThat(jobs).isNotEmpty();
        return jobs.get(0);
    }

    private void makeDue(long jobId) {
        // Move the durable row itself: a separate persistence context then claims the job,
        // avoiding test-local entity/version timing while retaining the real coordinator path.
        int updated = jdbcTemplate.update(
                "update wechat_sync_job set next_run_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 1 SECOND) where id = ?",
                jobId);
        assertThat(updated).isEqualTo(1);
    }

    private JsonNode status(String token, long productId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/products/" + productId + "/wechat-sync")
                .header("Authorization", "Bearer " + token)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return data(result);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String message(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("message").asText();
    }

    private void cleanup() {
        List<Long> products = jdbcTemplate.queryForList(
                "select id from product where title like '异步同步验收-%'",
                Long.class);
        for (Long id : products) {
            jdbcTemplate.update("delete from publish_task where product_id = ?", id);
            jdbcTemplate.update("delete from product_listing where product_id = ?", id);
            jdbcTemplate.update("delete from product where id = ?", id);
        }
        jdbcTemplate.update("delete from shop where name like '异步同步验收-%'");
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            byte[] raw = exchange.getRequestBody().readAllBytes();
            JsonNode body = raw.length == 0 ? null : MAPPER.readTree(raw);
            if (TOKEN_PATH.equals(path)) {
                respond(exchange, Map.of("access_token", "ASYNC_STUB_TOKEN", "expires_in", 7200));
                return;
            }
            if (ADD_PATH.equals(path)) {
                ADDS.incrementAndGet();
                if (FAIL_ADDS.getAndUpdate(value -> Math.max(0, value - 1)) > 0) {
                    respond(exchange, Map.of("errcode", 10020110, "errmsg", "模拟微信暂时不可用"));
                    return;
                }
                if (body == null || !body.path("skus").isArray() || body.path("skus").isEmpty()) {
                    respond(exchange, Map.of("errcode", 10020050, "errmsg", "invalid skus"));
                    return;
                }
                respond(exchange, Map.of("errcode", 0, "errmsg", "ok",
                        "data", Map.of("product_id", "WX-ASYNC-REMOTE-" + REMOTE_SEQ.incrementAndGet())));
                return;
            }
            if (GET_PATH.equals(path)) {
                String id = body == null ? "" : body.path("product_id").asText();
                respond(exchange, Map.of("errcode", 0, "errmsg", "ok", "product", Map.of(
                        "product_id", id, "title", "异步同步验收卫衣",
                        "skus", List.of(Map.of("sku_id", 700001, "out_sku_id", "WX-ASYNC-001")))));
                return;
            }
            respond(exchange, Map.of("errcode", 99998, "errmsg", "unexpected stub path " + path));
        } catch (Exception ex) {
            respond(exchange, Map.of("errcode", 99999, "errmsg", "stub error"));
        } finally {
            exchange.close();
        }
    }

    private static void respond(HttpExchange exchange, Object value) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
