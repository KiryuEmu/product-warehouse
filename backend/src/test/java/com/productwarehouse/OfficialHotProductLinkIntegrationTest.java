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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract for the official mall entrances and link resolver. Tests that
 * would require reaching real marketplaces are replaced by deterministic parser
 * unit tests; here we verify auth, validation and fail-closed domain guards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OfficialHotProductLinkIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void portalsReturnOnlyTheThreeOfficialMallHomePages() throws Exception {
        String token = loginAsLeader();
        mockMvc.perform(get("/api/hot-products/portals").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].platform").value("DOUYIN"))
                .andExpect(jsonPath("$.data[0].title").value("抖音商城"))
                .andExpect(jsonPath("$.data[0].homeUrl").value("https://www.douyin.com/"))
                .andExpect(jsonPath("$.data[1].platform").value("WECHAT"))
                .andExpect(jsonPath("$.data[1].platformLabel").value("微信小店"))
                .andExpect(jsonPath("$.data[1].homeUrl").value("https://store.weixin.qq.com/shop"))
                .andExpect(jsonPath("$.data[2].platform").value("KUAISHOU"))
                .andExpect(jsonPath("$.data[2].homeUrl").value("https://www.kwaixiaodian.com/"))
                .andExpect(jsonPath("$.data[2].description").isNotEmpty());
    }

    @Test
    void hotProductEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/hot-products/portals"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"https://www.douyin.com/\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resolveLinkValidatesBlankAndNonOfficialInputsBeforeAnyFetch() throws Exception {
        String token = loginAsLeader();
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"没有链接的关键词\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("未找到网页链接")));
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/product/1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("官方")));
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://douyin.com.evil.example/product\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("官方")));
        mockMvc.perform(post("/api/hot-products/resolve-link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://user:secret@store.weixin.qq.com/shop/a/x\"}"))
                .andExpect(status().isBadRequest());
    }

    private String loginAsLeader() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "leader", "password", "Admin@123456"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        String token = body.path("data").path("accessToken").asText();
        assertThat(token).isNotBlank();
        return token;
    }
}
