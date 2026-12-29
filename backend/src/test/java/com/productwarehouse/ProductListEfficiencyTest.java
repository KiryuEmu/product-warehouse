package com.productwarehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.common.model.PlatformType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Observability harness for the hot product-list path. It seeds realistic, deliberately
 * heavy rows in the isolated test database, prints Hibernate work counters for each
 * request and removes only the rows it created. Assertions target the summary projection,
 * never a wall-clock time (shared CI hosts make timing assertions flaky).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductListEfficiencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private jakarta.persistence.EntityManagerFactory entityManagerFactory;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void productListUsesSummaryProjectionAndBoundedLookups() throws Exception {
        String token = loginToken();
        long adminId = jdbcTemplate.queryForObject(
                "select id from sys_user where username = 'admin'", Long.class);
        long orgId = jdbcTemplate.queryForObject(
                "select org_id from sys_user where id = ?", Long.class, adminId);
        String base = Long.toString(System.currentTimeMillis(), 36);
        String marker = "PERF-" + base;
        List<Long> created = new ArrayList<>();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        try {
            tx.executeWithoutResult(status -> {
                for (int index = 0; index < 60; index++) {
                    Product product = heavyProduct(marker, index, adminId, orgId);
                    entityManager.persist(product);
                    created.add(product.getId());
                }
                entityManager.flush();
                entityManager.clear();
            });

            // Warm up MVC / JSON / query compilation once before measuring.
            mockMvc.perform(get("/api/products").param("page", "0").param("size", "50")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());

            Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
            boolean previous = stats.isStatisticsEnabled();
            stats.setStatisticsEnabled(true);
            try {
                for (int round = 0; round < 3; round++) {
                    stats.clear();
                    long started = System.nanoTime();
                    MvcResult result = mockMvc.perform(get("/api/products")
                                    .param("page", "0").param("size", "50")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andReturn();
                    long elapsedMicros = (System.nanoTime() - started) / 1_000;
                    String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
                    JsonNode items = objectMapper.readTree(body).path("data").path("items");
                    JsonNode first = items.get(0);
                    System.out.printf(
                            "PRODUCT_LIST_BENCH round=%d elapsedMs=%.1f responseBytes=%d "
                                    + "statements=%d queryExecutions=%d entitiesLoaded=%d "
                                    + "collectionsLoaded=%d collectionFetches=%d maxQueryMs=%d "
                                    + "items=%d firstSkuCount=%d%n",
                            round, elapsedMicros / 1000.0, body.getBytes(StandardCharsets.UTF_8).length,
                            stats.getPrepareStatementCount(), stats.getQueryExecutionCount(),
                            stats.getEntityLoadCount(), stats.getCollectionLoadCount(),
                            stats.getCollectionFetchCount(), stats.getQueryExecutionMaxTime(),
                            items.size(), first.path("skuCount").asInt());
                    assertThat(items.size()).isEqualTo(50);
                    // The newest page is entirely our heavy fixture (ids are ascending).
                    assertThat(items.get(0).path("title").asText()).startsWith(marker);
                    assertThat(items.get(0).path("skuCount").asInt()).isEqualTo(20);
                    assertThat(items.get(0).path("stockQuantity").asLong()).isEqualTo(2000);
                    assertThat(items.get(0).path("minPrice").decimalValue())
                            .isEqualByComparingTo(new BigDecimal("10.00"));
                    assertThat(items.get(0).path("maxPrice").decimalValue())
                            .isEqualByComparingTo(new BigDecimal("10.95"));
                    // Guards the summary projection: the 50 heavy rows contain 1,000 SKUs and
                    // large JSON/TEXT fields; loading them as managed entities would push
                    // entitiesLoaded past 1,000 again (baseline was 1,068 on this host).
                    assertThat(stats.getEntityLoadCount())
                            .as("summary projection must not hydrate Product/ProductSku entities")
                            .isLessThan(100);
                    assertThat(stats.getCollectionLoadCount())
                            .as("summary projection must not initialize each product's SKU collection")
                            .isLessThan(10);
                }
            } finally {
                stats.setStatisticsEnabled(previous);
            }
        } finally {
            for (Long id : created) {
                jdbcTemplate.update("delete from product_sku where product_id = ?", id);
                jdbcTemplate.update("delete from product where id = ?", id);
            }
        }
    }

    private Product heavyProduct(String marker, int index, long adminId, long orgId) {
        Product product = new Product();
        product.setProductNo(marker + "-" + index);
        product.setTitle(marker + " 重字段性能夹具 " + index);
        product.setListingTitle(marker + " 上架名称 " + index);
        product.setListingQuantity(100);
        product.setSubtitle("性能夹具副标题");
        product.setCategoryName("性能夹具分类");
        product.setBrand("性能夹具品牌");
        product.setDescription("重描述内容".repeat(1500));
        product.setStockCode("PERF-STOCK-" + index);
        product.setMainImageUrl("https://perf.invalid/main/" + index + ".jpg");
        product.setPromoVideoUrl("https://perf.invalid/video/" + index + ".mp4");
        List<String> images = new ArrayList<>();
        for (int image = 0; image < 20; image++) {
            images.add("https://perf.invalid/gallery/" + index + "/" + image + ".jpg?token=" + "a".repeat(180));
        }
        product.setImages(images);
        Map<String, Object> attributes = new LinkedHashMap<>();
        for (int attr = 0; attr < 60; attr++) {
            attributes.put("性能属性" + attr, "属性值".repeat(18) + attr);
        }
        product.setAttributes(attributes);
        Map<String, Object> wechat = new LinkedHashMap<>();
        for (int field = 0; field < 40; field++) {
            wechat.put("wechatField" + field, "微信字段".repeat(30) + field);
        }
        product.setWechatInfo(wechat);
        Map<String, List<PlatformSpecGroup>> specs = new LinkedHashMap<>();
        for (PlatformType type : List.of(PlatformType.DOUYIN, PlatformType.WECHAT, PlatformType.KUAISHOU)) {
            specs.put(type.name(), List.of(
                    new PlatformSpecGroup("颜色分类", List.of("红色", "蓝色", "绿色", "黄色", "紫色", "白色")),
                    new PlatformSpecGroup("尺码", List.of("S", "M", "L", "XL", "XXL"))));
        }
        product.setPlatformSpecs(specs);
        product.setStatus(ProductStatus.READY);
        product.setListingPlatform(PlatformType.DOUYIN);
        product.setSourcePlatform(PlatformType.DOUYIN);
        product.setSourceProductId("PERF-SOURCE-" + index);
        product.setOwnerId(adminId);
        product.setOrgId(orgId);
        List<ProductSku> skus = new ArrayList<>();
        for (int skuIndex = 0; skuIndex < 20; skuIndex++) {
            ProductSku sku = new ProductSku();
            sku.setProduct(product);
            sku.setSkuCode(String.format("PERF-%s-%02d-%02d", marker, index, skuIndex));
            sku.setName("性能规格 " + skuIndex);
            sku.setPrice(new BigDecimal("10.00").add(new BigDecimal(skuIndex).multiply(new BigDecimal("0.05"))));
            sku.setStock(100);
            Map<String, Object> skuAttributes = new HashMap<>();
            skuAttributes.put("性能规格属性", "规格值".repeat(20));
            sku.setAttributes(skuAttributes);
            skus.add(sku);
        }
        product.setSkus(skus);
        return product;
    }

    private String loginToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Admin@123456\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("accessToken").asText();
    }
}
