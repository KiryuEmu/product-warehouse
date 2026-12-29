package com.productwarehouse;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.identity.service.UserAccountService;
import com.productwarehouse.product.dto.ProductDetailResponse;
import com.productwarehouse.product.dto.ProductRequest;
import com.productwarehouse.product.dto.ProductSkuRequest;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.product.service.ProductService;
import com.productwarehouse.publish.dto.PublishTargetRequest;
import com.productwarehouse.publish.dto.SkippedTask;
import com.productwarehouse.publish.dto.TaskBatchResponse;
import com.productwarehouse.publish.dto.TaskResponse;
import com.productwarehouse.publish.entity.ListingStatus;
import com.productwarehouse.publish.entity.ProductListing;
import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.entity.TaskType;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.publish.service.PublishTaskProcessor;
import com.productwarehouse.publish.service.TaskService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.dto.ShopRequest;
import com.productwarehouse.shop.dto.ShopResponse;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.service.ShopService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Service-level flow tests against the real PostgreSQL test database.
 * The scheduled worker is disabled by the test profile, so each step is driven explicitly.
 */
@SpringBootTest
@ActiveProfiles("test")
class PublishFlowIntegrationTest {

    @Autowired
    private TaskService taskService;

    @Autowired
    private ProductService productService;

    @Autowired
    private ShopService shopService;

    @Autowired
    private PublishTaskProcessor processor;

    @Autowired
    private PublishTaskRepository taskRepository;

    @Autowired
    private ProductListingRepository listingRepository;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private AppProperties appProperties;

