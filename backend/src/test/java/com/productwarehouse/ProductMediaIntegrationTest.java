package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 商品信息增强（上架名称/数量、库存代码、宣传视频、平台规格）、媒体上传、
 * AI 演示生成与热门同类商品采集的接口集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductMediaIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void productStoresWarehouseAndListingInformationPerPlatform() throws Exception {
        String token = login("leader");
        String suffix = Long.toString(System.nanoTime(), 36).toUpperCase();
        Map<String, Object> payload = validProductPayload(suffix);

        String createdBody = mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.title").value("仓库-" + suffix))
                .andExpect(jsonPath("$.data.listingTitle").value("上架-" + suffix + " · 秋冬热销"))
                .andExpect(jsonPath("$.data.listingQuantity").value(150))
                .andExpect(jsonPath("$.data.stockCode").value("JS-TEST-" + suffix))
                .andExpect(jsonPath("$.data.stockQuantity").value(50))
                .andExpect(jsonPath("$.data.promoVideoUrl").value("/api/media/demo/video"))
                .andExpect(jsonPath("$.data.images.length()").value(2))
                .andExpect(jsonPath("$.data.platformSpecs.DOUYIN[0].name").value("颜色分类"))
                .andExpect(jsonPath("$.data.platformSpecs.DOUYIN[1].name").value("尺码"))
                .andExpect(jsonPath("$.data.platformSpecs.WECHAT[0].values[1]").value("灰色"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long productId = objectMapper.readTree(createdBody).path("data").path("id").asLong();

        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.listingTitle").value("上架-" + suffix + " · 秋冬热销"))
                .andExpect(jsonPath("$.data.stockCode").value("JS-TEST-" + suffix))
                .andExpect(jsonPath("$.data.promoVideoUrl").value("/api/media/demo/video"));

        // 仓库列表也带出上架名称、上架数量、库存代码与库存总数。
        mockMvc.perform(get("/api/products").param("keyword", "上架-" + suffix)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].listingTitle").value("上架-" + suffix + " · 秋冬热销"))
                .andExpect(jsonPath("$.data.items[0].listingQuantity").value(150))
                .andExpect(jsonPath("$.data.items[0].stockCode").value("JS-TEST-" + suffix))
                .andExpect(jsonPath("$.data.items[0].stockQuantity").value(50));

        // 修改上架名称、数量与平台规格。
        Map<String, Object> update = new LinkedHashMap<>(payload);
        update.put("listingTitle", "上架改名-" + suffix);
        update.put("listingQuantity", 210);
        update.put("platformSpecs", Map.of(
                "DOUYIN", List.of(Map.of("name", "颜色分类", "values", List.of("经典黑", "奶油白", "雾霾蓝"))),
                "KUAISHOU", List.of(Map.of("name", "规格", "values", List.of("标准款", "升级款")))));
        mockMvc.perform(put("/api/products/" + productId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.listingTitle").value("上架改名-" + suffix))
                .andExpect(jsonPath("$.data.listingQuantity").value(210))
                .andExpect(jsonPath("$.data.platformSpecs.DOUYIN[0].values.length()").value(3))
                .andExpect(jsonPath("$.data.platformSpecs.WECHAT").doesNotExist());

        // 校验：缺上架名称、缺上架数量、非法平台 key。
        Map<String, Object> missingListingTitle = new LinkedHashMap<>(payload);
        missingListingTitle.remove("listingTitle");
        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingListingTitle)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("上架名称不能为空")));

        Map<String, Object> missingQuantity = new LinkedHashMap<>(payload);
        missingQuantity.remove("listingQuantity");
        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingQuantity)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("上架数量不能为空")));

        Map<String, Object> unsupportedPlatform = new LinkedHashMap<>(payload);
        unsupportedPlatform.put("platformSpecs", Map.of(
                "TAOBAO", List.of(Map.of("name", "颜色", "values", List.of("红色")))));
        mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unsupportedPlatform)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("不支持的平台规格")));
    }

    @Test
    void uploadsImagesAndVideosAndServesThemPubliclyForImgTags() throws Exception {
        String token = login("leader");
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        MockMultipartFile image = new MockMultipartFile("file", "主图.png", "image/png", png);
        String uploadBody = mockMvc.perform(multipart("/api/media/upload").file(image)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mediaType").value("IMAGE"))
                .andExpect(jsonPath("$.data.originalName").value("主图.png"))
                .andExpect(jsonPath("$.data.contentType").value("image/png"))
                .andExpect(jsonPath("$.data.url", containsString("/api/media/files/")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String imageUrl = objectMapper.readTree(uploadBody).path("data").path("url").asText();
        assertThat(imageUrl).endsWith(".png");
        mockMvc.perform(get(imageUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(png));

        byte[] webm = new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 9, 8, 7, 6};
        MockMultipartFile video = new MockMultipartFile("file", "promo.webm", "video/webm", webm);
        String videoBody = mockMvc.perform(multipart("/api/media/upload").file(video)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mediaType").value("VIDEO"))
                .andExpect(jsonPath("$.data.contentType").value("video/webm"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String videoUrl = objectMapper.readTree(videoBody).path("data").path("url").asText();
        mockMvc.perform(get(videoUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType("video/webm")))
                .andExpect(content().bytes(webm));

        MockMultipartFile executable = new MockMultipartFile("file", "payload.exe",
                "application/octet-stream", new byte[]{1, 2, 3});
        mockMvc.perform(multipart("/api/media/upload").file(executable)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("仅支持")));

        // 伪造类型：声明成图片的 .png 但 Content-Type 为 application/pdf → 400。
        MockMultipartFile disguised = new MockMultipartFile("file", "fake.png", "application/pdf", png);
        mockMvc.perform(multipart("/api/media/upload").file(disguised)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("文件类型与扩展名不匹配")));

        // 更细的伪造：同样是 image/*，但 SVG 声明不能伪装成带 PNG 魔数的 PNG 上传。
        MockMultipartFile svgClaim = new MockMultipartFile("file", "vector.png", "image/svg+xml", png);
        mockMvc.perform(multipart("/api/media/upload").file(svgClaim)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("文件类型与扩展名不匹配")));

        // 浏览器有时会附带 MIME 参数；匹配规范类型后，真实图片仍可正常上传。
        MockMultipartFile parameterizedPng = new MockMultipartFile("file", "带参数.png",
                "IMAGE/PNG; charset=binary", png);
        mockMvc.perform(multipart("/api/media/upload").file(parameterizedPng)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contentType").value("image/png"));

        // 伪造内容：扩展名与声明类型都伪装成 .png，但文件头不是 PNG → 400。
        MockMultipartFile fakeContent = new MockMultipartFile("file", "fake-content.png", "image/png",
                "this-is-not-a-real-png".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/media/upload").file(fakeContent)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("文件内容与扩展名不匹配")));

        mockMvc.perform(multipart("/api/media/upload").file(image))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aiMediaGeneratesDemoPosterAndReturnsBundledVideo() throws Exception {
        String token = login("leader");
        String body = mockMvc.perform(post("/api/media/ai/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"IMAGE\",\"prompt\":\"秋季加绒卫衣 暖色影棚主图\",\"style\":\"简约高级\",\"aspectRatio\":\"1:1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("IMAGE"))
                .andExpect(jsonPath("$.data.provider").value("DEMO"))
                .andExpect(jsonPath("$.data.aspectRatio").value("1:1"))
                .andExpect(jsonPath("$.data.url", containsString("/api/media/files/")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String imageUrl = objectMapper.readTree(body).path("data").path("url").asText();
        assertThat(imageUrl).endsWith(".svg");
        String imageBody = mockMvc.perform(get(imageUrl))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("image/svg+xml")))
                .andExpect(content().string(containsString("AI VISUAL STUDIO")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(imageBody).contains("秋季加绒卫衣");

        mockMvc.perform(post("/api/media/ai/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"VIDEO\",\"prompt\":\"卫衣上身展示短视频\",\"aspectRatio\":\"16:9\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("VIDEO"))
                .andExpect(jsonPath("$.data.provider").value("DEMO"))
                .andExpect(jsonPath("$.data.url").value("/api/media/demo/video"));

        byte[] demoVideo = mockMvc.perform(get("/api/media/demo/video"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("video/webm")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(demoVideo.length).isGreaterThan(100_000);

        mockMvc.perform(post("/api/media/ai/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"IMAGE\",\"prompt\":\"测试\",\"aspectRatio\":\"2:1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("画面比例仅支持")));
        mockMvc.perform(post("/api/media/ai/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"IMAGE\",\"prompt\":\"未登录\"}"))
                .andExpect(status().isUnauthorized());
    }

    private Map<String, Object> validProductPayload(String suffix) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "仓库-" + suffix);
        payload.put("listingTitle", "上架-" + suffix + " · 秋冬热销");
        payload.put("listingQuantity", 150);
        payload.put("subtitle", "副标题");
        payload.put("categoryName", "服饰");
        payload.put("brand", "测试品牌");
        payload.put("description", "富媒体商品测试描述");
        payload.put("stockCode", "JS-TEST-" + suffix);
        payload.put("mainImageUrl", "/api/media/demo/hoodie/main");
        payload.put("promoVideoUrl", "/api/media/demo/video");
        payload.put("images", List.of("/api/media/demo/hoodie/1", "/api/media/demo/hoodie/2"));
        payload.put("attributes", Map.of("材质", "棉"));
        payload.put("platformSpecs", Map.of(
                "DOUYIN", List.of(
                        Map.of("name", "颜色分类", "values", List.of("黑色", "灰色")),
                        Map.of("name", "尺码", "values", List.of("L", "XL"))),
                "WECHAT", List.of(
                        Map.of("name", "颜色", "values", List.of("黑色", "灰色")))));
        payload.put("status", "READY");
        payload.put("skus", List.of(
                Map.of("skuCode", "SKU-" + suffix + "-A", "name", "黑色 / L",
                        "price", new BigDecimal("129.90"), "stock", 30, "attributes", Map.of("颜色", "黑色")),
                Map.of("skuCode", "SKU-" + suffix + "-B", "name", "灰色 / XL",
                        "price", new BigDecimal("139.90"), "stock", 20, "attributes", Map.of("颜色", "灰色"))));
        return payload;
    }

    private String login(String username) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Admin@123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).path("data").path("accessToken").asText();
    }
}
