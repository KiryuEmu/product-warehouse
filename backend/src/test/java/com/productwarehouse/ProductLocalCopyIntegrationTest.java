package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A product received through distribution can be copied into the recipient's own local
 * DRAFT and edited freely. The source product, its distribution grant and its operational
 * state stay untouched; the copy starts with no listings, tasks or sync jobs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductLocalCopyIntegrationTest {

    private static final String PASSWORD = "Admin@123456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void distributedProductCanBeCopiedLocally_thenEditedWithoutChangingSource() throws Exception {
        String base = uniqueBase();
        String leaderToken = login("leader");
        String adminToken = login("admin");
        String memberToken = login("member");
        long memberId = me(memberToken).path("id").asLong();
        long memberOrgId = me(memberToken).path("orgId").asLong();
        String sourceTitle = "本地副本源商品-" + base;

        JsonNode created = data(mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(productPayload(base, sourceTitle, new BigDecimal("99.50")))))
                .andExpect(status().isOk()));
        long sourceId = created.path("id").asLong();

        // Official-account content is copied, but private upload caches ("_"-prefixed) stay
        // with the source row. Update the fixture directly to avoid any remote sync call.
        Map<String, Object> wechatInfo = new LinkedHashMap<>();
        wechatInfo.put("title", "微信可见标题");
        wechatInfo.put("_uploadCache", "只属于原商品");
        jdbcTemplate.update("update product set wechat_info = CAST(? AS JSON) where id = ?",
                objectMapper.writeValueAsString(wechatInfo), sourceId);

        JsonNode distributed = data(mockMvc.perform(post("/api/distributions")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productIds", List.of(sourceId),
                                "recipientIds", List.of(memberId), "note", "复制本地验收"))))
                .andExpect(status().isOk()));
        assertThat(distributed.path("created").size()).isEqualTo(1);

        JsonNode sourceForLeaderBefore = product(sourceId, leaderToken);
        JsonNode sourceForMemberBefore = product(sourceId, memberToken);
        assertThat(sourceForLeaderBefore.path("manageable").asBoolean()).isTrue();
        assertThat(sourceForLeaderBefore.path("wechatInfo").path("title").asText()).isEqualTo("微信可见标题");
        assertThat(sourceForLeaderBefore.path("wechatInfo").has("_uploadCache")).isFalse();
        assertThat(sourceForMemberBefore.path("manageable").asBoolean()).isFalse();
        assertThat(sourceForMemberBefore.path("distributed").asBoolean()).isTrue();
        assertThat(sourceForMemberBefore.path("distributedByName").asText()).isEqualTo("一组组长");

        // The recipient copies the distributed product into their own workspace.
        JsonNode copy = data(mockMvc.perform(post("/api/products/" + sourceId + "/copy-local")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0)));
        long copyId = copy.path("id").asLong();
        assertThat(copyId).isPositive().isNotEqualTo(sourceId);
        assertThat(copy.path("productNo").asText())
                .startsWith("P").isNotEqualTo(sourceForLeaderBefore.path("productNo").asText());
        assertThat(copy.path("ownerId").asLong()).isEqualTo(memberId);
        assertThat(copy.path("ownerName").asText()).isEqualTo("一组组员");
        assertThat(copy.path("orgId").asLong()).isEqualTo(memberOrgId);
        assertThat(copy.path("status").asText()).isEqualTo("DRAFT");
        assertThat(copy.path("manageable").asBoolean()).isTrue();
        assertThat(copy.path("distributed").asBoolean()).isFalse();
        assertThat(copy.path("distributedByName").isNull()).isTrue();

        // Everything the editor renders is copied by value.
        for (String field : List.of("title", "listingTitle", "listingQuantity", "subtitle",
                "categoryName", "brand", "description", "stockCode", "mainImageUrl",
                "promoVideoUrl", "images", "attributes", "platformSpecs", "listingPlatform",
                "sourcePlatform", "sourceProductId", "wechatInfo")) {
            assertThat(copy.path(field)).as("copied field %s", field)
                    .isEqualTo(sourceForLeaderBefore.path(field));
        }
        assertThat(copy.path("skus").size()).isEqualTo(sourceForLeaderBefore.path("skus").size());
        for (int index = 0; index < copy.path("skus").size(); index++) {
            JsonNode sourceSku = sourceForLeaderBefore.path("skus").get(index);
            JsonNode copySku = copy.path("skus").get(index);
            assertThat(copySku.path("id").asLong()).isNotEqualTo(sourceSku.path("id").asLong());
            for (String field : List.of("skuCode", "name", "price", "stock", "attributes")) {
                assertThat(copySku.path(field)).as("copied SKU field %s", field)
                        .isEqualTo(sourceSku.path(field));
            }
        }
        String storedCopyWechat = jdbcTemplate.queryForObject(
                "select CAST(wechat_info AS CHAR) from product where id = ?", String.class, copyId);
        assertThat(storedCopyWechat).contains("微信可见标题").doesNotContain("_uploadCache");

        // Operational state is deliberately not cloned to the local draft.
        assertThat(count("publish_task", copyId)).isZero();
        assertThat(count("product_listing", copyId)).isZero();
        assertThat(count("wechat_sync_job", copyId)).isZero();
        assertThat(count("product_distribution", copyId)).isZero();

        // Source row and its grant remain unchanged.
        JsonNode sourceForLeaderAfterCopy = product(sourceId, leaderToken);
        assertThat(sourceForLeaderAfterCopy.path("version").asLong())
                .isEqualTo(sourceForLeaderBefore.path("version").asLong());
        assertThat(sourceForLeaderAfterCopy.path("title").asText()).isEqualTo(sourceTitle);
        assertThat(sourceForLeaderAfterCopy.path("skus").get(0).path("price").decimalValue())
                .isEqualByComparingTo(new BigDecimal("99.50"));
        JsonNode sourceForMemberAfterCopy = product(sourceId, memberToken);
        assertThat(sourceForMemberAfterCopy.path("manageable").asBoolean()).isFalse();
        assertThat(sourceForMemberAfterCopy.path("distributed").asBoolean()).isTrue();
        assertThat(sourceForMemberAfterCopy.path("distributedByName").asText()).isEqualTo("一组组长");

        // The list shows both: the original still read-only, the copy owned by the member.
        JsonNode listed = data(mockMvc.perform(get("/api/products")
                        .param("keyword", "本地副本源商品-" + base)
                        .param("size", "100")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk()));
        JsonNode listedSource = findById(listed.path("items"), sourceId);
        JsonNode listedCopy = findById(listed.path("items"), copyId);
        assertThat(listedSource.path("distributed").asBoolean()).isTrue();
        assertThat(listedSource.path("manageable").asBoolean()).isFalse();
        assertThat(listedCopy.path("distributed").asBoolean()).isFalse();
        assertThat(listedCopy.path("manageable").asBoolean()).isTrue();
        assertThat(listedCopy.path("ownerName").asText()).isEqualTo("一组组员");
        assertThat(listedCopy.path("skuCount").asInt()).isEqualTo(2);
        assertThat(listedCopy.path("stockQuantity").asLong()).isEqualTo(11);
        assertThat(listedCopy.path("minPrice").decimalValue()).isEqualByComparingTo(new BigDecimal("99.50"));
        assertThat(listedCopy.path("maxPrice").decimalValue()).isEqualByComparingTo(new BigDecimal("109.50"));

        // The recipient can now edit their own copy via the ordinary product update path.
        String editedTitle = sourceTitle + "-本地已改";
        JsonNode edited = data(mockMvc.perform(put("/api/products/" + copyId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(productPayload(base, editedTitle, new BigDecimal("88.80")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(true))
                .andExpect(jsonPath("$.data.ownerId").value(memberId)));
        assertThat(edited.path("title").asText()).isEqualTo(editedTitle);
        assertThat(edited.path("status").asText()).isEqualTo("READY");
        assertThat(edited.path("skus").get(0).path("price").decimalValue())
                .isEqualByComparingTo(new BigDecimal("88.80"));

        JsonNode sourceForLeaderAfterEdit = product(sourceId, leaderToken);
        assertThat(sourceForLeaderAfterEdit.path("title").asText()).isEqualTo(sourceTitle);
        assertThat(sourceForLeaderAfterEdit.path("version").asLong())
                .isEqualTo(sourceForLeaderBefore.path("version").asLong());
        assertThat(sourceForLeaderAfterEdit.path("skus").get(0).path("price").decimalValue())
                .isEqualByComparingTo(new BigDecimal("99.50"));
        assertThat(product(sourceId, memberToken).path("distributed").asBoolean()).isTrue();
        assertThat(product(copyId, memberToken).path("title").asText()).isEqualTo(editedTitle);
        mockMvc.perform(get("/api/products/" + copyId).header("Authorization", "Bearer " + login("member2")))
                .andExpect(status().isNotFound());

        // MEMBER has product:write/product:publish but deliberately no product:delete.
        // Cleanup uses ADMIN, who can delete both the copy and the original.
        mockMvc.perform(delete("/api/products/" + copyId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/products/" + copyId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/products/" + copyId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/products/" + sourceId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void copyLocalRequiresVisibilityWritePermissionAndNonArchivedSource() throws Exception {
        String base = uniqueBase();
        String leaderToken = login("leader");
        String adminToken = login("admin");
        String memberToken = login("member");
        String member2Token = login("member2");
        long memberId = me(memberToken).path("id").asLong();
        String sourceTitle = "归档复制源商品-" + base;

        JsonNode created = data(mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(productPayload(base, sourceTitle, new BigDecimal("20.00")))))
                .andExpect(status().isOk()));
        long sourceId = created.path("id").asLong();
        mockMvc.perform(post("/api/distributions")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productIds", List.of(sourceId), "recipientIds", List.of(memberId)))))
                .andExpect(status().isOk());

        // Unauthenticated, out-of-scope and unknown products never create a copy.
        mockMvc.perform(post("/api/products/" + sourceId + "/copy-local"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/products/" + sourceId + "/copy-local")
                        .header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("商品不存在或无权访问"));
        mockMvc.perform(post("/api/products/999999999/copy-local")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from product where owner_id = ? and title = ?",
                Long.class, memberId, sourceTitle)).isZero();

        // A distributed archive is still not a source for a new local product.
        Map<String, Object> archiveRequest = productPayload(base, sourceTitle, new BigDecimal("20.00"));
        archiveRequest.put("status", "ARCHIVED");
        mockMvc.perform(put("/api/products/" + sourceId)
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(archiveRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ARCHIVED"));
        mockMvc.perform(post("/api/products/" + sourceId + "/copy-local")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("已归档商品不能复制为本地商品"));
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from product where owner_id = ? and title = ?",
                Long.class, memberId, sourceTitle)).isZero();
        mockMvc.perform(delete("/api/products/" + sourceId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- helpers

    private String uniqueBase() {
        return Long.toString(System.currentTimeMillis(), 36) + UUID.randomUUID().toString().substring(0, 6);
    }

    private Map<String, Object> productPayload(String key, String title, BigDecimal price) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("listingTitle", "上架-" + title);
        payload.put("listingQuantity", 37);
        payload.put("subtitle", "副标题-" + key);
        payload.put("categoryName", "验收分类-" + key);
        payload.put("brand", "验收品牌-" + key);
        payload.put("description", "商品描述内容 " + key + " 换行\n第二行");
        payload.put("stockCode", "STOCK-" + key);
        payload.put("mainImageUrl", "/api/goods/files/" + key + "/main-01.jpg");
        payload.put("promoVideoUrl", "/api/goods/files/" + key + "/video-01.mp4");
        payload.put("images", List.of(
                "/api/goods/files/" + key + "/main-02.jpg",
                "/api/goods/files/" + key + "/detail-01.jpg",
                "/api/goods/files/" + key + "/detail-02.jpg"));
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("材质", "纯棉");
        attributes.put("平台店铺ID", "2122877456");
        attributes.put("媒体来源", "本地副本测试");
        payload.put("attributes", attributes);
        Map<String, List<Map<String, Object>>> specs = new LinkedHashMap<>();
        specs.put("DOUYIN", List.of(Map.of("name", "颜色分类", "values", List.of("红色", "蓝色"))));
        specs.put("WECHAT", List.of(Map.of("name", "尺码", "values", List.of("S", "M", "L"))));
        payload.put("platformSpecs", specs);
        payload.put("status", "READY");
        payload.put("listingPlatform", "DOUYIN");
        payload.put("sourcePlatform", "KUAISHOU");
        payload.put("sourceProductId", "KS-" + key);
        Map<String, Object> sku1 = new LinkedHashMap<>();
        sku1.put("skuCode", "SKU-" + key + "-A");
        sku1.put("name", "红色-S");
        sku1.put("price", price);
        sku1.put("stock", 3);
        sku1.put("attributes", Map.of("颜色", "红色", "尺码", "S"));
        Map<String, Object> sku2 = new LinkedHashMap<>();
        sku2.put("skuCode", "SKU-" + key + "-B");
        sku2.put("name", "蓝色-M");
        sku2.put("price", price.add(new BigDecimal("10.00")));
        sku2.put("stock", 8);
        sku2.put("attributes", Map.of("颜色", "蓝色", "尺码", "M"));
        List<Map<String, Object>> skus = new ArrayList<>();
        skus.add(sku1);
        skus.add(sku2);
        payload.put("skus", skus);
        return payload;
    }

    private long count(String table, long productId) {
        return jdbcTemplate.queryForObject(
                "select count(*) from " + table + " where product_id = ?", Long.class, productId);
    }

    private JsonNode findById(JsonNode items, long id) {
        for (JsonNode item : items) {
            if (item.path("id").asLong() == id) {
                return item;
            }
        }
        throw new AssertionError("商品不在列表中: " + id);
    }

    private JsonNode product(long id, String token) throws Exception {
        return data(mockMvc.perform(get("/api/products/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()));
    }

    private String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        String token = data(result).path("accessToken").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    private JsonNode me(String token) throws Exception {
        return data(mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()));
    }

    private JsonNode data(ResultActions result) throws Exception {
        return data(result.andReturn());
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
