package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Reads live merchant data (categories, publishing rules, freight templates, addresses,
 * existing after-sales copy) through the authenticated API. A local stub implements the
 * official response envelopes so the controller, parser and security boundary can be
 * checked without touching a real merchant account.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeChatAccountCatalogIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Object LOCK = new Object();
    private static final List<Call> CALLS = Collections.synchronizedList(new ArrayList<>());
    private static final String APP_ID = "wx0123456789abcdef";
    private static final String VALID_SECRET = "0123456789abcdef0123456789ABCDEF";
    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final HttpServer SERVER;
    private static final int PORT;
    private static int tokenSeq;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            SERVER.createContext("/", WeChatAccountCatalogIntegrationTest::handle);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void wechatProperties(DynamicPropertyRegistry registry) {
        registry.add("app.wechat.api-base-url", () -> "http://127.0.0.1:" + PORT);
        registry.add("app.wechat.stable-token-url", () -> "http://127.0.0.1:" + PORT + "/cgi-bin/stable_token");
        registry.add("app.wechat.timeout-seconds", () -> "2");
        registry.add("app.wechat.credential-key", () -> "integration-test-catalog-master-key-0123456789");
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void reset() {
        jdbcTemplate.update("delete from shop where name like '微信资料验收-%'");
        synchronized (LOCK) {
            CALLS.clear();
            tokenSeq = 0;
        }
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void catalogAndCategoryRuleComeFromConfiguredAccount() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "admin", "password", DEMO_PASSWORD))))
                .andReturn();
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        String token = data(login).path("accessToken").asText();
        long shopId = createConfiguredShop(token);
        try {
            synchronized (LOCK) {
                CALLS.clear();
            }

            MvcResult shopsResult = mockMvc.perform(get("/api/wechat/shops")
                            .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(shopsResult.getResponse().getStatus()).isEqualTo(200);
            JsonNode ourShop = null;
            for (JsonNode shop : data(shopsResult)) {
                if (shop.path("id").asLong() == shopId) {
                    ourShop = shop;
                }
            }
            assertThat(ourShop).isNotNull();
            assertThat(ourShop.path("configured").asBoolean()).isTrue();
            assertThat(ourShop.path("active").asBoolean()).isTrue();

            MvcResult catalogResult = mockMvc.perform(get("/api/wechat/shops/" + shopId + "/catalog")
                            .header("Authorization", "Bearer " + token)).andReturn();
            assertThat(catalogResult.getResponse().getStatus()).isEqualTo(200);
            JsonNode catalog = data(catalogResult);
            assertThat(catalog.path("shopId").asLong()).isEqualTo(shopId);
            assertThat(catalog.path("configured").asBoolean()).isTrue();
            assertThat(catalog.path("warnings")).isEmpty();
            assertThat(catalog.path("categories")).hasSize(3);
            JsonNode leaf = null;
            for (JsonNode category : catalog.path("categories")) {
                if ("101234".equals(category.path("id").asText())) leaf = category;
            }
            assertThat(leaf).isNotNull();
            assertThat(leaf.path("name").asText()).isEqualTo("卫衣");
            assertThat(leaf.path("parentId").asText()).isEqualTo("10123");
            assertThat(leaf.path("level").asInt()).isEqualTo(3);
            assertThat(leaf.path("path").asText()).isEqualTo("服饰 / 男装 / 卫衣");
            assertThat(leaf.path("leaf").asBoolean()).isTrue();
            assertThat(catalog.path("freightTemplates").get(0).path("id").asText()).isEqualTo("1061");
            assertThat(catalog.path("freightTemplates").get(0).path("name").asText()).isEqualTo("默认运费模板");
            JsonNode address = catalog.path("addresses").get(0);
            assertThat(address.path("id").asText()).isEqualTo("222333");
            assertThat(address.path("name").asText()).isEqualTo("退货仓");
            assertThat(address.path("detail").asText()).contains("张三", "18600000000", "广东省", "体育西路 1 号");
            List<String> afterSales = new ArrayList<>();
            catalog.path("afterSalesContents").forEach(node -> afterSales.add(node.asText()));
            assertThat(afterSales).containsExactly("支持七天无理由退换货", "拆封后不支持无理由退换货");

            // Every account-specific endpoint was called live (nothing read from a seed table).
            assertThat(calls("/shop/ec/category/all")).hasSize(1);
            assertThat(calls("/channels/ec/merchant/getfreighttemplatelist")).hasSize(1);
            assertThat(calls("/channels/ec/merchant/getfreighttemplatedetail")).hasSize(2);
            assertThat(calls("/channels/ec/merchant/address/list")).hasSize(1);
            assertThat(calls("/channels/ec/merchant/address/get")).hasSize(1);
            assertThat(calls("/channels/ec/product/list/get")).hasSize(1);
            assertThat(calls("/channels/ec/product/get")).hasSize(2);

            Map<String, Object> request = new LinkedHashMap<>();
            request.put("categoryId", "101234");
            request.put("brandId", "2100000000");
            MvcResult ruleResult = mockMvc.perform(post("/api/wechat/shops/" + shopId + "/category-rule")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(request))).andReturn();
            assertThat(ruleResult.getResponse().getStatus()).isEqualTo(200);
            JsonNode rule = data(ruleResult);
            assertThat(rule.path("shopId").asLong()).isEqualTo(shopId);
            assertThat(rule.path("categoryId").asText()).isEqualTo("101234");
            assertThat(rule.path("categoryName").asText()).isEqualTo("卫衣");
            JsonNode productRule = byName(rule.path("productAttributes"));
            JsonNode material = productRule.get("材质");
            assertThat(material.path("type").asText()).isEqualTo("single_select");
            assertThat(material.path("rawType").asText()).isEqualTo("select_one");
            assertThat(material.path("hint").asText()).isEqualTo("主要面料");
            assertThat(material.path("appendAllowed").asBoolean()).isTrue();
            assertThat(material.path("required").asBoolean()).isTrue();
            assertThat(texts(material.path("options"))).containsExactly("棉", "涤纶");
            JsonNode scene = productRule.get("适用场景");
            assertThat(scene.path("type").asText()).isEqualTo("multi_select");
            assertThat(scene.path("required").asBoolean()).isFalse();
            assertThat(texts(scene.path("options"))).containsExactly("日常", "运动");
            JsonNode collar = productRule.get("领型");
            assertThat(collar.path("required").asBoolean()).isFalse();
            assertThat(collar.path("requiredWhen")).hasSize(1);
            JsonNode condition = collar.path("requiredWhen").get(0);
            assertThat(condition).hasSize(2);
            assertThat(condition.get(0).path("field").asText()).isEqualTo("key");
            assertThat(condition.get(0).path("operator").asText()).isEqualTo("contains");
            assertThat(texts(condition.get(0).path("keywords"))).containsExactly("材质");
            assertThat(condition.get(1).path("field").asText()).isEqualTo("value");
            assertThat(condition.get(1).path("operator").asText()).isEqualTo("not_contains");
            assertThat(texts(condition.get(1).path("keywords"))).containsExactly("棉");
            JsonNode weight = productRule.get("克重");
            assertThat(weight.path("type").asText()).isEqualTo("integer");
            assertThat(weight.path("rawType").asText()).isEqualTo("integer_unit");
            assertThat(texts(weight.path("options"))).containsExactly("克", "千克");
            assertThat(rule.path("saleAttributes")).hasSize(1);
            JsonNode sizeRule = rule.path("saleAttributes").get(0);
            assertThat(sizeRule.path("name").asText()).isEqualTo("尺码");
            assertThat(sizeRule.path("type").asText()).isEqualTo("single_select");
            assertThat(sizeRule.path("required").asBoolean()).isTrue();
            assertThat(texts(sizeRule.path("options"))).containsExactly("M", "L", "XL");
            assertThat(rule.path("extraServices")).hasSize(2);
            assertThat(rule.path("extraServices").get(0).path("name").asText()).isEqualTo("seven_day_return");
            assertThat(texts(rule.path("extraServices").get(0).path("options"))).containsExactly("0", "1", "2");
            assertThat(rule.path("extraServices").get(1).path("type").asText()).isEqualTo("integer");

            List<Call> ruleCalls = calls("/shop/ec/category/getcategoryproductrule");
            assertThat(ruleCalls).hasSize(1);
            JsonNode ruleRequest = ruleCalls.get(0).body;
            assertThat(ruleRequest.path("cat_id").isNumber()).isTrue();
            assertThat(ruleRequest.path("cat_id").asLong()).isEqualTo(101234L);
            assertThat(ruleRequest.path("release_mode").asInt()).isZero();
            assertThat(ruleRequest.path("brand_id").asLong()).isEqualTo(2100000000L);

            // Input is validated before any upstream call is made.
            request.put("categoryId", "not-a-category");
            MvcResult invalid = mockMvc.perform(post("/api/wechat/shops/" + shopId + "/category-rule")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(request))).andReturn();
            assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
            assertThat(calls("/shop/ec/category/getcategoryproductrule")).hasSize(1);
        } finally {
            mockMvc.perform(delete("/api/shops/" + shopId).header("Authorization", "Bearer " + token)).andReturn();
        }
    }

    private long createConfiguredShop(String token) throws Exception {
        Map<String, Object> credential = new LinkedHashMap<>();
        credential.put("appId", APP_ID);
        credential.put("appSecret", VALID_SECRET);
        credential.put("forceRefresh", false);
        Map<String, Object> shop = new LinkedHashMap<>();
        shop.put("name", "微信资料验收-" + Long.toString(System.currentTimeMillis(), 36));
        shop.put("platform", "WECHAT");
        shop.put("platformShopId", "WX-CATALOG-" + System.nanoTime());
        shop.put("remark", "wechat account catalog integration test");
        shop.put("wechatCredential", credential);
        MvcResult created = mockMvc.perform(post("/api/shops")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(shop))).andReturn();
        assertThat(created.getResponse().getStatus()).isEqualTo(200);
        return data(created).path("id").asLong();
    }

    private static JsonNode byName(JsonNode array) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        array.forEach(node -> result.put(node.path("name").asText(), node));
        return MAPPER.valueToTree(result);
    }

    private static List<String> texts(JsonNode array) {
        List<String> result = new ArrayList<>();
        array.forEach(node -> result.add(node.asText()));
        return result;
    }

    private static List<Call> calls(String path) {
        synchronized (LOCK) {
            return CALLS.stream().filter(call -> path.equals(call.path)).toList();
        }
    }

    private static String json(Object value) throws Exception {
        return MAPPER.writeValueAsString(value);
    }

    private static JsonNode data(MvcResult result) throws Exception {
        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsByteArray());
        assertThat(root.path("code").asInt()).as("API response status").isZero();
        return root.path("data");
    }

    // ------------------------------------------------------------------ local WeChat stub

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            synchronized (LOCK) {
                handleLocked(exchange);
            }
        } catch (Exception ex) {
            respond(exchange, 500, Map.of("errcode", 99999, "errmsg", "stub error: " + ex));
        } finally {
            exchange.close();
        }
    }

    private static void handleLocked(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        if (!"POST".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, error(43002, "require POST"));
            return;
        }
        byte[] raw = exchange.getRequestBody().readAllBytes();
        JsonNode body = raw.length == 0 ? MAPPER.nullNode() : MAPPER.readTree(raw);
        CALLS.add(new Call(path, query, body));
        if ("/cgi-bin/stable_token".equals(path)) {
            String token = "CATALOG_TOKEN_" + (++tokenSeq);
            respond(exchange, 200, Map.of("access_token", token, "expires_in", 7200));
            return;
        }
        if (query == null || !query.contains("access_token=CATALOG_TOKEN_")) {
            respond(exchange, 200, error(40014, "invalid access_token"));
            return;
        }
        switch (path) {
            case "/shop/ec/category/all" -> respond(exchange, 200, categoryAll());
            case "/shop/ec/category/getcategoryproductrule" -> respond(exchange, 200, categoryRule());
            case "/channels/ec/merchant/getfreighttemplatelist" -> respond(exchange, 200, Map.of(
                    "errcode", 0, "errmsg", "ok", "template_id_list", List.of("1061", "2008")));
            case "/channels/ec/merchant/getfreighttemplatedetail" -> {
                String id = body.path("template_id").asText();
                respond(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                        "freight_template", Map.of("template_id", id, "name", "默认运费模板")));
            }
            case "/channels/ec/merchant/address/list" -> respond(exchange, 200, Map.of(
                    "errcode", 0, "errmsg", "ok", "address_id_list", List.of("222333")));
            case "/channels/ec/merchant/address/get" -> respond(exchange, 200, address());
            case "/channels/ec/product/list/get" -> respond(exchange, 200, Map.of(
                    "errcode", 0, "errmsg", "ok", "product_ids", List.of("3000001", "3000002")));
            case "/channels/ec/product/get" -> {
                String id = body.path("product_id").asText();
                String description = "3000001".equals(id) ? "支持七天无理由退换货" : "拆封后不支持无理由退换货";
                respond(exchange, 200, Map.of("errcode", 0, "errmsg", "ok",
                        "product", Map.of("product_id", id, "aftersale_desc", description)));
            }
            default -> respond(exchange, 404, error(99998, "unexpected path " + path));
        }
    }

    private static Map<String, Object> categoryAll() {
        List<Map<String, Object>> cats = new ArrayList<>();
        cats.add(Map.of("cat_id", "10089", "name", "服饰", "f_cat_id", "0", "level", 1, "leaf", false));
        cats.add(Map.of("cat_id", "10123", "name", "男装", "f_cat_id", "10089", "level", 2, "leaf", false));
        cats.add(Map.of("cat_id", "101234", "name", "卫衣", "f_cat_id", "10123", "level", 3, "leaf", true));
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Map<String, Object> cat : cats) entries.add(Map.of("cat", cat));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("errcode", 0);
        response.put("errmsg", "ok");
        response.put("cats_v2", List.of(Map.of("cat_and_qua", entries)));
        return response;
    }

    private static Map<String, Object> categoryRule() {
        List<Map<String, Object>> product = new ArrayList<>();
        product.add(attr("材质", "select_one", "棉;涤纶", "主要面料", true, Map.of("rule_type", 1, "or_combinators", List.of())));
        product.add(attr("适用场景", "select_many", "日常;运动", "", true, Map.of("rule_type", 2, "or_combinators", List.of())));
        List<Map<String, Object>> conditions = new ArrayList<>();
        conditions.add(Map.of("check_field", 1, "oper_type", 1, "keywords", List.of("材质")));
        conditions.add(Map.of("check_field", 2, "oper_type", 2, "keywords", List.of("棉")));
        Map<String, Object> conditional = new LinkedHashMap<>();
        conditional.put("rule_type", 3);
        conditional.put("or_combinators", List.of(Map.of("and_combinators", List.of(Map.of(
                "combine_type", 1, "text_conditions", conditions)))));
        product.add(attr("领型", "string", "", "", false, conditional));
        product.add(attr("克重", "integer_unit", "克;千克", "含单位", true, Map.of("rule_type", 2, "or_combinators", List.of())));

        List<Map<String, Object>> sale = new ArrayList<>();
        sale.add(attr("尺码", "select_one", "M;L;XL", "", false, Map.of("rule_type", 1, "or_combinators", List.of())));

        List<Map<String, Object>> extra = new ArrayList<>();
        extra.add(Map.of("extra_service_name", "seven_day_return", "extra_service_type", "select_one",
                "extra_service_value", "0;1;2"));
        extra.add(Map.of("extra_service_name", "weight", "extra_service_type", "integer", "extra_service_value", ""));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("errcode", 0);
        response.put("errmsg", "ok");
        response.put("info", Map.of("cat_id", "101234", "name", "卫衣"));
        response.put("product_attr_list", product);
        response.put("sale_attr_list", sale);
        response.put("extra_service_list", extra);
        return response;
    }

    private static Map<String, Object> attr(String name, String type, String value, String hint,
                                            boolean appendAllowed, Map<String, Object> requiredRule) {
        Map<String, Object> attr = new LinkedHashMap<>();
        attr.put("name", name);
        attr.put("type", type);
        attr.put("type_v2", type);
        attr.put("value", value);
        attr.put("hint", hint);
        attr.put("append_allowed", appendAllowed);
        attr.put("required_rule", requiredRule);
        return attr;
    }

    private static Map<String, Object> address() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("user_name", "张三");
        info.put("tel_number", "18600000000");
        info.put("province_name", "广东省");
        info.put("city_name", "广州市");
        info.put("county_name", "天河区");
        info.put("detail_info", "体育西路 1 号");
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("name", "退货仓");
        detail.put("address_info", info);
        return Map.of("errcode", 0, "errmsg", "ok", "address_detail", detail);
    }

    private static Map<String, Object> error(int code, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("errcode", code);
        result.put("errmsg", message);
        return result;
    }

    private static void respond(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(value);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private record Call(String path, String query, JsonNode body) {
    }
}