    @Test
    void publishIsIdempotentWhileActive_thenDelistUpdatesListing() {
        UserPrincipal leader = userAccountService.loadPrincipal("leader");
        List<ShopResponse> visibleShops = shopService.list(leader, null, null, null, 0, 100).items();
        ShopResponse douyin = visibleShops.stream()
                .filter(s -> "DY-TEST-001".equals(s.platformShopId())).findFirst().orElseThrow();
        ShopResponse wechat = visibleShops.stream()
                .filter(s -> "WX-TEST-001".equals(s.platformShopId())).findFirst().orElseThrow();
        ShopResponse otherOrg = visibleShops.stream()
                .filter(s -> "KS-TEST-001".equals(s.platformShopId())).findFirst().orElse(null);
        assertThat(otherOrg).isNull(); // leader's data scope excludes group 2

        ProductDetailResponse product = createProduct(leader, "流程测试-卫衣");
        PublishTargetRequest targets = new PublishTargetRequest(product.id(), List.of(douyin.id()));

        TaskBatchResponse first = taskService.createPublish(leader, targets);
        assertThat(first.created()).hasSize(1);
        assertThat(first.created().get(0).platform()).isEqualTo(PlatformType.DOUYIN);
        assertThat(first.skipped()).isEmpty();
        assertThat(first.created()).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo(TaskStatus.PENDING);
            assertThat(t.type()).isEqualTo(TaskType.PUBLISH);
            assertThat(t.platformProductId()).isNull();
            assertThat(t.nextRunAt()).isNotNull();
        });

        // A second click while the first tasks are still active must not create duplicates.
        TaskBatchResponse duplicate = taskService.createPublish(leader, targets);
        assertThat(duplicate.created()).isEmpty();
        assertThat(duplicate.skipped()).hasSize(1).allSatisfy(s -> {
            assertThat(s.reason()).contains("已有进行中的同类型任务");
            assertThat(s.existingTaskId()).isNotNull();
        });

        for (TaskResponse pending : first.created()) {
            processor.process(pending.id());
            PublishTask done = taskRepository.findById(pending.id()).orElseThrow();
            assertThat(done.getStatus()).isEqualTo(TaskStatus.SUCCESS);
            assertThat(done.getAttempts()).isEqualTo(1);
            assertThat(done.getStartedAt()).isNotNull();
            assertThat(done.getFinishedAt()).isNotNull();
            assertThat(done.getPlatformProductId()).startsWith("MOCK-" + done.getPlatform().name() + "-");
            assertThat(done.getResultMessage()).startsWith("模拟发布成功");
            assertThat(done.getPlatform()).isEqualTo(PlatformType.DOUYIN);
            assertThat(done.getResultMessage()).contains("已应用抖音小店规格：颜色分类、尺码");

            ProductListing listing = listingRepository.findByShopIdAndProductId(done.getShopId(), product.id()).orElseThrow();
            assertThat(listing.getStatus()).isEqualTo(ListingStatus.ON_SALE);
            assertThat(listing.getPlatformProductId()).isEqualTo(done.getPlatformProductId());
        }

        // Only FAILED tasks may be retried.
        Throwable retrySuccess = catchThrowable(() -> taskService.retry(first.created().get(0).id(), leader));
        assertThat(retrySuccess).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) retrySuccess).getStatus()).isEqualTo(HttpStatus.CONFLICT);

        // Delist only the douyin listing.
        TaskBatchResponse delist = taskService.createDelist(leader, new PublishTargetRequest(product.id(), List.of(douyin.id())));
        assertThat(delist.created()).hasSize(1);
        assertThat(delist.created().get(0).type()).isEqualTo(TaskType.DELIST);
        processor.process(delist.created().get(0).id());
        PublishTask delistDone = taskRepository.findById(delist.created().get(0).id()).orElseThrow();
        assertThat(delistDone.getStatus()).isEqualTo(TaskStatus.SUCCESS);
        assertThat(listingRepository.findByShopIdAndProductId(douyin.id(), product.id()).orElseThrow().getStatus())
                .isEqualTo(ListingStatus.OFF_SALE);
        // Delisting an already off-sale listing is skipped, not queued.
        TaskBatchResponse delistAgain = taskService.createDelist(leader, new PublishTargetRequest(product.id(), List.of(douyin.id())));
        assertThat(delistAgain.created()).isEmpty();
        assertThat(delistAgain.skipped()).extracting(SkippedTask::reason).containsExactly("商品未在该店铺上架");

        // A product with tasks can no longer be deleted.
        Throwable delete = catchThrowable(() -> productService.delete(product.id(), leader));
        assertThat(delete).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) delete).getMessage()).contains("不能删除");
    }

    @Test
    void warehouseDraftCanOmitListingPlatform_butPublishRequiresItAndOnlyTargetsThatPlatform() {
        UserPrincipal leader = userAccountService.loadPrincipal("leader");
        List<ShopResponse> visibleShops = shopService.list(leader, null, null, null, 0, 100).items();
        ShopResponse douyin = visibleShops.stream()
                .filter(s -> "DY-TEST-001".equals(s.platformShopId())).findFirst().orElseThrow();
        ShopResponse wechat = visibleShops.stream()
                .filter(s -> "WX-TEST-001".equals(s.platformShopId())).findFirst().orElseThrow();

        ProductDetailResponse unassigned = createProduct(leader, "流程测试-未选上架平台", null);
        assertThat(unassigned.listingPlatform()).isNull();
        assertThat(unassigned.sourcePlatform()).isNull();
        Throwable missingPlatform = catchThrowable(() -> taskService.createPublish(
                leader, new PublishTargetRequest(unassigned.id(), List.of(douyin.id()))));
        assertThat(missingPlatform).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) missingPlatform).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missingPlatform.getMessage()).contains("商品尚未选择上架平台");
        assertThat(taskRepository.findAll().stream()
                .filter(t -> t.getProductId().equals(unassigned.id()) && t.getType() == TaskType.PUBLISH))
                .isEmpty();

        ProductDetailResponse douyinProduct = createProduct(leader, "流程测试-仅抖音", PlatformType.DOUYIN);
        assertThat(douyinProduct.listingPlatform()).isEqualTo(PlatformType.DOUYIN);
        assertThat(douyinProduct.sourcePlatform()).isNull(); // 上架平台 ≠ 采集来源
        TaskBatchResponse mixed = taskService.createPublish(leader,
                new PublishTargetRequest(douyinProduct.id(), List.of(wechat.id(), douyin.id())));
        assertThat(mixed.created()).hasSize(1);
        assertThat(mixed.created().get(0).platform()).isEqualTo(PlatformType.DOUYIN);
        assertThat(mixed.created().get(0).shopId()).isEqualTo(douyin.id());
        assertThat(mixed.skipped()).hasSize(1);
        assertThat(mixed.skipped().get(0).shopId()).isEqualTo(wechat.id());
        assertThat(mixed.skipped().get(0).reason()).contains("上架平台不一致", "抖音小店", "微信小店");

        ProductDetailResponse wechatProduct = createProduct(leader, "流程测试-仅微信", PlatformType.WECHAT);
        TaskBatchResponse wxBatch = taskService.createPublish(leader,
                new PublishTargetRequest(wechatProduct.id(), List.of(wechat.id())));
        assertThat(wxBatch.created()).hasSize(1);
        assertThat(wxBatch.created().get(0).platform()).isEqualTo(PlatformType.WECHAT);
        processor.process(wxBatch.created().get(0).id());
        PublishTask wxDone = taskRepository.findById(wxBatch.created().get(0).id()).orElseThrow();
        assertThat(wxDone.getStatus()).isEqualTo(TaskStatus.SUCCESS);
        assertThat(wxDone.getResultMessage()).contains("已应用微信小店规格：颜色");
    }

    @Test
    void failedTaskRetriesWithBackoff_thenManualRetryRecovers() {
        UserPrincipal leader = userAccountService.loadPrincipal("leader");
        ShopResponse douyin = shopService.list(leader, null, null, null, 0, 100).items().stream()
                .filter(s -> "DY-TEST-001".equals(s.platformShopId())).findFirst().orElseThrow();
        ProductDetailResponse product = createProduct(leader, "流程测试-失败重试");
        boolean originalMock = appProperties.getPlatform().isMockEnabled();
        try {
            appProperties.getPlatform().setMockEnabled(false);
            TaskBatchResponse batch = taskService.createPublish(leader, new PublishTargetRequest(product.id(), List.of(douyin.id())));
            assertThat(batch.created()).hasSize(1);
            Long taskId = batch.created().get(0).id();

            // Three failing attempts: PENDING -> PENDING -> FAILED
            for (int attempt = 1; attempt <= 3; attempt++) {
                PublishTask before = taskRepository.findById(taskId).orElseThrow();
                before.setNextRunAt(Instant.now().minusSeconds(1));
                taskRepository.saveAndFlush(before);

                processor.process(taskId);

                PublishTask after = taskRepository.findById(taskId).orElseThrow();
                assertThat(after.getAttempts()).isEqualTo(attempt);
                assertThat(after.getResultMessage()).contains("开放平台 API 尚未接入");
                if (attempt < 3) {
                    assertThat(after.getStatus()).isEqualTo(TaskStatus.PENDING);
                    assertThat(after.getNextRunAt()).isAfter(Instant.now());
                } else {
                    assertThat(after.getStatus()).isEqualTo(TaskStatus.FAILED);
                    assertThat(after.getFinishedAt()).isNotNull();
                }
            }
            assertThat(listingRepository.findByShopIdAndProductId(douyin.id(), product.id())).isEmpty();

            TaskResponse retried = taskService.retry(taskId, leader);
            assertThat(retried.status()).isEqualTo(TaskStatus.PENDING);
            assertThat(retried.attempts()).isZero();
            assertThat(retried.resultMessage()).isNull();
            assertThat(retried.platformProductId()).isNull();
            assertThat(retried.startedAt()).isNull();
            assertThat(retried.finishedAt()).isNull();

            appProperties.getPlatform().setMockEnabled(true);
            // retry() schedules the task at "now"; move it a moment into the past so the immediate
            // manual process call below is not racing the scheduler's nextRunAt <= now check.
            PublishTask ready = taskRepository.findById(taskId).orElseThrow();
            ready.setNextRunAt(Instant.now().minusSeconds(1));
            taskRepository.saveAndFlush(ready);
            processor.process(taskId);
            PublishTask recovered = taskRepository.findById(taskId).orElseThrow();
            assertThat(recovered.getStatus()).isEqualTo(TaskStatus.SUCCESS);
            assertThat(recovered.getAttempts()).isEqualTo(1);
            assertThat(recovered.getPlatformProductId()).startsWith("MOCK-DOUYIN-");
            assertThat(listingRepository.findByShopIdAndProductId(douyin.id(), product.id()).orElseThrow().getStatus())
                    .isEqualTo(ListingStatus.ON_SALE);
        } finally {
            appProperties.getPlatform().setMockEnabled(originalMock);
        }
    }

    @Test
    void dailyQuotaPerShopReturns429() {
        UserPrincipal leader = userAccountService.loadPrincipal("leader");
        String suffix = Long.toString(System.nanoTime(), 36).toUpperCase();
        ShopResponse quotaShop = shopService.create(leader, new ShopRequest(
                "额度测试店铺-" + suffix, PlatformType.DOUYIN, "QUOTA-" + suffix, ShopStatus.ACTIVE, null));
        ProductDetailResponse productOne = createProduct(leader, "流程测试-额度一");
        ProductDetailResponse productTwo = createProduct(leader, "流程测试-额度二");

        int originalLimit = appProperties.getPublish().getDailyLimitPerShop();
        try {
            appProperties.getPublish().setDailyLimitPerShop(1);
            TaskBatchResponse first = taskService.createPublish(leader,
                    new PublishTargetRequest(productOne.id(), List.of(quotaShop.id())));
            assertThat(first.created()).hasSize(1);

            // Different product, same shop: not a duplicate, so the quota gate applies.
            Throwable quota = catchThrowable(() -> taskService.createPublish(leader,
                    new PublishTargetRequest(productTwo.id(), List.of(quotaShop.id()))));
            assertThat(quota).isInstanceOf(BusinessException.class);
            BusinessException ex = (BusinessException) quota;
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(ex.getMessage()).contains("今日发布/下架任务已达上限 1");
            assertThat(taskRepository.findAll().stream()
                    .filter(t -> t.getShopId().equals(quotaShop.id()) && t.getProductId().equals(productTwo.id())))
                    .isEmpty();
        } finally {
            appProperties.getPublish().setDailyLimitPerShop(originalLimit);
        }
    }

    private ProductDetailResponse createProduct(UserPrincipal owner, String title) {
        return createProduct(owner, title, PlatformType.DOUYIN);
    }

    private ProductDetailResponse createProduct(UserPrincipal owner, String title, PlatformType listingPlatform) {
        String suffix = Long.toString(System.nanoTime(), 36).toUpperCase();
        ProductRequest request = new ProductRequest(
                title + "-" + suffix,
                "上架-" + title + "-" + suffix,
                100,
                "自动化测试商品",
                "测试分类",
                "测试品牌",
                "<p>用于发布流程集成测试</p>",
                "TEST-SKU-CODE",
                "https://example.com/main.png",
                "/api/media/demo/video",
                List.of("https://example.com/1.png", "https://example.com/2.png"),
                Map.<String, Object>of("材质", "棉"),
                Map.of(
                        "DOUYIN", List.of(new PlatformSpecGroup("颜色分类", List.of("黑色", "白色")),
                                new PlatformSpecGroup("尺码", List.of("L", "XL"))),
                        "WECHAT", List.of(new PlatformSpecGroup("颜色", List.of("黑色", "白色")))),
                ProductStatus.READY,
                listingPlatform,
                null,
                null,
                List.of(new ProductSkuRequest("SKU-" + suffix + "-A", "黑色", new BigDecimal("99.90"), 10,
                                Map.<String, Object>of("颜色", "黑色")),
                        new ProductSkuRequest("SKU-" + suffix + "-B", "白色", new BigDecimal("109.90"), 5,
                                Map.<String, Object>of("颜色", "白色"))),
                null);
        return productService.create(owner, request);
    }
}
