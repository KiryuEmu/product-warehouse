package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase-5: shops can be distributed downline following the same recipient visibility rules as products.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ShopDistributionIntegrationTest {

    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final AtomicInteger COUNTER = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void superiorBindsShopToDownline_recipientCanViewAndPublishButCannotEdit() throws Exception {
        String base = uniqueBase();
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        String ownerToken = loginToken("supervisor", DEMO_PASSWORD);
        String memberToken = loginToken("member", DEMO_PASSWORD);
        String member2Token = loginToken("member2", DEMO_PASSWORD);
        long ownerId = me(ownerToken).path("id").asLong();
        long memberId = me(memberToken).path("id").asLong();
        long member2Id = me(member2Token).path("id").asLong();
        long adminId = me(adminToken).path("id").asLong();
        long leaderId = me(loginToken("leader", DEMO_PASSWORD)).path("id").asLong();

        String shopName = "下发验收店铺-" + base;
        JsonNode createdShop = data(mockMvc.perform(post("/api/shops")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", shopName, "platform", "DOUYIN",
                                "platformShopId", "QA-SHOP-" + base, "remark", "shop distribution test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(true))
                .andExpect(jsonPath("$.data.distributed").value(false))
                .andReturn());
        long shopId = createdShop.path("id").asLong();
        assertThat(shopId).isPositive();

        // Members have no distribution permission.
        mockMvc.perform(post("/api/shop-distributions")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("shopIds", List.of(shopId), "recipientIds", List.of(member2Id)))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));

        Map<String, Object> request = new HashMap<>();
        request.put("shopIds", List.of(shopId));
        request.put("recipientIds", List.of(memberId, adminId, ownerId));
        request.put("note", "请用该店铺上架商品");
        JsonNode batch = data(mockMvc.perform(post("/api/shop-distributions")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn());
        assertThat(batch.path("created").size()).isEqualTo(1);
        JsonNode created = batch.path("created").get(0);
        assertThat(created.path("shopId").asLong()).isEqualTo(shopId);
        assertThat(created.path("shopName").asText()).isEqualTo(shopName);
        assertThat(created.path("fromUserId").asLong()).isEqualTo(ownerId);
        assertThat(created.path("toUserId").asLong()).isEqualTo(memberId);
        assertThat(created.path("fromUserName").asText()).isEqualTo("运营主管");
        assertThat(created.path("toUserName").asText()).isEqualTo("一组组员");
        assertThat(created.path("note").asText()).isEqualTo("请用该店铺上架商品");
        assertThat(created.path("id").asLong()).isPositive();
        assertThat(batch.path("skipped").size()).isEqualTo(2);
        for (JsonNode skipped : batch.path("skipped")) {
            assertThat(skipped.path("reason").asText()).isEqualTo("成员不存在或不在您的下辖范围内");
        }

        // Repeating the same binding is skipped, not duplicated.
        request.put("recipientIds", List.of(memberId));
        JsonNode duplicate = data(mockMvc.perform(post("/api/shop-distributions")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(duplicate.path("created").size()).isZero();
        assertThat(duplicate.path("skipped").size()).isEqualTo(1);
        assertThat(duplicate.path("skipped").get(0).path("reason").asText()).isEqualTo("该店铺已下发给此成员");

        // A recipient who already manages a shop through the reporting line is skipped too:
        // the seeded member-owned shop DY-TEST-002 is already directly manageable by team lead.
        Long memberOwnedShopId = null;
        for (JsonNode shop : items(ownerToken, "/api/shops")) {
            if ("DY-TEST-002".equals(shop.path("platformShopId").asText())) {
                memberOwnedShopId = shop.path("id").asLong();
            }
        }
        assertThat(memberOwnedShopId).isNotNull();
        JsonNode skippedDirect = data(mockMvc.perform(post("/api/shop-distributions")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("shopIds", List.of(memberOwnedShopId),
                                "recipientIds", List.of(leaderId)))))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(skippedDirect.path("created").size()).isZero();
        assertThat(skippedDirect.path("skipped").size()).isEqualTo(1);
        assertThat(skippedDirect.path("skipped").get(0).path("reason").asText()).isEqualTo("成员已可直接管理该店铺");

        // Recipient sees the binding flags; an unrelated member does not see the shop at all.
        mockMvc.perform(get("/api/shops/" + shopId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(shopName))
                .andExpect(jsonPath("$.data.manageable").value(false))
                .andExpect(jsonPath("$.data.distributed").value(true))
                .andExpect(jsonPath("$.data.distributedByName").value("运营主管"));
        mockMvc.perform(get("/api/shops/" + shopId).header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("店铺不存在或无权访问"));
        assertThat(shopIds(memberToken)).contains(shopId);
        assertThat(shopIds(member2Token)).doesNotContain(shopId);
        // The owner (and ancestors) keep direct management rights.
        mockMvc.perform(get("/api/shops/" + shopId).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(true))
                .andExpect(jsonPath("$.data.distributed").value(false));

        // A bound recipient can read it and target it with a publish task, but cannot edit/delete.
        mockMvc.perform(put("/api/shops/" + shopId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "越权改店-" + base, "platform", "DOUYIN"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));
        mockMvc.perform(delete("/api/shops/" + shopId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));

        // Even a role that normally has shop:write must not rewrite a shop bound from above.
        JsonNode adminShop = data(mockMvc.perform(post("/api/shops")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "管理员下发店铺-" + base, "platform", "WECHAT",
                                "platformShopId", "QA-ADMIN-SHOP-" + base))))
                .andExpect(status().isOk())
                .andReturn());
        long adminShopId = adminShop.path("id").asLong();
        mockMvc.perform(post("/api/shop-distributions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("shopIds", List.of(adminShopId), "recipientIds", List.of(ownerId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created.length()").value(1))
                .andExpect(jsonPath("$.data.created[0].toUserId").value(ownerId));
        mockMvc.perform(get("/api/shops/" + adminShopId).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(false))
                .andExpect(jsonPath("$.data.distributed").value(true))
                .andExpect(jsonPath("$.data.distributedByName").value("系统管理员"));
        mockMvc.perform(put("/api/shops/" + adminShopId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "越权改店-" + base, "platform", "WECHAT"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除"));

        JsonNode memberProducts = items(memberToken, "/api/products");
        Long publishableId = null;
        for (JsonNode product : memberProducts) {
            if ("READY".equals(product.path("status").asText())) {
                publishableId = product.path("id").asLong();
                break;
            }
        }
        assertThat(publishableId).as("a READY product visible to member").isNotNull();
        // Shared integration databases already contain demo rows from before listing_platform
        // existed. Choose an explicit platform for this fixture instead of inferring one in production.
        jdbcTemplate.update("update product set listing_platform = 'DOUYIN' where id = ?", publishableId);
        mockMvc.perform(post("/api/tasks/publish")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productId", publishableId, "shopIds", List.of(shopId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created.length()").value(1))
                .andExpect(jsonPath("$.data.created[0].shopId").value(shopId))
                .andExpect(jsonPath("$.data.created[0].status").value("PENDING"));

        // A partial update by the owner must not change the binding into ownership.
        mockMvc.perform(put("/api/shops/" + shopId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", shopName + "-改", "platform", "DOUYIN",
                                "platformShopId", "QA-SHOP-" + base, "remark", "updated by owner"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(true));
        mockMvc.perform(get("/api/shops/" + shopId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(false))
                .andExpect(jsonPath("$.data.distributed").value(true));
    }
    // ---------------------------------------------------------------- helpers

    private String uniqueBase() {
        return Long.toString(System.currentTimeMillis(), 36) + COUNTER.incrementAndGet();
    }

    private String loginToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        String token = data(result).path("accessToken").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    private JsonNode me(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return data(result);
    }

    private JsonNode items(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url + "?size=100&page=0")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).path("items");
    }

    private Set<Long> shopIds(String token) throws Exception {
        Set<Long> ids = new HashSet<>();
        for (JsonNode item : items(token, "/api/shops")) {
            ids.add(item.path("id").asLong());
        }
        return ids;
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
