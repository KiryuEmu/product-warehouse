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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase-2 business rules: strictly tiered account creation (no self-registration),
 * reporting-line data scope, cascade disable / guarded enable, and product distribution.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HierarchyDistributionIntegrationTest {

    private static final String DEMO_PASSWORD = "Admin@123456";
    private static final String NEW_PASSWORD = "Create@2026x";
    private static final AtomicInteger COUNTER = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void accountsAreCreatedOnlyByTheirImmediateSuperior_andNeverBySelfRegistration() throws Exception {
        String base = uniqueBase();
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        long adminId = me(adminToken).path("id").asLong();

        // there is no public registration endpoint
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "self" + base, "password", NEW_PASSWORD))))
                .andExpect(status().isUnauthorized());

        // a member has no authority to create accounts
        String memberToken = loginToken("member", DEMO_PASSWORD);
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(accountBody("x" + base, "非法创建", NEW_PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));

        // admin -> supervisor (role is derived by the server, parent is always the caller)
        String supervisorUsername = "sup" + base;
        createAccount(adminToken, accountBody(supervisorUsername, "测试主管", NEW_PASSWORD))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("SUPERVISOR"))
                .andExpect(jsonPath("$.data.parentId").value(adminId))
                .andExpect(jsonPath("$.data.orgId").value(me(adminToken).path("orgId").asLong()));
        JsonNode supervisorData = findUserByUsername(adminToken, supervisorUsername);
        assertThat(supervisorData.path("parentId").asLong()).isEqualTo(adminId);
        assertThat(supervisorData.path("roles").size()).isEqualTo(1);
        assertThat(supervisorData.path("roles").get(0).asText()).isEqualTo("SUPERVISOR");
        String supervisorToken = loginToken(supervisorUsername, NEW_PASSWORD);

        // a forged "role" field is ignored: a supervisor can only create a team lead
        String teamLeadUsername = "tl" + base;
        Map<String, Object> forgedBody = accountBody(teamLeadUsername, "测试组长", NEW_PASSWORD);
        forgedBody.put("role", "ADMIN");
        MvcResult leadResult = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(forgedBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("TEAM_LEAD"))
                .andExpect(jsonPath("$.data.parentId").value(supervisorData.path("id").asLong()))
                .andReturn();
        JsonNode teamLead = data(leadResult);
        String teamLeadToken = loginToken(teamLeadUsername, NEW_PASSWORD);

        // weak initial password is rejected with a readable validation message
        MvcResult weak = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + teamLeadToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(accountBody("weak" + base, "弱密码成员", "12345678"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andReturn();
        assertThat(weak.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("初始密码需为 8-64 位");

        // team lead -> member
        String memberUsername = "mb" + base;
        JsonNode createdMember = data(mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + teamLeadToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(accountBody(memberUsername, "测试组员", NEW_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("MEMBER"))
                .andExpect(jsonPath("$.data.parentId").value(teamLead.path("id").asLong()))
                .andReturn());
        long memberId = createdMember.path("id").asLong();
        String newMemberToken = loginToken(memberUsername, NEW_PASSWORD);
        assertThat(me(newMemberToken).path("username").asText()).isEqualTo(memberUsername);

        // newly created member cannot create accounts either
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + newMemberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(accountBody("down" + base, "越级创建", NEW_PASSWORD))))
                .andExpect(status().isForbidden());
        // and cannot create a shop (existing RBAC rule still applies)
        mockMvc.perform(post("/api/shops")
                        .header("Authorization", "Bearer " + newMemberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"无店铺权限\",\"platform\":\"DOUYIN\"}"))
                .andExpect(status().isForbidden());

        // duplicate username is rejected
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(accountBody(supervisorUsername, "重复账号", NEW_PASSWORD))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("用户名已存在"));

        // account lists follow the reporting line
        assertThat(usernames(adminToken))
                .contains("admin", supervisorUsername, teamLeadUsername, memberUsername);
        assertThat(usernames(supervisorToken))
                .containsExactlyInAnyOrder(supervisorUsername, teamLeadUsername, memberUsername);
        assertThat(usernames(teamLeadToken))
                .containsExactlyInAnyOrder(teamLeadUsername, memberUsername);
        // members do not see the personnel directory at all (no user:read)
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + newMemberToken))
                .andExpect(status().isForbidden());
        assertThat(memberId).isPositive();
    }

    @Test
    void disableCascadesToSubordinates_andEnableRequiresActiveAncestors() throws Exception {
        String base = uniqueBase();
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        String supervisorUsername = "s" + base;
        long supervisorId = createSimpleAccount(adminToken, supervisorUsername, "停用测试主管").path("id").asLong();
        String supervisorToken = loginToken(supervisorUsername, NEW_PASSWORD);
        String teamLeadUsername = "t" + base;
        long teamLeadId = createSimpleAccount(supervisorToken, teamLeadUsername, "停用测试组长").path("id").asLong();
        String teamLeadToken = loginToken(teamLeadUsername, NEW_PASSWORD);
        String memberUsername = "m" + base;
        long memberId = createSimpleAccount(teamLeadToken, memberUsername, "停用测试组员").path("id").asLong();
        String memberToken = loginToken(memberUsername, NEW_PASSWORD);

        // lower roles cannot change status
        mockMvc.perform(patch("/api/users/" + teamLeadId + "/status")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());

        // cannot change own status
        mockMvc.perform(patch("/api/users/" + teamLeadId + "/status")
                        .header("Authorization", "Bearer " + teamLeadToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("不能修改自己的账号状态"));

        // admin account can never be disabled by a subordinate
        mockMvc.perform(patch("/api/users/1/status")
                        .header("Authorization", "Bearer " + teamLeadToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("管理员账号不可停用"));

        // a member outside the reporting line is invisible (404, not 403)
        long seededMember2Id = me(loginToken("member2", DEMO_PASSWORD)).path("id").asLong();
        mockMvc.perform(patch("/api/users/" + seededMember2Id + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("成员不存在或无权管理"));

        // disable the team lead: the member is cascaded to DISABLED as well
        mockMvc.perform(patch("/api/users/" + teamLeadId + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + teamLeadToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(memberUsername, NEW_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("账号已停用"));

        // enabling a subordinate while their superior is disabled is rejected
        mockMvc.perform(patch("/api/users/" + memberId + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("上级账号已停用，请先启用上级账号"));

        // re-enable top-down: lead first, then member
        mockMvc.perform(patch("/api/users/" + teamLeadId + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        String reenabledLeadToken = loginToken(teamLeadUsername, NEW_PASSWORD);
        assertThat(me(reenabledLeadToken).path("username").asText()).isEqualTo(teamLeadUsername);
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + teamLeadToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + reenabledLeadToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(memberUsername, NEW_PASSWORD)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/users/" + memberId + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        String reenabledMemberToken = loginToken(memberUsername, NEW_PASSWORD);
        assertThat(reenabledMemberToken).isNotBlank();
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + reenabledMemberToken))
                .andExpect(status().isOk());

        // supervisors cannot disable themselves either
        mockMvc.perform(patch("/api/users/" + supervisorId + "/status")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("不能修改自己的账号状态"));

        // admin can manage every non-admin account
        String disposableUsername = "d" + base;
        long disposableId = createSimpleAccount(adminToken, disposableUsername, "管理员可停用账号").path("id").asLong();
        mockMvc.perform(patch("/api/users/" + disposableId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(disposableUsername, NEW_PASSWORD)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/users/" + disposableId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        assertThat(loginToken(disposableUsername, NEW_PASSWORD)).isNotBlank();
    }

    @Test
    void superiorDistributesProductsDownline_andRecipientCanViewAndPublishButNotEdit() throws Exception {
        String base = uniqueBase();
        String adminToken = loginToken("admin", DEMO_PASSWORD);
        String supervisorToken = loginToken("supervisor", DEMO_PASSWORD);
        String leaderToken = loginToken("leader", DEMO_PASSWORD);
        String memberToken = loginToken("member", DEMO_PASSWORD);
        String member2Token = loginToken("member2", DEMO_PASSWORD);
        long leaderId = me(leaderToken).path("id").asLong();
        long memberId = me(memberToken).path("id").asLong();
        long member2Id = me(member2Token).path("id").asLong();
        long adminId = me(adminToken).path("id").asLong();

        String title = "下发验收商品-" + base;
        long productId = createProduct(leaderToken, title);

        Map<String, Object> request = new HashMap<>();
        request.put("productIds", List.of(productId));
        request.put("recipientIds", List.of(memberId, member2Id, adminId, leaderId));
        request.put("note", "请在本店上架");
        JsonNode batch = data(mockMvc.perform(post("/api/distributions")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn());
        assertThat(batch.path("created").size()).isEqualTo(1);
        JsonNode created = batch.path("created").get(0);
        assertThat(created.path("productId").asLong()).isEqualTo(productId);
        assertThat(created.path("fromUserId").asLong()).isEqualTo(leaderId);
        assertThat(created.path("toUserId").asLong()).isEqualTo(memberId);
        assertThat(created.path("fromUserName").asText()).isEqualTo("一组组长");
        assertThat(created.path("toUserName").asText()).isEqualTo("一组组员");
        assertThat(created.path("productTitle").asText()).isEqualTo(title);
        assertThat(created.path("note").asText()).isEqualTo("请在本店上架");
        assertThat(created.path("id").asLong()).isPositive();
        assertThat(batch.path("skipped").size()).isEqualTo(3);
        for (JsonNode skipped : batch.path("skipped")) {
            assertThat(skipped.path("reason").asText()).isEqualTo("成员不存在或不在您的下辖范围内");
        }

        // sending the same product to the same member again is skipped, not duplicated
        request.put("recipientIds", List.of(memberId));
        JsonNode duplicate = data(mockMvc.perform(post("/api/distributions")
                        .header("Authorization", "Bearer " + leaderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(duplicate.path("created").size()).isZero();
        assertThat(duplicate.path("skipped").size()).isEqualTo(1);
        assertThat(duplicate.path("skipped").get(0).path("reason").asText()).isEqualTo("该商品已下发给此成员");

        // members have no distribution permission at all
        mockMvc.perform(post("/api/distributions")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productIds", List.of(productId), "recipientIds", List.of(member2Id)))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("没有权限执行此操作"));

        // recipient sees the product with distribution flags; others outside the line do not
        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(false))
                .andExpect(jsonPath("$.data.distributed").value(true))
                .andExpect(jsonPath("$.data.distributedByName").value("一组组长"));
        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + leaderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manageable").value(true))
                .andExpect(jsonPath("$.data.distributed").value(false));
        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("商品不存在或无权访问"));
        assertThat(productTitles(memberToken)).contains(title);
        assertThat(productTitles(member2Token)).doesNotContain(title);
        assertThat(productTitles(supervisorToken)).contains(title);
        assertThat(productTitles(adminToken)).contains(title);
        assertThat(productTitles(leaderToken)).contains(title);

        // recipient cannot edit or delete; distributor can
        Map<String, Object> edit = new HashMap<>();
        edit.put("title", "越权编辑-" + base);
        edit.put("listingTitle", "越权编辑上架-" + base);
        edit.put("listingQuantity", 50);
        edit.put("skus", List.of(sku(base)));
        mockMvc.perform(put("/api/products/" + productId)
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(edit)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("上级下发的商品仅可查看和发布/下架，不能编辑或删除"));

        // recipient can still publish the distributed product to their own shop
        long ownShopId = items(memberToken, "/api/shops").get(0).path("id").asLong();
        mockMvc.perform(post("/api/tasks/publish")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("productId", productId, "shopIds", List.of(ownShopId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created.length()").value(1))
                .andExpect(jsonPath("$.data.created[0].productId").value(productId))
                .andExpect(jsonPath("$.data.created[0].shopId").value(ownShopId))
                .andExpect(jsonPath("$.data.created[0].status").value("PENDING"));

        // members have no personnel directory; the superior sees the full downline
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());
        assertThat(usernames(leaderToken)).contains("leader", "member");
        assertThat(usernames(supervisorToken)).contains("supervisor", "leader", "member", "member2");
    }

    // ---------------------------------------------------------------- helpers

    private String uniqueBase() {
        return Long.toString(System.currentTimeMillis(), 36) + COUNTER.incrementAndGet();
    }

    private Map<String, Object> accountBody(String username, String displayName, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("displayName", displayName);
        body.put("password", password);
        return body;
    }

    private org.springframework.test.web.servlet.ResultActions createAccount(String token, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isOk());
    }

    private JsonNode createSimpleAccount(String actorToken, String username, String displayName) throws Exception {
        return data(createAccount(actorToken, accountBody(username, displayName, NEW_PASSWORD)).andReturn());
    }

    private JsonNode findUserByUsername(String token, String username) throws Exception {
        for (JsonNode user : userList(token)) {
            if (username.equals(user.path("username").asText())) {
                return user;
            }
        }
        throw new AssertionError("user not found in list: " + username);
    }

    private List<String> usernames(String token) throws Exception {
        List<String> result = new ArrayList<>();
        for (JsonNode user : userList(token)) {
            result.add(user.path("username").asText());
        }
        return result;
    }

    private List<JsonNode> userList(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        List<JsonNode> users = new ArrayList<>();
        for (JsonNode user : data(result)) {
            users.add(user);
        }
        return users;
    }

    private Map<String, Object> sku(String base) {
        Map<String, Object> sku = new HashMap<>();
        sku.put("skuCode", "SKU-" + base);
        sku.put("name", "默认规格");
        sku.put("price", new BigDecimal("99.00"));
        sku.put("stock", 10);
        return sku;
    }

    private long createProduct(String token, String title) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("title", title);
        payload.put("listingTitle", "上架-" + title);
        payload.put("listingQuantity", 100);
        payload.put("categoryName", "验收分类");
        payload.put("listingPlatform", "DOUYIN");
        payload.put("skus", List.of(sku(title)));
        JsonNode product = data(mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn());
        assertThat(product.path("productNo").asText()).startsWith("P");
        return product.path("id").asLong();
    }

    private String loginToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(username, password)))
                .andExpect(status().isOk())
                .andReturn();
        String token = data(result).path("accessToken").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    private String loginBody(String username, String password) throws Exception {
        return json(Map.of("username", username, "password", password));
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

    private Set<String> productTitles(String token) throws Exception {
        Set<String> titles = new HashSet<>();
        for (JsonNode item : items(token, "/api/products")) {
            titles.add(item.path("title").asText());
        }
        return titles;
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
