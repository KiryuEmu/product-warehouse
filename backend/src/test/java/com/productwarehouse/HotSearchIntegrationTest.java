package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.productwarehouse.config.AppProperties;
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

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * End-to-end contract tests against local HTTP stubs for Kuaishou's official
 * keyword-search API and Pinduoduo's mobile website response shape. No real
 * merchant account, browser session or external site is used by these tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HotSearchIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path GOODS_ROOT = Path.of(System.getProperty("java.io.tmpdir"),
            "pw-test-hot-search-goods-" + UUID.randomUUID());
    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final String KS_APP_KEY = "ks-test-app";
    private static final String KS_SIGN_SECRET = "ks-test-sign-secret";
    private static final String KS_ACCESS_TOKEN = "ks-test-access-token";
    private static final String PDD_COOKIE = "pdd_test_session=fixture-only-session";
    private static final String PDD_USER_AGENT = "PddH5ContractTest/1.0";
    private static final String KS_PATH =
            "/ks/open/distribution/cps/kwaimoney/selection/item/list";
    private static final List<String> UPSTREAM_ERRORS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger KS_REQUESTS = new AtomicInteger();
    private static final AtomicInteger PDD_REQUESTS = new AtomicInteger();
    private static final AtomicInteger MEDIA_HITS = new AtomicInteger();
    private static final AtomicReference<String> PDD_MODE = new AtomicReference<>("ok");
    private static final HttpServer SERVER;
    private static final int PORT;
    private static final String BASE;
    private static final byte[] PNG = png();
    private static final byte[] MP4 = mp4();

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            BASE = "http://127.0.0.1:" + PORT;
            SERVER.createContext("/ks/", HotSearchIntegrationTest::handleKuaishou);
            SERVER.createContext("/pdd", HotSearchIntegrationTest::handlePinduoduo);
            SERVER.createContext("/media/", HotSearchIntegrationTest::handleMedia);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void searchProperties(DynamicPropertyRegistry registry) {
        registry.add("app.goods.storage-dir", GOODS_ROOT::toString);
        registry.add("app.goods.allow-private-hosts", () -> "true");
        registry.add("app.goods.download-enabled", () -> "true");
        registry.add("app.goods.timeout-seconds", () -> "3");
        registry.add("app.hot.allow-private-hosts", () -> "true");
        registry.add("app.hot-search.timeout-seconds", () -> "3");
        registry.add("app.hot-search.kuaishou.base-url", () -> BASE + "/ks");
        registry.add("app.hot-search.kuaishou.app-key", () -> KS_APP_KEY);
        registry.add("app.hot-search.kuaishou.sign-secret", () -> KS_SIGN_SECRET);
        registry.add("app.hot-search.kuaishou.access-token", () -> KS_ACCESS_TOKEN);
        registry.add("app.hot-search.kuaishou.sign-method", () -> "MD5");
        registry.add("app.hot-search.kuaishou.plan-type", () -> "2");
        registry.add("app.hot-search.pinduoduo.base-url", () -> BASE + "/pdd");
        registry.add("app.hot-search.pinduoduo.cookie", () -> PDD_COOKIE);
        registry.add("app.hot-search.pinduoduo.user-agent", () -> PDD_USER_AGENT);
    }

    @AfterAll
    static void cleanup() throws IOException {
        SERVER.stop(0);
        if (Files.exists(GOODS_ROOT)) {
            try (Stream<Path> paths = Files.walk(GOODS_ROOT)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppProperties properties;

    @BeforeEach
    void reset() {
        UPSTREAM_ERRORS.clear();
        KS_REQUESTS.set(0);
        PDD_REQUESTS.set(0);
        MEDIA_HITS.set(0);
        PDD_MODE.set("ok");
    }

    @Test
    void kuaishouSearchPaginatesThenBatchCollectDownloadsIntoIsolatedGoodsFolders() throws Exception {
        String bearer = bearer();

        MvcResult first = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "  连帽卫衣  ", "pageSize", 2));
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        JsonNode firstData = data(first);
        String searchId = firstData.path("searchId").asText();
        assertThat(searchId).isNotBlank();
        assertThat(firstData.path("platform").asText()).isEqualTo("KUAISHOU");
        assertThat(firstData.path("keyword").asText()).isEqualTo("连帽卫衣");
        assertThat(firstData.path("hasMore").asBoolean()).isTrue();
        assertThat(firstData.path("nextPageToken").asText()).isEqualTo("2");
        assertThat(firstData.path("total").asLong()).isEqualTo(3);
        assertThat(firstData.path("items")).hasSize(2);
        JsonNode firstItem = firstData.path("items").get(0);
        assertThat(firstItem.path("externalId").asText()).isEqualTo("1001001");
        assertThat(firstItem.path("platform").asText()).isEqualTo("KUAISHOU");
        assertThat(firstItem.path("provider").asText()).isEqualTo("快手小店开放平台");
        assertThat(firstItem.path("sourceUrl").asText()).isEqualTo("https://www.kwaixiaodian.com/");
        assertThat(firstItem.path("price").decimalValue()).isEqualByComparingTo("129.90");
        assertThat(firstItem.path("originalPrice").decimalValue()).isEqualByComparingTo("199.90");
        assertThat(firstItem.path("commissionRate").decimalValue()).isEqualByComparingTo("15.00");
        assertThat(firstItem.path("commissionAmount").decimalValue()).isEqualByComparingTo("19.49");
        assertThat(firstItem.path("salesTip").asText()).contains("1.2万");
        assertThat(firstItem.path("mainImageUrl").asText()).isEqualTo(BASE + "/media/ks-main.png");
        assertThat(firstItem.path("detailImages")).hasSize(2);
        assertThat(firstItem.path("videoUrls")).hasSize(1);
        assertThat(firstItem.path("goodsFolder").isNull()).isTrue();
        assertThat(firstItem.path("assets")).isEmpty();
        assertThat(firstItem.path("warnings")).isEmpty();
        assertThat(firstItem.path("attributes").path("distributionApi").asText())
                .isEqualTo("open.distribution.cps.kwaimoney.selection.item.list");
        JsonNode secondItem = firstData.path("items").get(1);
        assertThat(secondItem.path("externalId").asText()).isEqualTo("1001002");
        assertThat(secondItem.path("warnings").get(0).asText()).contains("未返回参考价");
        assertThat(KS_REQUESTS.get()).isEqualTo(1);
        assertThat(UPSTREAM_ERRORS).isEmpty();

        // Second page continues the same signed search using the opaque cursor.
        MvcResult second = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "连帽卫衣", "pageSize", 2,
                        "searchId", searchId, "pageToken", "2"));
        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        JsonNode secondData = data(second);
        assertThat(secondData.path("items")).hasSize(1);
        assertThat(secondData.path("items").get(0).path("externalId").asText()).isEqualTo("1001003");
        assertThat(secondData.path("items").get(0).path("price").decimalValue()).isEqualByComparingTo("59.90");
        assertThat(secondData.path("hasMore").asBoolean()).isFalse();
        assertThat(secondData.path("nextPageToken").isNull()).isTrue();
        assertThat(KS_REQUESTS.get()).isEqualTo(2);

        // Batch-select two leads: each receives its own Goods folder, and the
        // downloaded local URLs are what the form applies.
        MvcResult collected = authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", searchId, "platform", "KUAISHOU",
                        "externalIds", List.of("1001001", "1001002")));
        assertThat(collected.getResponse().getStatus()).isEqualTo(200);
        JsonNode collectedData = data(collected);
        assertThat(collectedData).hasSize(2);
        JsonNode savedFirst = collectedData.get(0);
        JsonNode savedSecond = collectedData.get(1);
        assertThat(savedFirst.path("externalId").asText()).isEqualTo("1001001");
        assertThat(savedFirst.path("goodsFolder").asText()).isNotBlank().isNotEqualTo(savedSecond.path("goodsFolder").asText());
        assertThat(savedFirst.path("assets")).hasSize(3);
        assertThat(savedSecond.path("assets")).hasSize(1);
        List<String> roles = new ArrayList<>();
        for (JsonNode asset : savedFirst.path("assets")) {
            roles.add(asset.path("role").asText());
            String url = asset.path("url").asText();
            assertThat(URLDecoder.decode(url, StandardCharsets.UTF_8))
                    .startsWith("/api/goods/files/").contains(savedFirst.path("goodsFolder").asText());
            assertThat(Files.readAllBytes(GOODS_ROOT.resolve(asset.path("relativePath").asText())))
                    .isEqualTo("VIDEO".equals(asset.path("kind").asText()) ? MP4 : PNG);
            MvcResult served = mockMvc.perform(get(java.net.URI.create(url))).andReturn();
            assertThat(served.getResponse().getStatus()).isEqualTo(200);
            assertThat(served.getResponse().getContentAsByteArray())
                    .isEqualTo("VIDEO".equals(asset.path("kind").asText()) ? MP4 : PNG);
        }
        assertThat(roles).containsExactly("MAIN", "DETAIL", "VIDEO");
        assertThat(savedFirst.path("mainImageUrl").asText()).isEqualTo(BASE + "/media/ks-main.png");
        assertThat(savedSecond.path("warnings").get(0).asText()).contains("未返回参考价");
        assertThat(savedSecond.path("mainImageUrl").asText()).isEqualTo(BASE + "/media/ks-second.png");
        assertThat(URLDecoder.decode(savedSecond.path("assets").get(0).path("url").asText(), StandardCharsets.UTF_8))
                .contains(savedSecond.path("goodsFolder").asText());
        int mediaAfterFirstCollect = MEDIA_HITS.get();
        assertThat(mediaAfterFirstCollect).isEqualTo(4);

        // A repeated apply reuses the already downloaded folders instead of downloading again.
        MvcResult cached = authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", searchId, "platform", "KUAISHOU",
                        "externalIds", List.of("1001001", "1001002")));
        assertThat(cached.getResponse().getStatus()).isEqualTo(200);
        assertThat(data(cached).get(0).path("assets")).hasSize(3);
        assertThat(data(cached).get(1).path("assets")).hasSize(1);
        assertThat(MEDIA_HITS.get()).isEqualTo(mediaAfterFirstCollect);
        assertThat(UPSTREAM_ERRORS).isEmpty();

        // A validly signed request is required; tampered provider business
        // params must be rejected before any search response is issued.
        MvcResult invalid = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "连帽卫衣", "pageSize", 2,
                        "searchId", searchId, "pageToken", "999"));
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
        assertThat(message(invalid)).contains("分页标识已失效");
        assertThat(KS_REQUESTS.get()).isEqualTo(2);
    }

    @Test
    void pinduoduoSearchReadsRealMobilePageShapeAndCollectsWithoutTheOfficialApi() throws Exception {
        String bearer = bearer();
        MvcResult first = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "PINDUODUO", "keyword", "保温杯", "pageSize", 10));
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        JsonNode firstData = data(first);
        assertThat(firstData.path("platform").asText()).isEqualTo("PINDUODUO");
        assertThat(firstData.path("hasMore").asBoolean()).isFalse();
        assertThat(firstData.path("total").isNull()).isTrue();
        assertThat(firstData.path("nextPageToken").isNull()).isTrue();
        assertThat(firstData.path("warnings").get(0).asText()).contains("移动网页版首屏");
        assertThat(firstData.path("items")).hasSize(2);
        JsonNode item = firstData.path("items").get(0);
        assertThat(item.path("externalId").asText()).isEqualTo("2002001");
        assertThat(item.path("title").asText()).isEqualTo("拼多多不锈钢保温杯");
        assertThat(item.path("platform").asText()).isEqualTo("PINDUODUO");
        assertThat(item.path("provider").asText()).isEqualTo("拼多多网页版");
        assertThat(item.path("dataSource").asText()).isEqualTo("拼多多移动网页版搜索结果");
        assertThat(item.path("sourceUrl").asText()).isEqualTo(
                "https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564"
                        + "&is_back=1&bsch_is_search_mall=&bsch_show_active_page=");
        assertThat(item.path("price").decimalValue()).isEqualByComparingTo("9.90");
        assertThat(item.path("originalPrice").decimalValue()).isEqualByComparingTo("19.80");
        assertThat(item.path("commissionRate").isNull()).isTrue();
        assertThat(item.path("commissionAmount").isNull()).isTrue();
        assertThat(item.path("shopName").asText()).isEmpty();
        assertThat(item.path("brand").asText()).isEmpty();
        assertThat(item.path("mainImageUrl").asText()).isEqualTo(BASE + "/media/pdd-main.png");
        assertThat(item.path("detailImages")).isEmpty();
        assertThat(item.path("videoUrls")).isEmpty();
        assertThat(item.path("salesTip").asText()).isEqualTo("本店已拼13.3万+件");
        assertThat(item.path("attributes").path("goodsId").asText()).isEqualTo("2002001");
        assertThat(item.path("attributes").path("mallId").asText()).isEqualTo("277304371");
        assertThat(item.path("attributes").has("distributionApi")).isFalse();
        assertThat(PDD_REQUESTS.get()).isEqualTo(1);
        assertThat(UPSTREAM_ERRORS).isEmpty();

        // 商品页首屏包含广告；needAdLogo=true 的条目不进入可选结果。
        assertThat(firstData.path("items").findValuesAsText("externalId")).doesNotContain("2002009");
        JsonNode secondItem = firstData.path("items").get(1);
        assertThat(secondItem.path("originalPrice").isNull()).isTrue();
        assertThat(secondItem.path("price").decimalValue()).isEqualByComparingTo("5.90");

        // Both hits share a title. Their provider identity still produces separate folders.
        MvcResult collected = authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", firstData.path("searchId").asText(), "platform", "PINDUODUO",
                        "externalIds", List.of("2002001", "2002002")));
        assertThat(collected.getResponse().getStatus()).isEqualTo(200);
        JsonNode collectedPdd = data(collected);
        assertThat(collectedPdd).hasSize(2);
        JsonNode saved = collectedPdd.get(0);
        assertThat(saved.path("goodsFolder").asText()).isNotBlank()
                .isNotEqualTo(collectedPdd.get(1).path("goodsFolder").asText());
        assertThat(saved.path("sourceUrl").asText()).isEqualTo(
                "https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564"
                        + "&is_back=1&bsch_is_search_mall=&bsch_show_active_page=");
        assertThat(saved.path("externalId").asText()).isEqualTo("2002001");
        assertThat(saved.path("assets")).hasSize(1);
        assertThat(saved.path("assets").get(0).path("role").asText()).isEqualTo("MAIN");
        assertThat(saved.path("assets").get(0).path("relativePath").asText()).contains("main-01.png");
        assertThat(collectedPdd.get(1).path("assets")).hasSize(1);
        assertThat(UPSTREAM_ERRORS).isEmpty();
    }

    @Test
    void pinduoduoCopiedProductLinkReadsDetailAndDownloadsItsOwnAssets() throws Exception {
        String bearer = bearer();
        MvcResult resolved = authedPost(bearer, "/api/hot-products/resolve-link",
                Map.of("url", "https://mobile.yangkeduo.com/goods.html?goods_id=2003001"));
        assertThat(resolved.getResponse().getStatus()).isEqualTo(200);
        JsonNode product = data(resolved);
        assertThat(product.path("platform").isNull()).isTrue();
        assertThat(product.path("platformLabel").asText()).isEqualTo("拼多多");
        assertThat(product.path("provider").asText()).isEqualTo("拼多多网页版");
        assertThat(product.path("externalId").asText()).isEqualTo("2003001");
        assertThat(product.path("title").asText()).isEqualTo("拼多多详情验收保温杯");
        assertThat(product.path("shopName").asText()).isEqualTo("拼多多 E2E 店铺");
        assertThat(product.path("brand").asText()).isEqualTo("E2E 品牌");
        assertThat(product.path("categoryName").asText()).isEqualTo("家居日用");
        assertThat(product.path("price").decimalValue()).isEqualByComparingTo("29.90");
        assertThat(product.path("mainImageUrl").asText()).isNotBlank();
        assertThat(product.path("detailImages")).hasSize(2);
        assertThat(product.path("videoUrls")).hasSize(1);
        assertThat(product.path("attributes").path("goodsId").asText()).isEqualTo("2003001");
        assertThat(product.path("goodsFolder").asText()).isNotBlank();
        List<String> roles = new ArrayList<>();
        for (JsonNode asset : product.path("assets")) {
            roles.add(asset.path("role").asText());
            assertThat(Files.readAllBytes(GOODS_ROOT.resolve(asset.path("relativePath").asText())))
                    .isEqualTo("VIDEO".equals(asset.path("kind").asText()) ? MP4 : PNG);
        }
        assertThat(roles).containsExactly("MAIN", "DETAIL", "DETAIL", "VIDEO");
        assertThat(UPSTREAM_ERRORS).isEmpty();
    }

    @Test
    void pinduoduoWebSessionAndVerificationFailuresAreActionableWithoutLeakingTheCookie() throws Exception {
        String bearer = bearer();
        AppProperties.Pinduoduo pdd = properties.getHotSearch().getPinduoduo();
        String configuredCookie = pdd.getCookie();
        try {
            pdd.setCookie("");
            MvcResult missing = authedPost(bearer, "/api/hot-products/search",
                    Map.of("platform", "PINDUODUO", "keyword", "保温杯"));
            assertThat(missing.getResponse().getStatus()).isEqualTo(400);
            assertThat(message(missing)).contains("APP_PINDUODUO_H5_COOKIE");
            assertThat(PDD_REQUESTS.get()).isZero();

            MvcResult readiness = mockMvc.perform(get("/api/hot-products/search/providers")
                    .header("Authorization", bearer)).andReturn();
            JsonNode pddReadiness = data(readiness).get(1);
            assertThat(pddReadiness.path("configured").asBoolean()).isFalse();
            assertThat(pddReadiness.path("missingConfiguration").toString())
                    .contains("APP_PINDUODUO_H5_COOKIE");
        } finally {
            pdd.setCookie(configuredCookie);
        }

        // A real verification redirect must fail explicitly; no captcha solver or bypass.
        PDD_MODE.set("verify");
        MvcResult verify = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "PINDUODUO", "keyword", "保温杯"));
        assertThat(verify.getResponse().getStatus()).isEqualTo(502);
        assertThat(message(verify)).contains("安全验证", "不会自动破解或绕过");
        assertThat(verify.getResponse().getContentAsString()).doesNotContain(PDD_COOKIE);

        PDD_MODE.set("login");
        MvcResult login = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "PINDUODUO", "keyword", "保温杯"));
        assertThat(login.getResponse().getStatus()).isEqualTo(400);
        assertThat(message(login)).contains("未登录或已过期");
        assertThat(login.getResponse().getContentAsString()).doesNotContain(PDD_COOKIE);

        PDD_MODE.set("changed");
        MvcResult changed = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "PINDUODUO", "keyword", "保温杯"));
        assertThat(changed.getResponse().getStatus()).isEqualTo(502);
        assertThat(message(changed)).contains("未返回可识别的商品结果");
        assertThat(changed.getResponse().getContentAsString()).doesNotContain(PDD_COOKIE);
        assertThat(UPSTREAM_ERRORS).isEmpty();
    }

    @Test
    void searchValidatesInputsSessionsOwnershipAndSelectionBeforeDownloading() throws Exception {
        String bearer = bearer();
        MvcResult readiness = mockMvc.perform(get("/api/hot-products/search/providers")
                .header("Authorization", bearer)).andReturn();
        assertThat(readiness.getResponse().getStatus()).isEqualTo(200);
        JsonNode providers = data(readiness);
        assertThat(providers).hasSize(2);
        assertThat(providers.get(0).path("platform").asText()).isEqualTo("KUAISHOU");
        assertThat(providers.get(0).path("configured").asBoolean()).isTrue();
        assertThat(providers.get(0).path("missingConfiguration")).isEmpty();
        assertThat(providers.get(0).path("storefrontUrl").asText()).isEqualTo("https://www.kwaixiaodian.com/");
        assertThat(providers.get(1).path("platform").asText()).isEqualTo("PINDUODUO");
        assertThat(providers.get(1).path("storefrontUrl").asText()).isEqualTo(
                "https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564"
                        + "&is_back=1&bsch_is_search_mall=&bsch_show_active_page=");
        assertThat(providers.get(1).path("configured").asBoolean()).isTrue();
        assertThat(providers.get(1).path("missingConfiguration")).isEmpty();
        assertThat(readiness.getResponse().getContentAsString()).doesNotContain(
                KS_SIGN_SECRET, KS_ACCESS_TOKEN, PDD_COOKIE);
        assertThat(mockMvc.perform(get("/api/hot-products/search/providers")).andReturn()
                .getResponse().getStatus()).isIn(401, 403);

        MvcResult ks = authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "连帽卫衣", "pageSize", 2));
        JsonNode ksData = data(ks);
        String searchId = ksData.path("searchId").asText();
        String firstId = ksData.path("items").get(0).path("externalId").asText();

        // Unsupported platform, blank keyword, oversized page size.
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "DOUYIN", "keyword", "卫衣")).getResponse().getStatus()).isEqualTo(400);
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", " ")).getResponse().getStatus()).isEqualTo(400);
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "卫衣", "pageSize", 51)).getResponse().getStatus()).isEqualTo(400);

        // A cursor without its server-issued session, a wrong keyword and a mismatched platform all fail closed.
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "卫衣", "pageToken", "2")).getResponse().getStatus()).isEqualTo(400);
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "KUAISHOU", "keyword", "外套", "searchId", searchId, "pageToken",
                        ksData.path("nextPageToken").asText())).getResponse().getStatus()).isEqualTo(400);
        assertThat(authedPost(bearer, "/api/hot-products/search",
                Map.of("platform", "PINDUODUO", "keyword", "卫衣", "searchId", searchId, "pageToken",
                        ksData.path("nextPageToken").asText())).getResponse().getStatus()).isEqualTo(400);

        // A provider ID that this session never returned is never forwarded to the downloader.
        MvcResult unknown = authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", searchId, "platform", "KUAISHOU",
                        "externalIds", List.of(firstId, "https://evil.test/a.png")));
        assertThat(unknown.getResponse().getStatus()).isEqualTo(400);
        assertThat(message(unknown)).contains("不在本次搜索结果中");
        assertThat(MEDIA_HITS.get()).isZero();

        // Wrong platform for the collect call and an absent session are rejected.
        assertThat(authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", searchId, "platform", "PINDUODUO", "externalIds", List.of(firstId)))
                .getResponse().getStatus()).isEqualTo(400);
        assertThat(authedPost(bearer, "/api/hot-products/search/collect",
                Map.of("searchId", "missing-session", "platform", "KUAISHOU", "externalIds", List.of(firstId)))
                .getResponse().getStatus()).isEqualTo(410);

        // Unauthenticated access is denied; product:write is required by the controller.
        assertThat(mockMvc.perform(post("/api/hot-products/search")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"platform\":\"KUAISHOU\",\"keyword\":\"卫衣\"}")).andReturn().getResponse().getStatus())
                .isIn(401, 403);
    }

    @Test
    void shareImportReadsPastedWechatTextWithPublicPddLinkAndKeepsPrivateCardsOffline() throws Exception {
        String bearer = bearer();
        String copiedText = "【拼多多】超值好物分享给你，快来看看吧！ "
                + "https://mobile.yangkeduo.com/goods.html?goods_id=2003001&refer_share_id=e2e-mixed-text-copy";
        MvcResult result = authedPost(bearer, "/api/share-import/resolve",
                Map.of("text", copiedText, "channel", "WECHAT_PASTE"));
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = data(result);
        assertThat(body.path("status").asText()).isEqualTo("RESOLVED");
        assertThat(body.path("success").asBoolean()).isTrue();
        assertThat(body.path("platform").asText()).isEqualTo("PINDUODUO");
        assertThat(body.path("retryable").asBoolean()).isFalse();
        assertThat(body.path("nextAction").asText()).isEqualTo("REVIEW_AND_SAVE");
        JsonNode product = body.path("product");
        assertThat(product.path("platform").isNull()).isTrue();
        assertThat(product.path("platformLabel").asText()).isEqualTo("拼多多");
        assertThat(product.path("externalId").asText()).isEqualTo("2003001");
        assertThat(product.path("title").asText()).isEqualTo("拼多多详情验收保温杯");
        assertThat(product.path("goodsFolder").asText()).isNotBlank();
        assertThat(product.path("assets")).isNotEmpty();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(PDD_COOKIE, PDD_USER_AGENT);

        int hitsBeforePrivate = MEDIA_HITS.get();
        int pddBeforePrivate = PDD_REQUESTS.get();
        MvcResult privateCard = authedPost(bearer, "/api/share-import/resolve",
                Map.of("text", "好友分享 #小程序://拼多多/PrivateTokenShouldNeverBeFetched"));
        assertThat(privateCard.getResponse().getStatus()).isEqualTo(200);
        JsonNode privateData = data(privateCard);
        assertThat(privateData.path("status").asText()).isEqualTo("NEEDS_PUBLIC_LINK");
        assertThat(privateData.path("success").asBoolean()).isFalse();
        assertThat(privateData.path("product").isNull()).isTrue();
        assertThat(privateData.path("message").asText()).contains("未发起外网请求");
        assertThat(MEDIA_HITS.get()).isEqualTo(hitsBeforePrivate);
        assertThat(PDD_REQUESTS.get()).isEqualTo(pddBeforePrivate);
        assertThat(UPSTREAM_ERRORS).isEmpty();

        MvcResult unauthenticated = mockMvc.perform(post("/api/share-import/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(Map.of("text", copiedText)))).andReturn();
        assertThat(unauthenticated.getResponse().getStatus()).isIn(401, 403);
    }

    private String bearer() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MAPPER.writeValueAsString(Map.of("username", "admin", "password", DEMO_PASSWORD))))
                .andReturn();
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        String token = data(login).path("accessToken").asText();
        assertThat(token).isNotBlank();
        return "Bearer " + token;
    }

    private MvcResult authedPost(String bearer, String url, Object body) throws Exception {
        return mockMvc.perform(post(url)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MAPPER.writeValueAsString(body)))
                .andReturn();
    }

    private static JsonNode data(MvcResult result) throws Exception {
        return MAPPER.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private static String message(MvcResult result) throws Exception {
        return MAPPER.readTree(result.getResponse().getContentAsString()).path("message").asText();
    }

    private static void handleKuaishou(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equals(exchange.getRequestMethod())) {
                throw new AssertionError("快手搜索必须为 GET");
            }
            if (!KS_PATH.equals(exchange.getRequestURI().getPath())) {
                throw new AssertionError("unexpected Kuaishou path: " + exchange.getRequestURI().getPath());
            }
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            assertThat(query).containsEntry("appkey", KS_APP_KEY)
                    .containsEntry("access_token", KS_ACCESS_TOKEN)
                    .containsEntry("signMethod", "MD5")
                    .containsEntry("version", "1")
                    .containsEntry("method", "open.distribution.cps.kwaimoney.selection.item.list");
            String timestamp = query.get("timestamp");
            assertThat(timestamp).matches("\\d{13}");
            assertThat(Math.abs(System.currentTimeMillis() - Long.parseLong(timestamp))).isLessThan(60_000L);
            String param = query.get("param");
            String expectedSource = "access_token=" + KS_ACCESS_TOKEN
                    + "&appkey=" + KS_APP_KEY
                    + "&method=" + query.get("method")
                    + "&param=" + param
                    + "&signMethod=MD5"
                    + "&timestamp=" + timestamp
                    + "&version=1"
                    + "&signSecret=" + KS_SIGN_SECRET;
            assertThat(query.get("sign")).isEqualTo(md5(expectedSource));

            JsonNode request = MAPPER.readTree(param);
            assertThat(request.path("planType").asInt()).isEqualTo(2);
            assertThat(request.path("pageSize").asInt()).isEqualTo(2);
            int page = request.has("pageIndex") ? Integer.parseInt(request.path("pageIndex").asText()) : 1;
            KS_REQUESTS.incrementAndGet();
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("result", 1);
            Map<String, Object> data = new LinkedHashMap<>();
            if (page == 1) {
                assertThat(request.path("keyword").asText()).isEqualTo("连帽卫衣");
                assertThat(request.has("pageIndex")).isFalse();
                data.put("itemList", List.of(
                        ksItem("1001001", "快手 连帽卫衣 加厚款", "19990", "12990", "150",
                                BASE + "/media/ks-main.png", List.of(BASE + "/media/ks-detail.png", BASE + "/media/ks-main.png"),
                                List.of(BASE + "/media/ks-clip.mp4")),
                        ksItem("1001002", "快手 高性价比保温杯", "", "", "100",
                                BASE + "/media/ks-second.png", List.of(), List.of())));
                data.put("pageIndex", "2");
            } else if (page == 2) {
                assertThat(request.path("keyword").asText()).isEqualTo("连帽卫衣");
                assertThat(request.path("pageIndex").asText()).isEqualTo("2");
                data.put("itemList", List.of(ksItem("1001003", "快手 搜索第二页商品", "5990", "", "250",
                        BASE + "/media/ks-second.png", List.of(), List.of())));
                data.put("pageIndex", "");
            } else {
                data.put("itemList", List.of());
                data.put("pageIndex", "");
            }
            data.put("total", 3);
            root.put("data", data);
            respond(exchange, 200, root);
        } catch (Throwable ex) {
            UPSTREAM_ERRORS.add(String.valueOf(ex));
            respond(exchange, 500, Map.of("error_msg", String.valueOf(ex), "error_code", "STUB"));
        }
    }

    private static Map<String, Object> ksItem(String id, String title, String originalPrice, String salePrice,
                                               String promotionRate, String image, List<String> gallery,
                                               List<String> videos) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("goodsId", id);
        item.put("goodsTitle", title);
        item.put("mallName", "快手样板服饰店");
        item.put("mallId", "ks-mall-1");
        item.put("categoryId", "10086");
        item.put("categoryName", "服饰 > 男装 > 卫衣");
        item.put("goodsPrice", originalPrice);
        item.put("zkGoodsPrice", salePrice);
        item.put("promotionRate", promotionRate);
        item.put("salesTip", "已售 1.2万件");
        item.put("goodsDesc", "本地契约夹具商品 " + id);
        item.put("goodsImageUrl", image);
        item.put("goodsGalleryUrls", gallery);
        item.put("videoUrls", videos);
        return item;
    }

    private static void handlePinduoduo(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equals(exchange.getRequestMethod())) {
                throw new AssertionError("拼多多网页搜索必须为 GET");
            }
            String path = exchange.getRequestURI().getPath();
            if ("/pdd/goods.html".equals(path)) {
                assertThat(exchange.getRequestHeaders().getFirst("Cookie")).isEqualTo(PDD_COOKIE);
                assertThat(exchange.getRequestHeaders().getFirst("User-Agent")).isEqualTo(PDD_USER_AGENT);
                assertThat(parseQuery(exchange.getRequestURI().getRawQuery())).containsEntry("goods_id", "2003001");
                PDD_REQUESTS.incrementAndGet();
                Map<String, Object> goods = new LinkedHashMap<>();
                goods.put("goodsID", "2003001");
                goods.put("goodsName", "拼多多详情验收保温杯");
                goods.put("goodsDesc", "详情页中可读取的普通商品说明");
                goods.put("minGroupPrice", 2990);
                goods.put("minNormalPrice", 3990);
                goods.put("goodsImageUrl", BASE + "/media/pdd-main.png");
                goods.put("goodsGallery", List.of(
                        Map.of("url", BASE + "/media/pdd-main.png"),
                        Map.of("url", BASE + "/media/pdd-detail-a.png")));
                goods.put("detailGallery", List.of(Map.of("url", BASE + "/media/pdd-detail-b.png")));
                goods.put("videoGallery", List.of(Map.of("url", BASE + "/media/pdd-detail-video.mp4")));
                goods.put("mall", Map.of("mallName", "拼多多 E2E 店铺", "mallID", "9001"));
                goods.put("brandName", "E2E 品牌");
                goods.put("categoryName", "家居日用");
                Map<String, Object> init = new LinkedHashMap<>();
                init.put("needLogin", false);
                init.put("goods", goods);
                Map<String, Object> raw = Map.of("stores", Map.of("store", Map.of("initDataObj", init)));
                respondHtml(exchange, 200, "<!doctype html><html><body><h1>拼多多商品详情</h1><script>window.rawData="
                        + MAPPER.writeValueAsString(raw) + ";</script></body></html>");
                return;
            }
            if (!"/pdd/search_result.html".equals(path)) {
                throw new AssertionError("unexpected PDD path: " + exchange.getRequestURI().getPath());
            }
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            assertThat(query).containsEntry("search_key", "保温杯");
            assertThat(exchange.getRequestHeaders().getFirst("Cookie")).isEqualTo(PDD_COOKIE);
            assertThat(exchange.getRequestHeaders().getFirst("User-Agent")).isEqualTo(PDD_USER_AGENT);
            PDD_REQUESTS.incrementAndGet();
            String mode = PDD_MODE.get();
            if ("verify".equals(mode)) {
                exchange.getResponseHeaders().set("Location", "/psnl_verification.html?VerifyAuthToken=stub");
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
                return;
            }
            if ("login".equals(mode)) {
                respondHtml(exchange, 200, "<html><title>拼多多登录</title><a href='/login.html'>扫码登录</a></html>");
                return;
            }
            if ("changed".equals(mode)) {
                respondHtml(exchange, 200, "<html><body>temporarily unavailable</body></html>");
                return;
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("hasLogin", true);
            data.put("ssrListData", Map.of("list", List.of(
                    pddH5Item("2002001", "拼多多不锈钢保温杯", 1980, "9.90", BASE + "/media/pdd-main.png", false),
                    pddH5Item("2002002", "拼多多不锈钢保温杯", 590, "5.90", BASE + "/media/pdd-second.png", false),
                    pddH5Item("2002009", "推广商品不应进入结果", 990, "9.90", BASE + "/media/pdd-third.png", true))));
            Map<String, Object> raw = Map.of("stores", Map.of("store", Map.of("data", data)));
            respondHtml(exchange, 200, "<!doctype html><html><body><h1>拼多多移动网页版</h1><script>window.rawData="
                    + MAPPER.writeValueAsString(raw) + ";</script></body></html>");
        } catch (Throwable ex) {
            UPSTREAM_ERRORS.add(String.valueOf(ex));
            exchange.sendResponseHeaders(500, -1);
        }
    }

    private static Map<String, Object> pddH5Item(String id, String title, int price, String priceInfo,
                                                  String image, boolean ad) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("goodsID", id);
        item.put("goodsName", title);
        item.put("price", price);
        item.put("priceInfo", priceInfo);
        item.put("imgUrl", image);
        item.put("needAdLogo", ad);
        item.put("salesTip", "本店已拼13.3万+件");
        if (!ad) {
            item.put("mallEntrance", Map.of("mall_id", "277304371"));
        }
        return item;
    }

    private static void respondHtml(HttpExchange exchange, int status, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        } finally {
            exchange.close();
        }
    }

    private static void handleMedia(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equals(exchange.getRequestMethod())) {
                throw new AssertionError("media must be GET");
            }
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith(".mp4")) {
                exchange.getResponseHeaders().set("Content-Type", "video/mp4");
                exchange.sendResponseHeaders(200, MP4.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(MP4);
                }
            } else {
                exchange.getResponseHeaders().set("Content-Type", "image/png");
                exchange.sendResponseHeaders(200, PNG.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(PNG);
                }
            }
            MEDIA_HITS.incrementAndGet();
        } catch (Throwable ex) {
            UPSTREAM_ERRORS.add(String.valueOf(ex));
            exchange.sendResponseHeaders(404, -1);
        } finally {
            exchange.close();
        }
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        } finally {
            exchange.close();
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> values = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return values;
        }
        for (String pair : raw.split("&")) {
            int separator = pair.indexOf('=');
            String key = separator < 0 ? pair : pair.substring(0, separator);
            String value = separator < 0 ? "" : pair.substring(separator + 1);
            values.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return values;
    }

    private static String md5(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] png() {
        try {
            BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(new Color(44, 117, 192));
            graphics.fillRect(0, 0, 4, 4);
            graphics.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] mp4() {
        byte[] bytes = new byte[32];
        bytes[3] = 24;
        byte[] header = "ftypisom".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, bytes, 4, header.length);
        return bytes;
    }
}
