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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 上架平台是独立的入库/发布意图，既不能从采集来源推断，也不能在旧客户端请求里强制要求。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductListingPlatformIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void listingPlatformIsPersistedListedAndRequiredOnlyForPublish() throws Exception {
        String token = loginToken();
        String suffix = Long.toString(System.nanoTime(), 36);
        long productId = -1;
        try {
            Map<String, Object> payload = payload("上架平台验收-" + suffix);
            // 模拟旧客户端或“仅在库管理”：不提交 listingPlatform，也完全没有 sourcePlatform。
            MvcResult created = postJson("/api/products", payload);
            assertThat(created.getResponse().getStatus()).isEqualTo(200);
            JsonNode detail = data(created);
            productId = detail.path("id").asLong();
            assertThat(productId).isPositive();
            assertThat(detail.path("listingPlatform").isNull()).isTrue();
            assertThat(detail.path("sourcePlatform").isNull()).isTrue();

            mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.listingPlatform").doesNotExist());
            JsonNode listed = data(mockMvc.perform(get("/api/products")
                            .param("keyword", "上架平台验收-" + suffix)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn()).path("items");
            assertThat(listed.size()).isEqualTo(1);
            assertThat(listed.get(0).path("listingPlatform").isNull()).isTrue();

            mockMvc.perform(post("/api/tasks/publish")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("productId", productId,
                                    "shopIds", List.of(999_999_999L)))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("商品尚未选择上架平台")));

            payload.put("listingPlatform", "WECHAT");
            payload.put("sourcePlatform", "DOUYIN"); // 仅记录采集来源，绝不作为发布目标
            MvcResult edited = putJson("/api/products/" + productId, payload);
            assertThat(edited.getResponse().getStatus()).isEqualTo(200);
            JsonNode editedDetail = data(edited);
            assertThat(editedDetail.path("listingPlatform").asText()).isEqualTo("WECHAT");
            assertThat(editedDetail.path("sourcePlatform").asText()).isEqualTo("DOUYIN");

            mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.listingPlatform").value("WECHAT"))
                    .andExpect(jsonPath("$.data.sourcePlatform").value("DOUYIN"));
            JsonNode listedAfterEdit = data(mockMvc.perform(get("/api/products")
                            .param("keyword", "上架平台验收-" + suffix)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn()).path("items");
            assertThat(listedAfterEdit.get(0).path("listingPlatform").asText()).isEqualTo("WECHAT");
        } finally {
            if (productId > 0) {
                mockMvc.perform(delete("/api/products/" + productId).header("Authorization", "Bearer " + token));
            }
        }
    }

    private String loginToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "admin", "password", "Admin@123456"))))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).path("accessToken").asText();
    }

    private Map<String, Object> payload(String title) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("listingTitle", "上架-" + title);
        payload.put("listingQuantity", 20);
        payload.put("status", "READY");
        payload.put("skus", new ArrayList<>(List.of(Map.of(
                "skuCode", "SKU-" + title, "name", "默认规格", "price", 19.90, "stock", 10))));
        return payload;
    }

    private MvcResult postJson(String path, Object body) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", "Bearer " + currentToken())
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body))).andReturn();
    }

    private MvcResult putJson(String path, Object body) throws Exception {
        return mockMvc.perform(put(path).header("Authorization", "Bearer " + currentToken())
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body))).andReturn();
    }

    private String token;

    private String currentToken() throws Exception {
        if (token == null) {
            token = loginToken();
        }
        return token;
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }
}
