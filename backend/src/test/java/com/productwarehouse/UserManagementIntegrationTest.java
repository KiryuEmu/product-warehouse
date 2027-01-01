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
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * v0.21.0 account lifecycle: edit display name, optional password reset, guarded delete.
 * The legacy test profile still seeds its six-account fixture for the older hierarchy tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserManagementIntegrationTest {

    private static final String LEGACY_PASSWORD = "Admin@123456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminCanEditSubordinateAndResetPassword_adminAndSelfStayProtected() throws Exception {
        String base = uniqueBase();
        String adminToken = login("admin", LEGACY_PASSWORD);
        long adminId = me(adminToken).path("id").asLong();
        String username = "ed" + base;
        JsonNode created = data(mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createBody(username, "待编辑成员", "InitPass@123"))))
                .andExpect(status().isOk()));
        long userId = created.path("id").asLong();
        assertThat(created.path("roles").get(0).asText()).isEqualTo("SUPERVISOR");
        assertThat(created.path("parentId").asLong()).isEqualTo(adminId);

        // Rename without a password field keeps the old password working.
        mockMvc.perform(put("/api/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "已修改姓名"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("已修改姓名"))
                .andExpect(jsonPath("$.data.username").value(username));
        String oldToken = login(username, "InitPass@123");
        assertThat(oldToken).isNotBlank();
        assertThat(me(oldToken).path("displayName").asText()).isEqualTo("已修改姓名");

        // Resetting the password invalidates the old credential immediately.
        mockMvc.perform(put("/api/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "重命名并重置", "password", "NewPass@456"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("重命名并重置"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(loginBody(username, "InitPass@123"))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        String newToken = login(username, "NewPass@456");
        assertThat(me(newToken).path("displayName").asText()).isEqualTo("重命名并重置");
        assertThat(userIds(adminToken)).contains(userId);

        // Weak reset passwords are still rejected by the normal account password policy.
        mockMvc.perform(put("/api/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "不应生效", "password", "123456"))))
                .andExpect(status().isBadRequest());

        // Admin/self protection.
        mockMvc.perform(put("/api/users/" + adminId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "不能改管理员"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("不能修改当前登录账号"));
        mockMvc.perform(delete("/api/users/" + adminId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("不能删除当前登录账号"));
        String supervisorToken = login("supervisor", LEGACY_PASSWORD);
        mockMvc.perform(put("/api/users/" + adminId)
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "不能改管理员"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("管理员账号受保护，不能修改或删除"));

        // A MEMBER lacks user:manage entirely.
        String memberToken = login("member", LEGACY_PASSWORD);
        mockMvc.perform(put("/api/users/" + userId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("displayName", "越权"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/users/" + userId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        // Cleanup: the edited supervisor has no children/assets and can be removed.
        mockMvc.perform(delete("/api/users/" + userId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        assertThat(userIds(adminToken)).doesNotContain(userId);
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(loginBody(username, "NewPass@456"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteRefusesChildrenAndOwnedProducts_thenSucceedsAfterTheyAreResolved() throws Exception {
        String base = uniqueBase();
        String adminToken = login("admin", LEGACY_PASSWORD);
        String supervisorUsername = "dlg" + base;
        JsonNode supervisor = data(mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createBody(supervisorUsername, "删除保护主管", "InitPass@123"))))
                .andExpect(status().isOk()));
        long supervisorId = supervisor.path("id").asLong();
        String supervisorToken = login(supervisorUsername, "InitPass@123");

        String leadUsername = "dtl" + base;
        JsonNode lead = data(mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createBody(leadUsername, "删除保护组长", "InitPass@123"))))
                .andExpect(status().isOk()));
        long leadId = lead.path("id").asLong();

        mockMvc.perform(delete("/api/users/" + supervisorId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("下级账号")));
        mockMvc.perform(delete("/api/users/" + leadId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/users/" + supervisorId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        assertThat(userIds(adminToken)).doesNotContain(supervisorId, leadId);

        // A second supervisor owns one product: account deletion must refuse and keep data.
        String ownerUsername = "own" + base;
        JsonNode owner = data(mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createBody(ownerUsername, "有商品的主管", "InitPass@123"))))
                .andExpect(status().isOk()));
        long ownerId = owner.path("id").asLong();
        String ownerToken = login(ownerUsername, "InitPass@123");
        Map<String, Object> productPayload = new HashMap<>();
        productPayload.put("title", "删除账号保护商品-" + base);
        productPayload.put("listingTitle", "删除账号保护商品-" + base);
        productPayload.put("listingQuantity", 1);
        productPayload.put("skus", List.of(Map.of(
                "skuCode", "UMP-" + base, "name", "默认", "price", 9.90, "stock", 1)));
        long productId = data(mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(productPayload)))
                .andExpect(status().isOk())).path("id").asLong();

        mockMvc.perform(delete("/api/users/" + ownerId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("个商品")));
        assertThat(userIds(adminToken)).contains(ownerId);
        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());

        // ADMIN is in the ALL scope and can resolve the owned product, then delete the account.
        mockMvc.perform(delete("/api/products/" + productId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/users/" + ownerId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        assertThat(userIds(adminToken)).doesNotContain(ownerId);
    }

    // ---------------------------------------------------------------- helpers

    private String uniqueBase() {
        return Long.toString(System.currentTimeMillis(), 36) + UUID.randomUUID().toString().substring(0, 4);
    }

    private Map<String, Object> createBody(String username, String displayName, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("displayName", displayName);
        body.put("password", password);
        return body;
    }

    private Map<String, Object> loginBody(String username, String password) {
        return Map.of("username", username, "password", password);
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(loginBody(username, password))))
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

    private List<Long> userIds(String adminToken) throws Exception {
        JsonNode list = data(mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()));
        java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
        for (JsonNode node : list) {
            ids.add(node.path("id").asLong());
        }
        return ids;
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
