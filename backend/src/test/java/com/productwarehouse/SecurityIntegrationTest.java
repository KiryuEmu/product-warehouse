package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level checks: authentication, method-level permissions, validation envelope
 * and row-level data scope for the demo accounts (PostgreSQL + Flyway).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTest {

    private static final String PASSWORD = "Admin@123456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void loginReturnsJwtAndProfile_andBadCredentialsAreRejected() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("admin", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.user.username").value("admin"))
                .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"))
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        String token = data.path("accessToken").asText();
        assertThat(token).isNotBlank();
        assertThat(data.path("expiresIn").asLong()).isGreaterThan(0);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.dataScopes[0]").value("ALL"))
                .andExpect(jsonPath("$.data.orgName").value("总部"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("admin", "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    void protectedEndpointsRequireValidToken() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/api/products").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
        // API documentation is not an anonymous resource. It stays available to an authenticated operator.
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().isUnauthorized());
        String admin = loginToken("admin");
        mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists());
    }

    @Test
    void productAndShopVisibilityFollowReportingHierarchyAndDistribution() throws Exception {
        String admin = loginToken("admin");
        String supervisor = loginToken("supervisor");
        String leader = loginToken("leader");
        String leader2 = loginToken("leader2");
        String member = loginToken("member");
        String member2 = loginToken("member2");

        // admin: all seeded products
        assertThat(productTitles(admin))
                .contains("秋季加绒卫衣", "便携保温杯 500ml", "桌面暖手宝");
        // supervisor (电商事业部 subtree): admin sees all, supervisor sees both groups
        assertThat(productTitles(supervisor))
                .contains("秋季加绒卫衣", "便携保温杯 500ml", "桌面暖手宝");
        // team lead of 一组: own product plus products of their member, but not the other team
        assertThat(productTitles(leader))
                .contains("秋季加绒卫衣", "便携保温杯 500ml")
                .doesNotContain("桌面暖手宝");
        // 二组组长 only manages 二组组员's product
        assertThat(productTitles(leader2))
                .contains("桌面暖手宝")
                .doesNotContain("秋季加绒卫衣", "便携保温杯 500ml");
        // member sees their own product AND the hoodie distributed by their team lead
        assertThat(productTitles(member))
                .contains("便携保温杯 500ml", "秋季加绒卫衣")
                .doesNotContain("桌面暖手宝");
        assertThat(productTitles(member2))
                .contains("桌面暖手宝")
                .doesNotContain("秋季加绒卫衣", "便携保温杯 500ml");

        long memberId = me(member).path("id").asLong();
        for (JsonNode product : items(admin, "/api/products")) {
            if ("便携保温杯 500ml".equals(product.path("title").asText())) {
                long ownProductId = product.path("id").asLong();
                mockMvc.perform(get("/api/products/" + ownProductId)
                                .header("Authorization", "Bearer " + member))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.manageable").value(true))
                        .andExpect(jsonPath("$.data.distributed").value(false));
            }
            if ("秋季加绒卫衣".equals(product.path("title").asText())) {
                long assignedProductId = product.path("id").asLong();
                mockMvc.perform(get("/api/products/" + assignedProductId)
                                .header("Authorization", "Bearer " + member))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.manageable").value(false))
                        .andExpect(jsonPath("$.data.distributed").value(true))
                        .andExpect(jsonPath("$.data.distributedByName").value("一组组长"));
                // the recipient may not edit or delete a distributed product
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .put("/api/products/" + assignedProductId)
                                .header("Authorization", "Bearer " + member)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"越权修改\",\"listingTitle\":\"越权修改上架\",\"listingQuantity\":10,\"skus\":[{\"skuCode\":\"X\",\"name\":\"X\",\"price\":1,\"stock\":1}]}"))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.message").value("上级下发的商品仅可查看和发布/下架，不能编辑或删除"));
                // member2 is outside the distributor's reporting line and must not see it
                mockMvc.perform(get("/api/products/" + assignedProductId)
                                .header("Authorization", "Bearer " + member2))
                        .andExpect(status().isNotFound());
            }
            if ("桌面暖手宝".equals(product.path("title").asText())) {
                long foreignProductId = product.path("id").asLong();
                mockMvc.perform(get("/api/products/" + foreignProductId)
                                .header("Authorization", "Bearer " + member))
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.message").value("商品不存在或无权访问"));
                mockMvc.perform(get("/api/products/" + foreignProductId)
                                .header("Authorization", "Bearer " + leader))
                        .andExpect(status().isNotFound());
            }
        }
        assertThat(memberId).isPositive();
        assertThat(me(member).path("roles").toString()).contains("MEMBER");
        assertThat(me(leader2).path("roles").toString()).contains("TEAM_LEAD");

        // shops: same scoping rules
        Set<String> adminShops = shopPlatformIds(admin);
        assertThat(adminShops).contains("DY-TEST-001", "WX-TEST-001", "KS-TEST-001", "DY-TEST-002");
        assertThat(shopPlatformIds(supervisor)).contains("DY-TEST-001", "WX-TEST-001", "KS-TEST-001", "DY-TEST-002");
        Set<String> leaderShops = shopPlatformIds(leader);
        assertThat(leaderShops).contains("DY-TEST-001", "WX-TEST-001", "DY-TEST-002")
                .doesNotContain("KS-TEST-001");
        assertThat(shopPlatformIds(member)).contains("DY-TEST-002")
                .doesNotContain("DY-TEST-001", "WX-TEST-001", "KS-TEST-001");
        assertThat(shopPlatformIds(member2)).contains("KS-TEST-001")
                .doesNotContain("DY-TEST-001", "WX-TEST-001", "DY-TEST-002");
    }

    @Test
    void permissionsAndValidationAreEnforced() throws Exception {
        String leader = loginToken("leader");
        String member = loginToken("member");

        // member lacks shop:write
        mockMvc.perform(post("/api/shops")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"无权创建的店铺\",\"platform\":\"DOUYIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));

        // member lacks task:retry (but can create publish tasks on own products)
        mockMvc.perform(post("/api/tasks/999999/retry")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());

        // validation: blank title + empty SKU list
        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + leader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  \",\"skus\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // malformed enum in query is a bad request, not a 500
        mockMvc.perform(get("/api/products?status=NOT_A_STATUS")
                        .header("Authorization", "Bearer " + leader))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void metadataEndpointsRespondForAuthenticatedUsers() throws Exception {
        String leader = loginToken("leader");
        mockMvc.perform(get("/api/platforms").header("Authorization", "Bearer " + leader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
        mockMvc.perform(get("/api/orgs/tree").header("Authorization", "Bearer " + leader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("总部"));
        mockMvc.perform(get("/api/dashboard/overview").header("Authorization", "Bearer " + leader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productCount").isNumber())
                .andExpect(jsonPath("$.data.shopCount").isNumber());
        mockMvc.perform(get("/api/dashboard/overview").header("Authorization", "Bearer " + leader))
                .andExpect(status().isOk());
    }

    private String loginToken(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(username, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("accessToken").asText();
    }

    private JsonNode me(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String loginBody(String username, String password) throws Exception {
        Map<String, String> body = new HashMap<>();
        body.put("username", username);
        body.put("password", password);
        return objectMapper.writeValueAsString(body);
    }

    private JsonNode items(String token, String url) throws Exception {
        MvcResult result = mockMvc.perform(get(url + "?size=100&page=0")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("items");
    }

    private Set<String> productTitles(String token) throws Exception {
        Set<String> titles = new HashSet<>();
        for (JsonNode item : items(token, "/api/products")) {
            titles.add(item.path("title").asText());
        }
        return titles;
    }

    private Set<String> shopPlatformIds(String token) throws Exception {
        Set<String> ids = new HashSet<>();
        for (JsonNode item : items(token, "/api/shops")) {
            ids.add(item.path("platformShopId").asText());
        }
        return ids;
    }
}
