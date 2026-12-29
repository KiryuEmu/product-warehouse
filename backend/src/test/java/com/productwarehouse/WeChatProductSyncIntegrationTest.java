package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.media.service.MediaStorageService;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.publish.entity.ListingStatus;
import com.productwarehouse.publish.entity.ProductListing;
import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.publish.service.PublishTaskProcessor;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
 * End-to-end verification of the real WeChat Shop product write path against a local
 * HTTP stub that follows the published WeChat contracts. It covers the HTTP/product
 * transaction boundary without using any real merchant appid or secret.
 *
 * <p>The stub enforces Content-Length (the real gateway rejects chunked bodies), returns
 * {@code data.product_id} on add/update and top-level {@code product.skus} on get, and
 * records every request so the official payload, image conversion, SKU id mapping,
 * token refresh, audit cancellation and compensation paths can be asserted.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeChatProductSyncIntegrationTest {

    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final String VALID_SECRET = "0123456789abcdef0123456789ABCDEF";
    private static final String APP_ID = "wx0123456789abcdef";
    private static final String TOKEN_PATH = "/cgi-bin/stable_token";
    private static final String ADD_PATH = "/channels/ec/product/add";
    private static final String UPDATE_PATH = "/channels/ec/product/update";
    private static final String GET_PATH = "/channels/ec/product/get";
    private static final String DELETE_PATH = "/channels/ec/product/delete";
    private static final String LISTING_PATH = "/channels/ec/product/listing";
    private static final String DELISTING_PATH = "/channels/ec/product/delisting";
    private static final String CANCEL_PATH = "/channels/ec/product/audit/cancel";
    private static final String IMAGE_PATH = "/shop/ec/basics/img/upload";
    private static final String VIDEO_INIT_PATH = "/shop/ec/basics/video/initupload";
    private static final String VIDEO_UPLOAD_PATH = "/shop/ec/basics/video/uploadpart";
    private static final String VIDEO_FINISH_PATH = "/shop/ec/basics/video/finishupload";
    private static final String VIDEO_PLAY_PATH = "/shop/ec/basics/video/getplayinfo";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Object LOCK = new Object();
    private static final List<Call> CALLS = Collections.synchronizedList(new ArrayList<>());
    private static final Map<String, Remote> REMOTES = new LinkedHashMap<>();
    private static final AtomicInteger TOKEN_SEQ = new AtomicInteger();
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private static int remoteSeq;
    private static int skuSeq = 700000;
    private static int imageSeq;
    private static String failNextPath;
    private static int failNextCode;
    private static String failNextMessage;
    private static boolean auditUpdateOnce;
    private static boolean auditDelistOnce;
    private static boolean auditDeleteOnce;
    private static boolean expireTokenOnce;
    private static final Map<Integer, byte[]> VIDEO_PARTS = new LinkedHashMap<>();
    private static String activeVideoKey;
    private static int videoKeySeq;
    private static int videoPlaySeq;
    private static boolean videoPlayPendingOnce;

    private static final HttpServer SERVER;
    private static final int PORT;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            SERVER.createContext("/", WeChatProductSyncIntegrationTest::handle);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void wechatProperties(DynamicPropertyRegistry registry) {
        registry.add("app.wechat.api-base-url", () -> "http://127.0.0.1:" + PORT);
        registry.add("app.wechat.stable-token-url", () -> "http://127.0.0.1:" + PORT + TOKEN_PATH);
        registry.add("app.wechat.timeout-seconds", () -> "2");
        registry.add("app.wechat.credential-key", () -> "integration-test-product-sync-master-key-0123456789");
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
    private MediaStorageService mediaStorageService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductListingRepository listingRepository;

    @Autowired
    private PublishTaskRepository taskRepository;

    @Autowired
    private PublishTaskProcessor taskProcessor;

    @Autowired
    private ShopWeChatCredentialRepository credentialRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void resetStub() {
        // A crashed previous run must not leave extra configured WeChat shops behind: every
        // save fans out to all configured shops, so leftovers would add unexpected HTTP calls.
        List<Long> staleProductIds = jdbcTemplate.queryForList(
                "select distinct l.product_id from product_listing l join shop s on s.id=l.shop_id "
                        + "where s.name like '微信商品同步验收-%'", Long.class);
        staleProductIds.forEach(this::cleanupProduct);
        jdbcTemplate.update("delete from shop where name like '微信商品同步验收-%'");
        synchronized (LOCK) {
            CALLS.clear();
            REMOTES.clear();
            failNextPath = null;
            failNextCode = 0;
            failNextMessage = null;
            auditUpdateOnce = false;
            auditDelistOnce = false;
            auditDeleteOnce = false;
            expireTokenOnce = false;
            remoteSeq = 0;
            skuSeq = 700000;
            imageSeq = 0;
            VIDEO_PARTS.clear();
            activeVideoKey = null;
            videoKeySeq = 0;
            videoPlaySeq = 0;
            videoPlayPendingOnce = false;
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Test
    void createEditSubmitResubmitDelistAndDeleteAllReachWeChat() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        Long productId = null;
        List<String> uploadUrls = new ArrayList<>();
        try {
            uploadUrls = createUploadedImages();
            String image1 = uploadUrls.get(0);
            String image2 = uploadUrls.get(1);
            String image3 = uploadUrls.get(2);
            String skuImage = uploadUrls.get(3);

            Map<String, Object> wx = fullWechatInfo(image1, image2, image3, skuImage);
            Map<String, Object> payload = productPayload(wx, new BigDecimal("99.50"), 12);

            MvcResult created = postJson("/api/products", token, payload);
            assertStatus(created, 200);
            String createdRaw = created.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(createdRaw).doesNotContain("_uploadedImages").doesNotContain("_uploadedImagesByShop");
            JsonNode detail = data(created);
            productId = detail.path("id").asLong();
            assertThat(productId).isPositive();
            assertThat(detail.path("wechatInfo").path("title").asText()).isEqualTo("微信同步验收卫衣");
            assertThat(detail.path("wechatInfo").has("_uploadedImagesByShop")).isFalse();

            // 3 head images + one SKU-only image; description images reuse the cached head images.
            assertThat(calls(IMAGE_PATH)).hasSize(4);
            assertThat(calls(ADD_PATH)).hasSize(1);
            assertThat(calls(GET_PATH)).hasSize(1);
            Call upload = calls(IMAGE_PATH).get(0);
            assertThat(upload.query()).contains("upload_type=0", "resp_type=1", "height=2", "width=2",
                    "access_token=");
            assertThat(upload.contentType()).startsWith("multipart/form-data; boundary=");
            assertThat(calls(TOKEN_PATH)).hasSize(1);

            JsonNode add = lastJson(ADD_PATH);
            assertThat(add.path("title").asText()).isEqualTo("微信同步验收卫衣");
            assertThat(add.path("short_title").asText()).isEqualTo("同步验收");
            assertThat(add.has("product_id")).isFalse();
            assertThat(officialImages(add.path("head_imgs"))).hasSize(3)
                    .allMatch(value -> value.startsWith("https://mmecimage.cn/p/wx-it/"));
            assertThat(officialImages(add.path("desc_info").path("imgs"))).hasSize(2);
            assertThat(add.path("desc_info").path("desc").asText()).isEqualTo("微信小店专用详情描述");
            assertNumericCategories(add);
            assertThat(add.path("attrs")).hasSize(1);
            assertThat(add.path("attrs").get(0).path("attr_key").asText()).isEqualTo("材质");
            assertThat(add.path("attrs").get(0).path("attr_value").asText()).isEqualTo("棉");
            assertThat(add.path("spu_code").asText()).isEqualTo("SPU-IT");
            assertThat(add.path("brand_id").asText()).isEqualTo("2100000000");
            assertThat(add.path("deliver_method").asInt()).isZero();
            assertThat(add.has("deliver_acct_type")).isFalse();
            assertThat(add.path("express_info").path("template_id").asLong()).isEqualTo(123456L);
            assertThat(add.path("express_info").path("weight").asInt()).isEqualTo(500);
            assertThat(add.path("extra_service").path("seven_day_return").asInt()).isEqualTo(1);
            assertThat(add.path("extra_service").path("freight_insurance").asInt()).isEqualTo(1);
            assertThat(add.path("extra_service").path("damage_guarantee").asInt()).isEqualTo(1);
            assertThat(add.path("extra_service").path("exchange_support").asInt()).isEqualTo(1);
            assertThat(add.path("extra_service").has("fake_one_pay_three")).isFalse();
            assertThat(add.path("after_sale_info").path("after_sale_address_id").asLong()).isEqualTo(98765L);
            assertThat(add.path("limited_info").path("period_type").asInt()).isEqualTo(2);
            assertThat(add.path("limited_info").path("limited_buy_num").asInt()).isEqualTo(3);
            assertThat(add.path("hide_in_window").asInt()).isEqualTo(1);
            assertThat(add.path("listing").asInt()).isZero();
            assertThat(add.path("skus")).hasSize(2);
            JsonNode firstSku = add.path("skus").get(0);
            assertThat(firstSku.has("sku_id")).isFalse();
            assertThat(firstSku.path("out_sku_id").asText()).isEqualTo("WX-IT-RED");
            assertThat(firstSku.path("sale_price").asInt()).isEqualTo(9950);
            assertThat(firstSku.path("stock_num").asInt()).isEqualTo(12);
            assertThat(firstSku.path("sku_code").asText()).isEqualTo("WX-IT-RED");
            assertThat(firstSku.path("bar_code").asText()).isEqualTo("6900000000001");
            assertThat(firstSku.path("thumb_img").asText()).startsWith("https://mmecimage.cn/p/wx-it/");
            assertThat(firstSku.path("sku_attrs")).hasSize(2);
            assertThat(add.path("skus").get(1).path("thumb_img").asText())
                    .isNotEqualTo(firstSku.path("thumb_img").asText());

            ProductListing listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            String remoteId = listing.getPlatformProductId();
            assertThat(remoteId).startsWith("WX-REMOTE-");
            assertThat(listing.getStatus().name()).isEqualTo("OFF_SALE");
            assertThat(listing.getLastSyncAction()).isEqualTo("ADD");
            assertThat(listing.getLastSyncedAt()).isNotNull();
            assertThat(listing.getLastSyncError()).isNull();
            assertThat(listing.getSkuMap()).containsOnlyKeys("WX-IT-RED", "WX-IT-BLUE");
            assertThat(listing.getSkuMap().values()).allMatch(value -> value.matches("\\d+"));
            assertThat(REMOTES.get(remoteId).title).isEqualTo("微信同步验收卫衣");

            // Editing: old token -> 40014 -> force refresh; next update -> 10020049 -> cancel
            // audit -> retry. Images must come from the persisted per-shop cache (no re-upload).
            auditUpdateOnce = true;
            expireTokenOnce = true;
            wx.put("title", "微信同步卫衣-改");
            wx.put("deliverMethod", 3);
            wx.put("deliverAcctTypes", List.of(1, 3));
            payload = productPayload(wx, new BigDecimal("89.90"), 20);
            payload.put("title", "仓库名称-改");
            payload.put("listingTitle", "通用上架名称-改");

            long tokenCallsBefore = calls(TOKEN_PATH).size();
            MvcResult updated = putJson("/api/products/" + productId, token, payload);
            assertStatus(updated, 200);
            assertThat(data(updated).path("wechatInfo").path("title").asText()).isEqualTo("微信同步卫衣-改");
            assertThat(data(updated).get("wechatInfo").has("_uploadedImagesByShop")).isFalse();
            assertThat(calls(IMAGE_PATH)).hasSize(4);
            assertThat(calls(UPDATE_PATH)).hasSize(3);
            assertThat(calls(CANCEL_PATH)).hasSize(1);
            assertThat(calls(TOKEN_PATH)).hasSize((int) tokenCallsBefore + 1);
            assertThat(lastJson(TOKEN_PATH).path("force_refresh").asBoolean()).isTrue();
            JsonNode update = lastJson(UPDATE_PATH);
            assertThat(update.path("product_id").asText()).isEqualTo(remoteId);
            assertThat(update.path("title").asText()).isEqualTo("微信同步卫衣-改");
            assertThat(update.path("deliver_method").asInt()).isEqualTo(3);
            assertThat(update.path("deliver_acct_type")).hasSize(2);
            assertThat(update.path("deliver_acct_type").get(0).asInt()).isEqualTo(1);
            assertThat(update.has("express_info")).isFalse();
            assertThat(update.path("listing").asInt()).isZero();
            assertThat(update.path("head_imgs")).hasSize(3);
            assertThat(update.path("skus")).hasSize(2);
            assertThat(update.path("skus").get(0).path("sku_id").asLong())
                    .isEqualTo(Long.parseLong(listing.getSkuMap().get("WX-IT-RED")));
            assertThat(update.path("skus").get(0).has("out_sku_id")).isFalse();
            assertThat(update.path("skus").get(0).path("sale_price").asInt()).isEqualTo(8990);
            assertThat(update.path("skus").get(0).path("stock_num").asInt()).isEqualTo(20);

            listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(listing.getLastSyncAction()).isEqualTo("UPDATE");
            assertThat(listing.getStatus().name()).isEqualTo("OFF_SALE");
            assertThat(listing.getSkuMap()).containsOnlyKeys("WX-IT-RED", "WX-IT-BLUE");
            assertThat(REMOTES.get(remoteId).title).isEqualTo("微信同步卫衣-改");

            // Creating a publish task is allowed; deleting while it is PENDING must be blocked.
            MvcResult createdTask = postJson("/api/tasks/publish", token,
                    Map.of("productId", productId, "shopIds", List.of(shopId)));
            assertStatus(createdTask, 200);
            assertThat(data(createdTask).path("created")).hasSize(1);
            long taskId = data(createdTask).path("created").get(0).path("id").asLong();
            MvcResult blockedDelete = deleteProduct(token, productId);
            assertThat(blockedDelete.getResponse().getStatus()).isEqualTo(409);
            assertThat(message(blockedDelete)).contains("进行中的发布/下架任务");
            assertThat(productRepository.existsById(productId)).isTrue();
            assertThat(calls(DELETE_PATH)).isEmpty();

            // Real publish: update the existing draft with listing=1, then mark task success.
            makeTaskDue(taskId);
            taskProcessor.process(taskId);
            var publishedTask = taskRepository.findById(taskId).orElseThrow();
            assertThat(publishedTask.getStatus().name()).isEqualTo("SUCCESS");
            assertThat(publishedTask.getPlatformProductId()).isEqualTo(remoteId);
            assertThat(publishedTask.getResultMessage()).contains("提交上架审核").contains("微信小店后台");
            JsonNode submit = lastJson(UPDATE_PATH);
            assertThat(submit.path("listing").asInt()).isEqualTo(1);
            assertThat(submit.path("product_id").asText()).isEqualTo(remoteId);
            assertThat(submit.path("skus").get(0).path("sku_id").asLong()).isPositive();
            listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(listing.getLastSyncAction()).isEqualTo("UPDATE_LISTING");
            assertThat(listing.getStatus().name()).isEqualTo("ON_SALE");
            assertThat(listing.getLastSyncError()).isNull();

            // Editing an already-submitted product resubmits automatically after updating the draft.
            wx.put("title", "微信同步卫衣-上架后修改");
            payload = productPayload(wx, new BigDecimal("79.00"), 30);
            payload.put("listingTitle", "通用上架名称-最终");
            MvcResult afterPublish = putJson("/api/products/" + productId, token, payload);
            assertStatus(afterPublish, 200);
            JsonNode resubmit = lastJson(UPDATE_PATH);
            assertThat(resubmit.path("listing").asInt()).isEqualTo(1);
            assertThat(resubmit.path("title").asText()).isEqualTo("微信同步卫衣-上架后修改");
            assertThat(resubmit.path("skus").get(0).path("sku_id").asLong()).isPositive();
            assertThat(resubmit.path("skus").get(0).path("sale_price").asInt()).isEqualTo(7900);
            listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(listing.getLastSyncAction()).isEqualTo("UPDATE_LISTING");
            assertThat(listing.getStatus().name()).isEqualTo("ON_SALE");
            assertThat(calls(IMAGE_PATH)).hasSize(4);
            assertThat(REMOTES.get(remoteId).title).isEqualTo("微信同步卫衣-上架后修改");
            MvcResult reread = mockMvc.perform(get("/api/products/" + productId)
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertStatus(reread, 200);
            String rereadRaw = reread.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(rereadRaw).doesNotContain("_uploadedImages").doesNotContain("WX-REMOTE-");
            assertThat(data(reread).path("wechatInfo").path("title").asText()).isEqualTo("微信同步卫衣-上架后修改");

            // Delist: first response is 10020049; the adapter must cancel the audit, retry, then succeed.
            auditDelistOnce = true;
            MvcResult delistTask = postJson("/api/tasks/delist", token,
                    Map.of("productId", productId, "shopIds", List.of(shopId)));
            assertStatus(delistTask, 200);
            long delistId = data(delistTask).path("created").get(0).path("id").asLong();
            long cancelsBeforeDelist = calls(CANCEL_PATH).size();
            makeTaskDue(delistId);
            taskProcessor.process(delistId);
            assertThat(calls(DELISTING_PATH)).hasSize(2);
            assertThat(calls(CANCEL_PATH)).hasSize((int) cancelsBeforeDelist + 1);
            var delistedTask = taskRepository.findById(delistId).orElseThrow();
            assertThat(delistedTask.getStatus().name()).isEqualTo("SUCCESS");
            assertThat(delistedTask.getResultMessage()).isEqualTo("已在微信小店下架商品");
            listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(listing.getLastSyncAction()).isEqualTo("DELISTING");
            assertThat(listing.getStatus().name()).isEqualTo("OFF_SALE");
            assertThat(listing.getLastSyncError()).isNull();

            // Delete: first delete hits a pending audit -> cancel -> retry. Local task, listing,
            // product and SKUs must all be gone only after the remote delete succeeds.
            auditDeleteOnce = true;
            long cancelsBeforeDelete = calls(CANCEL_PATH).size();
            MvcResult deleted = deleteProduct(token, productId);
            assertStatus(deleted, 200);
            productId = null;
            assertThat(calls(DELETE_PATH)).hasSize(2);
            assertThat(calls(CANCEL_PATH)).hasSize((int) cancelsBeforeDelete + 1);
            assertThat(REMOTES).doesNotContainKey(remoteId);
            assertThat(productRepository.existsById(detail.path("id").asLong())).isFalse();
            assertThat(listingRepository.findByShopIdAndProductId(shopId, detail.path("id").asLong())).isEmpty();
            assertThat(taskRepository.existsByProductId(detail.path("id").asLong())).isFalse();
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    // -------------------------------------------------------- failure / compensation

    @Test
    void rejectedEditAndRejectedDeleteRollBackLocalState() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        Long productId = null;
        List<String> uploadUrls = List.of();
        try {
            uploadUrls = createUploadedImages();
            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1), uploadUrls.get(2),
                    uploadUrls.get(3));
            Map<String, Object> payload = productPayload(wx, new BigDecimal("99.50"), 12);
            MvcResult created = postJson("/api/products", token, payload);
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();
            String originalProductNo = data(created).path("productNo").asText();

            // WeChat rejects the new draft (business errcode in an HTTP 200 body).
            failNextPath = UPDATE_PATH;
            failNextCode = 10020050;
            failNextMessage = "商品标题包含非法字符";
            wx.put("title", "不应被保存的标题");
            payload = productPayload(wx, new BigDecimal("1.00"), 1);
            payload.put("title", "不应写入仓库的名称");
            payload.put("listingTitle", "不应写入的上架标题");
            MvcResult rejected = putJson("/api/products/" + productId, token, payload);
            assertThat(rejected.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(rejected)).contains("微信小店同步失败", "errcode 10020050", "商品标题包含非法字符");
            assertThat(calls(UPDATE_PATH)).hasSize(1);

            MvcResult afterReject = mockMvc.perform(get("/api/products/" + productId)
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertStatus(afterReject, 200);
            JsonNode rolledBack = data(afterReject);
            assertThat(rolledBack.path("title").asText()).isEqualTo("同步验收通用名称");
            assertThat(rolledBack.path("listingTitle").asText()).isEqualTo("同步验收通用上架标题");
            assertThat(rolledBack.path("wechatInfo").path("title").asText()).isEqualTo("微信同步验收卫衣");
            assertThat(rolledBack.path("skus").get(0).path("price").decimalValue())
                    .isEqualByComparingTo("99.50");
            assertThat(rolledBack.path("skus").get(0).path("stock").asInt()).isEqualTo(12);
            assertThat(rolledBack.path("productNo").asText()).isEqualTo(originalProductNo);
            ProductListing listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(listing.getLastSyncAction()).isEqualTo("ADD");
            assertThat(listing.getStatus().name()).isEqualTo("OFF_SALE");
            String remoteId = listing.getPlatformProductId();
            assertThat(REMOTES.get(remoteId).title).isEqualTo("微信同步验收卫衣");

            // Remote delete failure must keep the product and its listing locally.
            failNextPath = DELETE_PATH;
            failNextCode = 10020050;
            failNextMessage = "商品暂时不可删除";
            MvcResult refusedDelete = deleteProduct(token, productId);
            assertThat(refusedDelete.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(refusedDelete)).contains("微信小店删除失败", "errcode 10020050", "商品暂时不可删除");
            assertThat(productRepository.existsById(productId)).isTrue();
            assertThat(listingRepository.findByShopIdAndProductId(shopId, productId)).isPresent();
            assertThat(REMOTES).containsKey(remoteId);

            // Retry without failure: remote delete succeeds and the local graph is cleaned.
            MvcResult deleted = deleteProduct(token, productId);
            assertStatus(deleted, 200);
            long deletedId = productId;
            productId = null;
            assertThat(productRepository.existsById(deletedId)).isFalse();
            assertThat(listingRepository.findByProductId(deletedId)).isEmpty();
            assertThat(taskRepository.existsByProductId(deletedId)).isFalse();
            assertThat(REMOTES).doesNotContainKey(remoteId);
            assertThat(calls(DELETE_PATH)).hasSize(2);
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void rejectedCreateRollsBackProductAndNeverStoresRemoteMapping() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        List<String> uploadUrls = List.of();
        long productsBefore = productRepository.count();
        long listingsBefore = listingRepository.count();
        long tasksBefore = taskRepository.count();
        try {
            uploadUrls = createUploadedImages();
            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1), uploadUrls.get(2),
                    uploadUrls.get(3));
            Map<String, Object> payload = productPayload(wx, new BigDecimal("99.50"), 12);
            failNextPath = ADD_PATH;
            failNextCode = 10020050;
            failNextMessage = "head_imgs 不合法";
            MvcResult rejected = postJson("/api/products", token, payload);
            assertThat(rejected.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(rejected)).contains("微信小店同步失败", "errcode 10020050", "head_imgs 不合法");
            assertThat(calls(ADD_PATH)).hasSize(1);
            assertThat(productRepository.count()).isEqualTo(productsBefore);
            assertThat(listingRepository.count()).isEqualTo(listingsBefore);
            assertThat(taskRepository.count()).isEqualTo(tasksBefore);
            assertThat(REMOTES).isEmpty();

            // Local validation failure is reported before any add request is made.
            Map<String, Object> invalidWx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1), uploadUrls.get(2),
                    uploadUrls.get(3));
            invalidWx.remove("headImages");
            payload = productPayload(invalidWx, new BigDecimal("99.50"), 12);
            MvcResult invalid = postJson("/api/products", token, payload);
            assertThat(invalid.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(invalid)).contains("主图至少需要 3 张不重复图片");
            assertThat(calls(ADD_PATH)).hasSize(1);
            assertThat(productRepository.count()).isEqualTo(productsBefore);
        } finally {
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void legacyMockOnSaleListingStaysOffSaleWhenFirstRealDraftIsCreated() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        Long productId = null;
        List<String> uploadUrls = List.of();
        try {
            uploadUrls = createUploadedImages();
            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1), uploadUrls.get(2),
                    uploadUrls.get(3));
            MvcResult created = postJson("/api/products", token,
                    productPayload(wx, new BigDecimal("19.90"), 5));
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();

            // Simulate a listing written by the old mock adapter before this shop had a
            // real credential. The next save must ADD a real remote draft rather than
            // PUT-ing the MOCK- id, and the local ON_SALE mirror must be reset.
            ProductListing listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            listing.setPlatformProductId("MOCK-WECHAT-" + shopId + "-" + productId);
            listing.setStatus(ListingStatus.ON_SALE);
            listing.setSkuMap(new LinkedHashMap<>());
            listing.setLastSyncAction(null);
            listingRepository.saveAndFlush(listing);
            synchronized (LOCK) {
                CALLS.clear();
                REMOTES.clear();
            }

            MvcResult updated = putJson("/api/products/" + productId, token,
                    productPayload(wx, new BigDecimal("19.90"), 7));
            assertStatus(updated, 200);
            assertThat(calls(ADD_PATH)).hasSize(1);
            assertThat(calls(UPDATE_PATH)).isEmpty();
            assertThat(lastJson(ADD_PATH).path("listing").asInt()).isZero();

            ProductListing after = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            assertThat(after.getPlatformProductId()).isNotBlank().doesNotStartWith("MOCK-");
            assertThat(REMOTES).containsKey(after.getPlatformProductId());
            assertThat(after.getStatus()).isEqualTo(ListingStatus.OFF_SALE);
            assertThat(after.getLastSyncAction()).isEqualTo("ADD");
            assertThat(after.getSkuMap()).containsKeys("WX-IT-RED", "WX-IT-BLUE");
            assertThat(lastJson(ADD_PATH).path("skus").get(1).path("stock_num").asInt()).isEqualTo(8);
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void missingCredentialBlocksRealDeleteAndKeepsLocalProduct() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        Long productId = null;
        List<String> uploadUrls = List.of();
        try {
            uploadUrls = createUploadedImages();
            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1), uploadUrls.get(2),
                    uploadUrls.get(3));
            MvcResult created = postJson("/api/products", token, productPayload(wx, new BigDecimal("9.90"), 2));
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();
            ProductListing listing = listingRepository.findByShopIdAndProductId(shopId, productId).orElseThrow();
            String remoteId = listing.getPlatformProductId();

            // Simulate a lost credential on this node after a real listing exists. Deleting
            // the local credential row is the only state change; the remote product remains.
            credentialRepository.delete(credentialRepository.findByShopId(shopId).orElseThrow());
            credentialRepository.flush();
            MvcResult deleteAttempt = deleteProduct(token, productId);
            assertThat(calls(DELETE_PATH)).isEmpty();
            assertThat(deleteAttempt.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(deleteAttempt)).contains("凭据不可用", "未删除本地商品");
            assertThat(productRepository.existsById(productId)).isTrue();
            assertThat(listingRepository.findByShopIdAndProductId(shopId, productId)).isPresent();
            assertThat(REMOTES).containsKey(remoteId);
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void headVideoIsChunkUploadedReusedAndClearedThroughOfficialWorkflow() throws Exception {
        String token = loginToken();
        long shopId = createConfiguredWeChatShop(token);
        Long productId = null;
        List<String> uploadUrls = List.of();
        Path videoFile = null;
        try {
            uploadUrls = createUploadedImages();
            // Two full 1 MiB request-safe parts plus a short tail.
            byte[] videoBytes = new byte[2 * 1024 * 1024 + 137];
            for (int i = 0; i < videoBytes.length; i++) {
                videoBytes[i] = (byte) (i * 31 + 7);
            }
            String videoName = "it-video-" + System.nanoTime() + ".mp4";
            videoFile = mediaStorageService.root().resolve(videoName);
            Files.createDirectories(videoFile.getParent());
            Files.write(videoFile, videoBytes);
            String localVideoUrl = mediaStorageService.urlOf(videoName);

            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1),
                    uploadUrls.get(2), uploadUrls.get(3));
            Map<String, Object> createPayload = productPayload(wx, new BigDecimal("19.90"), 5);
            createPayload.put("promoVideoUrl", localVideoUrl);
            MvcResult created = postJson("/api/products", token, createPayload);
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();

            // init -> three multipart parts -> finish -> one transcoding wait -> getplayinfo.
            assertThat(calls(VIDEO_INIT_PATH)).hasSize(1);
            assertThat(calls(VIDEO_UPLOAD_PATH)).hasSize(3);
            assertThat(calls(VIDEO_FINISH_PATH)).hasSize(1);
            assertThat(calls(VIDEO_PLAY_PATH)).hasSize(2);
            assertThat(VIDEO_PARTS).containsOnlyKeys(1, 2, 3);
            assertThat(VIDEO_PARTS.get(1)).isEqualTo(Arrays.copyOfRange(videoBytes, 0, 1024 * 1024));
            assertThat(VIDEO_PARTS.get(2)).isEqualTo(Arrays.copyOfRange(videoBytes, 1024 * 1024, 2 * 1024 * 1024));
            assertThat(VIDEO_PARTS.get(3)).isEqualTo(Arrays.copyOfRange(videoBytes, 2 * 1024 * 1024, videoBytes.length));
            JsonNode init = lastJson(VIDEO_INIT_PATH);
            assertThat(init.path("scene_type").asInt()).isEqualTo(162);
            assertThat(init.path("file_type").asText()).isEqualTo("mp4");
            assertThat(init.path("file_size").asLong()).isEqualTo(videoBytes.length);
            JsonNode addPayload = lastJson(ADD_PATH);
            assertThat(addPayload.path("head_videos")).hasSize(1);
            String firstTemporaryUrl = addPayload.path("head_videos").get(0).path("video_url").asText();
            assertThat(firstTemporaryUrl).isEqualTo("https://mmecimage.cn/p/wx-it/temporary-video-1.mp4");
            // Local source remains the uploaded MP4, and the stable upload key is internal only.
            Product saved = productRepository.findById(productId).orElseThrow();
            assertThat(saved.getPromoVideoUrl()).isEqualTo(localVideoUrl);
            assertThat(saved.getWechatInfo().toString()).contains("WX-VIDEO-KEY-1");
            assertThat(data(created).path("wechatInfo").has("_uploadedVideosByShop")).isFalse();
            assertThat(data(created).path("wechatInfo").has("_uploadedImagesByShop")).isFalse();

            // Editing anything else reuses the stable key: a fresh temporary URL is fetched,
            // but init/upload/finish must not run again.
            Map<String, Object> editPayload = productPayload(wx, new BigDecimal("18.80"), 7);
            editPayload.put("promoVideoUrl", localVideoUrl);
            MvcResult updated = putJson("/api/products/" + productId, token, editPayload);
            assertStatus(updated, 200);
            assertThat(calls(VIDEO_INIT_PATH)).hasSize(1);
            assertThat(calls(VIDEO_UPLOAD_PATH)).hasSize(3);
            assertThat(calls(VIDEO_FINISH_PATH)).hasSize(1);
            assertThat(calls(VIDEO_PLAY_PATH)).hasSize(3);
            JsonNode updatePayload = lastJson(UPDATE_PATH);
            assertThat(updatePayload.path("head_videos").get(0).path("video_url").asText())
                    .isEqualTo("https://mmecimage.cn/p/wx-it/temporary-video-2.mp4");
            Product afterEdit = productRepository.findById(productId).orElseThrow();
            assertThat(afterEdit.getPromoVideoUrl()).isEqualTo(localVideoUrl);
            assertThat(afterEdit.getWechatInfo().toString())
                    .contains("WX-VIDEO-KEY-1").doesNotContain("temporary-video-2");

            // Removing the generic promo video explicitly clears the remote head video.
            Map<String, Object> clearPayload = productPayload(wx, new BigDecimal("18.80"), 7);
            clearPayload.put("promoVideoUrl", "");
            MvcResult cleared = putJson("/api/products/" + productId, token, clearPayload);
            assertStatus(cleared, 200);
            assertThat(calls(VIDEO_INIT_PATH)).hasSize(1);
            assertThat(calls(VIDEO_UPLOAD_PATH)).hasSize(3);
            JsonNode clearUpdate = lastJson(UPDATE_PATH);
            assertThat(clearUpdate.path("head_videos")).hasSize(1);
            assertThat(clearUpdate.path("head_videos").get(0).path("video_url").asText()).isEmpty();

            MvcResult deleted = deleteProduct(token, productId);
            assertStatus(deleted, 200);
            productId = null;
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            if (videoFile != null) {
                Files.deleteIfExists(videoFile);
            }
            deleteShop(token, shopId);
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void realRemoteListingBlocksRebindingTheProductToAnotherWeChatAccount() throws Exception {
        String token = loginToken();
        Long shopA = null;
        Long shopB = null;
        Long productId = null;
        List<String> uploadUrls = List.of();
        try {
            shopA = createConfiguredWeChatShop(token);
            shopB = createConfiguredWeChatShop(token);
            uploadUrls = createUploadedImages();
            Map<String, Object> wx = fullWechatInfo(uploadUrls.get(0), uploadUrls.get(1),
                    uploadUrls.get(2), uploadUrls.get(3));
            wx.put("sourceShopId", String.valueOf(shopA));
            MvcResult created = postJson("/api/products", token,
                    productPayload(wx, new BigDecimal("39.90"), 8));
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();
            // The explicitly selected source account is the only recipient.
            assertThat(calls(ADD_PATH)).hasSize(1);
            assertThat(listingRepository.findByProductId(productId))
                    .extracting(ProductListing::getShopId).containsExactly(shopA);

            int callsBefore = CALLS.size();
            wx.put("sourceShopId", String.valueOf(shopB));
            wx.put("title", "不应被保存的换绑标题");
            Map<String, Object> rebind = productPayload(wx, new BigDecimal("1.00"), 1);
            rebind.put("title", "不应写入仓库的换绑名称");
            rebind.put("stockCode", "SPU-REBIND");
            MvcResult rejected = putJson("/api/products/" + productId, token, rebind);
            assertThat(rejected.getResponse().getStatus()).isEqualTo(502);
            assertThat(message(rejected)).contains("不能直接更换应用账号", "本次修改已取消");
            // The guard runs before any WeChat call or remote change.
            assertThat(CALLS).hasSize(callsBefore);
            assertThat(REMOTES).hasSize(1);
            assertThat(REMOTES.values().iterator().next().title).isEqualTo("微信同步验收卫衣");

            Product unchanged = productRepository.findById(productId).orElseThrow();
            assertThat(unchanged.getTitle()).isEqualTo("同步验收通用名称");
            assertThat(unchanged.getWechatInfo().get("sourceShopId")).hasToString(String.valueOf(shopA));
            assertThat(listingRepository.findByProductId(productId))
                    .extracting(ProductListing::getShopId).containsExactly(shopA);

            MvcResult reread = mockMvc.perform(get("/api/products/" + productId)
                    .header("Authorization", "Bearer " + token)).andReturn();
            assertStatus(reread, 200);
            assertThat(data(reread).path("title").asText()).isEqualTo("同步验收通用名称");
            assertThat(data(reread).path("wechatInfo").path("sourceShopId").asText())
                    .isEqualTo(String.valueOf(shopA));
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            if (shopB != null) {
                deleteShop(token, shopB);
            }
            if (shopA != null) {
                deleteShop(token, shopA);
            }
            deleteUploads(uploadUrls);
        }
    }

    @Test
    void gifMaterialIsConvertedToARealPngBeforeWeChatUpload() throws Exception {
        String token = loginToken();
        Long shopId = null;
        Long productId = null;
        List<String> uploadUrls = new ArrayList<>();
        try {
            shopId = createConfiguredWeChatShop(token);
            uploadUrls.addAll(createUploadedImages());
            BufferedImage frame = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            frame.setRGB(0, 0, 0xCC6600);
            frame.setRGB(1, 1, 0xFFFFFF);
            ByteArrayOutputStream gifBytes = new ByteArrayOutputStream();
            assertThat(ImageIO.write(frame, "gif", gifBytes)).isTrue();
            // Goods/remote pages can carry GIFs while WeChat only accepts PNG/JPEG/BMP/WEBP.
            String gifName = mediaStorageService.storeGenerated("image.gif", gifBytes.toByteArray());
            String gifUrl = mediaStorageService.urlOf(gifName);
            assertThat(gifUrl).endsWith(".gif");
            uploadUrls.add(gifUrl);

            Map<String, Object> wx = fullWechatInfo(gifUrl, uploadUrls.get(1),
                    uploadUrls.get(2), uploadUrls.get(3));
            MvcResult created = postJson("/api/products", token,
                    productPayload(wx, new BigDecimal("25.00"), 4));
            assertStatus(created, 200);
            productId = data(created).path("id").asLong();

            // The stub only accepts a PNG signature and 2x2 dimensions; the source was a GIF.
            assertThat(calls(IMAGE_PATH)).hasSize(4);
            JsonNode addPayload = lastJson(ADD_PATH);
            assertThat(addPayload.path("head_imgs")).hasSize(3);
            for (JsonNode image : addPayload.path("head_imgs")) {
                assertThat(image.asText()).startsWith("https://mmecimage.cn/p/wx-it/image-");
            }
            assertThat(addPayload.path("skus").get(0).path("thumb_img").asText())
                    .startsWith("https://mmecimage.cn/p/wx-it/image-");
            // Conversion is in-memory for upload only; the editable local source stays a GIF.
            Product saved = productRepository.findById(productId).orElseThrow();
            assertThat(saved.getWechatInfo().get("headImages").toString()).contains(gifUrl);
            assertThat(data(created).path("wechatInfo").has("_uploadedImagesByShop")).isFalse();

            MvcResult deleted = deleteProduct(token, productId);
            assertStatus(deleted, 200);
            productId = null;
        } finally {
            if (productId != null) {
                cleanupProduct(productId);
            }
            if (shopId != null) {
                deleteShop(token, shopId);
            }
            deleteUploads(uploadUrls);
        }
    }

    // ------------------------------------------------------------------ helpers

    private String loginToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "admin", "password", DEMO_PASSWORD))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return data(result).path("accessToken").asText();
    }

    private long createConfiguredWeChatShop(String token) throws Exception {
        String unique = Long.toString(System.currentTimeMillis(), 36) + COUNTER.incrementAndGet();
        Map<String, Object> credential = new LinkedHashMap<>();
        credential.put("appId", APP_ID);
        credential.put("appSecret", VALID_SECRET);
        credential.put("forceRefresh", false);
        Map<String, Object> shop = new LinkedHashMap<>();
        shop.put("name", "微信商品同步验收-" + unique);
        shop.put("platform", "WECHAT");
        shop.put("platformShopId", "WX-IT-" + unique);
        shop.put("remark", "wechat product sync integration test");
        shop.put("wechatCredential", credential);
        MvcResult result = postJson("/api/shops", token, shop);
        assertStatus(result, 200);
        long id = data(result).path("id").asLong();
        assertThat(data(result).path("wechatCredential").path("configured").asBoolean()).isTrue();
        return id;
    }

    private void deleteShop(String token, long shopId) throws Exception {
        mockMvc.perform(delete("/api/shops/" + shopId).header("Authorization", "Bearer " + token)).andReturn();
    }

    private List<String> createUploadedImages() throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x336699);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        List<String> urls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String name = mediaStorageService.storeGenerated("png", out.toByteArray());
            urls.add(mediaStorageService.urlOf(name));
        }
        return urls;
    }

    private void deleteUploads(List<String> urls) {
        for (String url : urls) {
            try {
                Files.deleteIfExists(mediaStorageService.root().resolve(url.substring("/api/media/files/".length())));
            } catch (IOException ignored) {
                // Temp test media; best-effort cleanup only.
            }
        }
    }

    private Map<String, Object> fullWechatInfo(String image1, String image2, String image3, String skuImage) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "微信同步验收卫衣");
        info.put("shortTitle", "同步验收");
        info.put("headImages", List.of(image1, image2, image3));
        info.put("descriptionImages", List.of(image1, image2));
        info.put("desc", "微信小店专用详情描述");
        info.put("categoryIds", List.of("10089", "10123", "101234"));
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("材质", "棉");
        info.put("attributes", attrs);
        info.put("brandId", "2100000000");
        info.put("deliverMethod", 0);
        info.put("deliverAcctTypes", List.of(3));
        info.put("freightTemplateId", "123456");
        info.put("weightGrams", 500);
        info.put("sevenDayReturn", 1);
        info.put("freightInsurance", 1);
        info.put("damageGuarantee", true);
        info.put("fakeOnePayThree", false);
        info.put("exchangeSupport", true);
        info.put("onsiteInstallation", false);
        info.put("afterSalesDesc", "支持七天无理由退换货");
        info.put("limitedPeriodType", 2);
        info.put("limitedBuyNum", 3);
        info.put("afterSaleAddressId", "98765");
        info.put("hideInWindow", 1);
        Map<String, Object> barcodes = new LinkedHashMap<>();
        barcodes.put("WX-IT-RED", "6900000000001");
        barcodes.put("WX-IT-BLUE", "6900000000002");
        info.put("skuBarcodes", barcodes);
        Map<String, Object> images = new LinkedHashMap<>();
        images.put("WX-IT-RED", image1);
        images.put("WX-IT-BLUE", skuImage);
        info.put("skuImages", images);
        return info;
    }

    private Map<String, Object> productPayload(Map<String, Object> wechatInfo,
                                               BigDecimal price, int stock) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "同步验收通用名称");
        payload.put("listingTitle", "同步验收通用上架标题");
        payload.put("listingQuantity", 100);
        payload.put("stockCode", "SPU-IT");
        payload.put("description", "通用仓库描述");
        payload.put("status", "READY");
        payload.put("listingPlatform", "WECHAT");
        payload.put("wechatInfo", wechatInfo);
        payload.put("skus", new ArrayList<>(List.of(
                sku("WX-IT-RED", "红色 M", price, stock, "红色", "M"),
                sku("WX-IT-BLUE", "蓝色 L", price.add(BigDecimal.ONE), stock + 1, "蓝色", "L")
        )));
        return payload;
    }

    private Map<String, Object> sku(String code, String name, BigDecimal price, int stock,
                                    String color, String size) {
        Map<String, Object> sku = new LinkedHashMap<>();
        sku.put("skuCode", code);
        sku.put("name", name);
        sku.put("price", price);
        sku.put("stock", stock);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("颜色", color);
        attributes.put("尺码", size);
        sku.put("attributes", attributes);
        return sku;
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

    private MvcResult deleteProduct(String token, long productId) throws Exception {
        return mockMvc.perform(delete("/api/products/" + productId)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
    }

    private void makeTaskDue(long taskId) {
        // The worker refuses tasks whose nextRunAt is still in the future. Tasks are created
        // with "now"; move them a moment back so an immediate manual process call is not racy.
        PublishTask task = taskRepository.findById(taskId).orElseThrow();
        task.setNextRunAt(Instant.now().minusSeconds(1));
        taskRepository.saveAndFlush(task);
    }

    private void cleanupProduct(long productId) {
        // JdbcTemplate runs each statement in its own transaction. Spring Data derived
        // deleteBy... methods need an explicit transaction and silently failed in finally.
        jdbcTemplate.update("delete from publish_task where product_id = ?", productId);
        jdbcTemplate.update("delete from product_listing where product_id = ?", productId);
        jdbcTemplate.update("delete from product where id = ?", productId);
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String message(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("message").asText();
    }

    private void assertStatus(MvcResult result, int status) throws Exception {
        assertThat(result.getResponse().getStatus())
                .as("HTTP response: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(status);
    }

    private List<String> officialImages(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(item -> values.add(item.asText()));
        return values;
    }

    private void assertNumericCategories(JsonNode payload) {
        // Official docs: cats_v2 takes precedence; legacy cats is ignored when it is set.
        assertThat(payload.has("cats")).isFalse();
        assertThat(payload.path("cats_v2")).hasSize(3);
        JsonNode categories = payload.path("cats_v2");
        assertThat(categories.get(0).path("cat_id").isIntegralNumber()).isTrue();
        assertThat(categories.get(0).path("cat_id").asLong()).isEqualTo(10089L);
        assertThat(categories.get(1).path("cat_id").asLong()).isEqualTo(10123L);
        assertThat(categories.get(2).path("cat_id").asLong()).isEqualTo(101234L);
    }

    private List<Call> calls(String path) {
        synchronized (LOCK) {
            return CALLS.stream().filter(call -> call.path().equals(path)).toList();
        }
    }

    private JsonNode lastJson(String path) {
        List<Call> matching = calls(path);
        assertThat(matching).as("calls to %s", path).isNotEmpty();
        JsonNode body = matching.get(matching.size() - 1).body();
        assertThat(body).as("JSON body of %s", path).isNotNull();
        return body;
    }

    // ------------------------------------------------------------------ local WeChat stub

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            synchronized (LOCK) {
                handleLocked(exchange);
            }
        } catch (Exception ex) {
            respondJson(exchange, 500, Map.of("errcode", 99999, "errmsg", "stub error: " + ex));
        } finally {
            exchange.close();
        }
    }

    private static void handleLocked(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        if ("GET".equals(exchange.getRequestMethod())) {
            // Only video_getplayinfo is a GET endpoint in the media upload workflow.
            if (!VIDEO_PLAY_PATH.equals(path)) {
                respondJson(exchange, 405, error(43002, "require POST method"));
                return;
            }
            CALLS.add(new Call(path, query, "", null));
            String tokenParam = queryParam(query, "access_token");
            if (tokenParam == null || tokenParam.isBlank()) {
                respondJson(exchange, 200, error(41001, "access_token missing"));
                return;
            }
            String key = queryParam(query, "video_upload_key");
            if (key == null || !key.equals(activeVideoKey)) {
                respondJson(exchange, 200, error(10020347, "video is still transcoding"));
                return;
            }
            if (videoPlayPendingOnce) {
                videoPlayPendingOnce = false;
                respondJson(exchange, 200, error(10020347, "video is still transcoding"));
                return;
            }
            // A new temporary URL on every call: callers may pass it to add/update only and
            // must never persist it as the local video source.
            respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                    "data", Map.of("url", "https://mmecimage.cn/p/wx-it/temporary-video-"
                            + (++videoPlaySeq) + ".mp4")));
            return;
        }
        if (!"POST".equals(exchange.getRequestMethod())) {
            respondJson(exchange, 405, error(43002, "require POST method"));
            return;
        }
        String length = exchange.getRequestHeaders().getFirst("Content-Length");
        String transferEncoding = exchange.getRequestHeaders().getFirst("Transfer-Encoding");
        if (length == null || length.isBlank() || length.trim().startsWith("-")
                || (transferEncoding != null && transferEncoding.toLowerCase().contains("chunked"))) {
            // The real WeChat gateway rejects chunked/unframed bodies with HTTP 412.
            exchange.sendResponseHeaders(412, -1);
            return;
        }
        byte[] raw = exchange.getRequestBody().readAllBytes();
        if (raw.length != Integer.parseInt(length.trim())) {
            respondJson(exchange, 400, error(40000, "Content-Length does not match body"));
            return;
        }
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null) {
            contentType = "";
        }
        JsonNode body = null;
        if (contentType.toLowerCase().contains("application/json")) {
            body = MAPPER.readTree(raw);
        }
        CALLS.add(new Call(path, query, contentType, body));

        if (TOKEN_PATH.equals(path)) {
            handleToken(exchange, body);
            return;
        }
        String tokenParam = queryParam(query, "access_token");
        if (tokenParam == null || tokenParam.isBlank()) {
            respondJson(exchange, 200, error(41001, "access_token missing"));
            return;
        }
        if (expireTokenOnce) {
            expireTokenOnce = false;
            respondJson(exchange, 200, error(40014, "invalid access_token"));
            return;
        }
        if (path.equals(failNextPath)) {
            failNextPath = null;
            int code = failNextCode;
            String message = failNextMessage;
            respondJson(exchange, 200, error(code, message));
            return;
        }

        if (IMAGE_PATH.equals(path)) {
            handleImage(exchange, raw, contentType, query);
            return;
        }
        if (VIDEO_UPLOAD_PATH.equals(path)) {
            handleVideoPart(exchange, raw, contentType, query);
            return;
        }
        if (body == null) {
            respondJson(exchange, 400, error(47001, "content type invalid"));
            return;
        }
        switch (path) {
            case ADD_PATH -> handleAdd(exchange, body);
            case UPDATE_PATH -> handleUpdate(exchange, body);
            case GET_PATH -> handleGet(exchange, body);
            case DELETE_PATH -> handleDelete(exchange, body);
            case DELISTING_PATH -> handleDelist(exchange, body);
            case CANCEL_PATH -> respondJson(exchange, 200, ok());
            case LISTING_PATH -> respondJson(exchange, 200, ok());
            case VIDEO_INIT_PATH -> handleVideoInit(exchange, body);
            case VIDEO_FINISH_PATH -> handleVideoFinish(exchange, body);
            default -> respondJson(exchange, 404, error(99998, "unexpected path " + path));
        }
    }

    private static void handleVideoInit(HttpExchange exchange, JsonNode body) throws IOException {
        if (body.path("scene_type").asInt() != 162 || !"mp4".equals(body.path("file_type").asText())
                || body.path("file_size").asLong() <= 0 || !body.has("file_size")) {
            respondJson(exchange, 200, error(10020324, "invalid product video"));
            return;
        }
        activeVideoKey = "WX-VIDEO-KEY-" + (++videoKeySeq);
        VIDEO_PARTS.clear();
        respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                "data", Map.of("video_upload_key", activeVideoKey)));
    }

    private static void handleVideoFinish(HttpExchange exchange, JsonNode body) throws IOException {
        String key = body.path("video_upload_key").asText();
        JsonNode parts = body.path("finish_parts");
        if (!key.equals(activeVideoKey) || !parts.isArray() || parts.isEmpty()) {
            respondJson(exchange, 200, error(10020324, "invalid video upload"));
            return;
        }
        for (int i = 0; i < parts.size(); i++) {
            JsonNode part = parts.get(i);
            if (part.path("partnum").asInt() != i + 1 || part.path("part_sha").asText().isBlank()) {
                respondJson(exchange, 200, error(10020324, "finish parts must be ordered"));
                return;
            }
        }
        videoPlayPendingOnce = true;
        respondJson(exchange, 200, ok());
    }

    private static void handleVideoPart(HttpExchange exchange, byte[] raw, String contentType, String query)
            throws IOException {
        // Like the real endpoint, the limit includes multipart headers and boundaries.
        if (raw.length > 2 * 1024 * 1024) {
            respondJson(exchange, 200, error(45002, "content size out of limit"));
            return;
        }
        String boundary = null;
        if (contentType.startsWith("multipart/form-data; boundary=")) {
            boundary = contentType.substring("multipart/form-data; boundary=".length());
        }
        String key = queryParam(query, "video_upload_key");
        String number = queryParam(query, "partnum");
        int partNum;
        try {
            partNum = Integer.parseInt(number);
        } catch (Exception ex) {
            partNum = -1;
        }
        String text = new String(raw, StandardCharsets.ISO_8859_1);
        boolean headers = text.contains("name=\"media\"") && text.contains("filename=\"part-")
                && text.contains("\r\n\r\n");
        int start = text.indexOf("\r\n\r\n");
        int end = boundary == null ? -1 : text.indexOf("\r\n--" + boundary, Math.max(0, start));
        if (boundary == null || key == null || !key.equals(activeVideoKey)
                || partNum < 1 || partNum > 10000 || !headers || start < 0 || end <= start + 4) {
            respondJson(exchange, 200, error(10020324, "invalid video part"));
            return;
        }
        byte[] chunk = java.util.Arrays.copyOfRange(raw, start + 4, end);
        byte[] previous = VIDEO_PARTS.put(partNum, chunk);
        if (previous != null) {
            respondJson(exchange, 200, error(10020324, "duplicate video part " + partNum));
            return;
        }
        respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                "data", Map.of("part_sha", "sha256-part-" + partNum)));
    }

    private static void handleToken(HttpExchange exchange, JsonNode body) throws IOException {
        if (body == null || !body.path("grant_type").asText().equals("client_credential")) {
            respondJson(exchange, 200, error(40002, "invalid grant_type"));
            return;
        }
        String token = (body.path("force_refresh").asBoolean(false) ? "IT_REFRESHED_TOKEN_" : "IT_TOKEN_")
                + TOKEN_SEQ.incrementAndGet();
        respondJson(exchange, 200, Map.of("access_token", token, "expires_in", 7200));
    }

    private static void handleImage(HttpExchange exchange, byte[] raw, String contentType, String query)
            throws IOException {
        String text = new String(raw, StandardCharsets.ISO_8859_1);
        boolean multipart = contentType.startsWith("multipart/form-data; boundary=");
        boolean hasMedia = text.contains("name=\"media\"") && text.contains("filename=\"image.");
        boolean isPng = false;
        for (int i = 1; i + 3 < raw.length; i++) {
            if ((raw[i] & 0xFF) == 0x50 && (raw[i + 1] & 0xFF) == 0x4E
                    && (raw[i + 2] & 0xFF) == 0x47 && raw[i + 3] == 0x0D) {
                isPng = true;
                break;
            }
        }
        if (!multipart || !hasMedia || !isPng) {
            respondJson(exchange, 200, error(40009, "invalid media"));
            return;
        }
        String expectedQuery = "upload_type=0&resp_type=1&height=2&width=2&access_token=";
        if (query == null || !query.startsWith(expectedQuery)) {
            respondJson(exchange, 200, error(40009, "invalid image upload query"));
            return;
        }
        // JSON-RPC style output uses a tool result wrapper only in the harness; the API
        // contract check is intentionally not required here.
        String url = "https://mmecimage.cn/p/wx-it/image-" + (++imageSeq) + ".png";
        respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                "pic_file", Map.of("img_url", url)));
    }

    private static void handleAdd(HttpExchange exchange, JsonNode body) throws IOException {
        String id = "WX-REMOTE-" + (++remoteSeq);
        Remote remote = new Remote();
        remote.id = id;
        remote.title = body.path("title").asText();
        if (!assignSkuIds(remote, body.path("skus"), false)) {
            respondJson(exchange, 200, error(10020050, "invalid skus"));
            return;
        }
        REMOTES.put(id, remote);
        respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                "data", Map.of("product_id", id)));
    }

    private static void handleUpdate(HttpExchange exchange, JsonNode body) throws IOException {
        String id = body.path("product_id").asText();
        Remote remote = REMOTES.get(id);
        if (remote == null) {
            respondJson(exchange, 200, error(10020052, "product not found"));
            return;
        }
        if (auditUpdateOnce) {
            auditUpdateOnce = false;
            respondJson(exchange, 200, error(10020049, "product is under audit"));
            return;
        }
        if (!assignSkuIds(remote, body.path("skus"), true)) {
            respondJson(exchange, 200, error(10020050, "invalid skus update"));
            return;
        }
        remote.title = body.path("title").asText();
        respondJson(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                "data", Map.of("product_id", id)));
    }

    private static boolean assignSkuIds(Remote remote, JsonNode skus, boolean updating) {
        if (!skus.isArray() || skus.isEmpty()) {
            return false;
        }
        Map<Long, String> next = new LinkedHashMap<>();
        for (JsonNode sku : skus) {
            if (sku.hasNonNull("sku_id")) {
                long skuId = sku.path("sku_id").asLong();
                String existingCode = remote.skuIdToCode.get(skuId);
                if (!updating || existingCode == null) {
                    return false;
                }
                next.put(skuId, existingCode);
            } else {
                String outId = sku.path("out_sku_id").asText();
                if (outId.isBlank()) {
                    return false;
                }
                next.put((long) (++skuSeq), outId);
            }
        }
        remote.skuIdToCode = next;
        return true;
    }

    private static void handleGet(HttpExchange exchange, JsonNode body) throws IOException {
        String id = body.path("product_id").asText();
        Remote remote = REMOTES.get(id);
        if (remote == null) {
            respondJson(exchange, 200, error(10020052, "product not found"));
            return;
        }
        List<Map<String, Object>> skus = new ArrayList<>();
        remote.skuIdToCode.forEach((skuId, outSkuId) -> skus.add(Map.of(
                "sku_id", skuId, "out_sku_id", outSkuId)));
        Map<String, Object> product = new LinkedHashMap<>();
        product.put("product_id", remote.id);
        product.put("title", remote.title);
        product.put("skus", skus);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("errcode", 0);
        response.put("errmsg", "ok");
        response.put("product", product);
        respondJson(exchange, 200, response);
    }

    private static void handleDelete(HttpExchange exchange, JsonNode body) throws IOException {
        String id = body.path("product_id").asText();
        if (!REMOTES.containsKey(id)) {
            respondJson(exchange, 200, error(10020052, "product not found"));
            return;
        }
        if (auditDeleteOnce) {
            auditDeleteOnce = false;
            respondJson(exchange, 200, error(10020049, "product is under audit"));
            return;
        }
        REMOTES.remove(id);
        respondJson(exchange, 200, ok());
    }

    private static void handleDelist(HttpExchange exchange, JsonNode body) throws IOException {
        String id = body.path("product_id").asText();
        if (!REMOTES.containsKey(id)) {
            respondJson(exchange, 200, error(10020065, "product is not listed"));
            return;
        }
        if (auditDelistOnce) {
            auditDelistOnce = false;
            respondJson(exchange, 200, error(10020049, "product is under audit"));
            return;
        }
        respondJson(exchange, 200, ok());
    }

    private static Map<String, Object> ok() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("errcode", 0);
        result.put("errmsg", "ok");
        return result;
    }

    private static Map<String, Object> error(int code, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("errcode", code);
        result.put("errmsg", message);
        return result;
    }

    private static void respondJson(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static String queryParam(String query, String key) {
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String name = eq >= 0 ? pair.substring(0, eq) : pair;
            if (name.equals(key)) {
                return eq >= 0 ? java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8) : "";
            }
        }
        return null;
    }

    private static final class Remote {
        private String id;
        private String title;
        private Map<Long, String> skuIdToCode = new LinkedHashMap<>();
    }

    private record Call(String path, String query, String contentType, JsonNode body) {
    }
}
