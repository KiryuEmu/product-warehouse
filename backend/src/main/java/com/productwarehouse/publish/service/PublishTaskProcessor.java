package com.productwarehouse.publish.service;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.platform.spi.DelistCommand;
import com.productwarehouse.platform.spi.PlatformProductAdapter;
import com.productwarehouse.platform.spi.PlatformPublishResult;
import com.productwarehouse.platform.spi.PlatformRegistry;
import com.productwarehouse.platform.spi.ProductSnapshot;
import com.productwarehouse.platform.spi.PublishCommand;
import com.productwarehouse.platform.spi.ShopContext;
import com.productwarehouse.platform.spi.SkuSnapshot;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.publish.entity.ListingStatus;
import com.productwarehouse.publish.entity.ProductListing;
import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.entity.TaskType;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Executes one publish / delist task:
 * 1. short transaction: claim the task and build immutable input snapshots;
 * 2. NO database transaction while calling the external platform adapter;
 * 3. short transaction: persist success (upsert listing state) or failure / retry schedule.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublishTaskProcessor {

    private final PublishTaskRepository publishTaskRepository;
    private final ProductListingRepository productListingRepository;
    private final ProductRepository productRepository;
    private final ShopRepository shopRepository;
    private final PlatformRegistry platformRegistry;
    private final TransactionTemplate transactionTemplate;
    private final AppProperties appProperties;

    public void process(Long taskId) {
        ClaimedTask claimed = transactionTemplate.execute(status -> claim(taskId));
        if (claimed == null) {
            return;
        }
        try {
            PlatformProductAdapter adapter = platformRegistry.get(claimed.platform());
            PlatformPublishResult result;
            if (claimed.type() == TaskType.PUBLISH) {
                result = adapter.publish(new PublishCommand(claimed.shop(), claimed.product()));
            } else {
                result = adapter.delist(new DelistCommand(
                        claimed.shop(), claimed.platformProductId(), claimed.productId()));
            }
            if (result == null || result.platformProductId() == null || result.platformProductId().isBlank()) {
                throw new IllegalStateException("平台未返回有效的商品 ID");
            }
            PlatformPublishResult finalResult = result;
            transactionTemplate.executeWithoutResult(status -> markSuccess(taskId, finalResult));
        } catch (Exception ex) {
            String message = ex.getMessage() == null || ex.getMessage().isBlank()
                    ? ex.getClass().getSimpleName() : ex.getMessage();
            log.warn("Publish task {} (type={}) failed: {}", taskId, claimed.type(), message);
            transactionTemplate.executeWithoutResult(status -> markFailure(taskId, message));
        }
    }

    private ClaimedTask claim(Long taskId) {
        PublishTask task = publishTaskRepository.findById(taskId).orElse(null);
        if (task == null || task.getStatus() != TaskStatus.PENDING) {
            return null;
        }
        Instant now = Instant.now();
        if (task.getNextRunAt() != null && task.getNextRunAt().isAfter(now)) {
            return null;
        }
        Shop shop = shopRepository.findById(task.getShopId()).orElse(null);
        if (shop == null) {
            markTaskFailedDuringClaim(task, "店铺不存在，无法执行任务", now);
            return null;
        }

        ProductSnapshot productSnapshot = null;
        String listingPlatformProductId = task.getPlatformProductId();
        if (task.getType() == TaskType.PUBLISH) {
            Product product = task.getProductId() == null
                    ? null : productRepository.findById(task.getProductId()).orElse(null);
            if (product == null) {
                markTaskFailedDuringClaim(task, "商品不存在，无法发布", now);
                return null;
            }
            productSnapshot = toSnapshot(product);
        } else if (listingPlatformProductId == null || listingPlatformProductId.isBlank()) {
            markTaskFailedDuringClaim(task, "缺少平台商品 ID，无法下架", now);
            return null;
        }

        ShopContext shopContext = new ShopContext(shop.getId(), shop.getPlatform(), shop.getPlatformShopId(),
                Map.of());
        task.setStatus(TaskStatus.RUNNING);
        task.setAttempts((task.getAttempts() == null ? 0 : task.getAttempts()) + 1);
        task.setStartedAt(now);
        publishTaskRepository.saveAndFlush(task);
        return new ClaimedTask(task.getType(), task.getPlatform(), task.getProductId(),
                listingPlatformProductId, shopContext, productSnapshot);
    }

    private void markTaskFailedDuringClaim(PublishTask task, String message, Instant now) {
        task.setStatus(TaskStatus.FAILED);
        task.setResultMessage(truncate(message));
        task.setFinishedAt(now);
        task.setNextRunAt(now);
        publishTaskRepository.saveAndFlush(task);
    }

    private void markSuccess(Long taskId, PlatformPublishResult result) {
        PublishTask task = publishTaskRepository.findById(taskId).orElse(null);
        if (task == null || task.getStatus() != TaskStatus.RUNNING) {
            return;
        }
        Instant now = Instant.now();
        task.setStatus(TaskStatus.SUCCESS);
        task.setPlatformProductId(result.platformProductId());
        task.setResultMessage(truncate(result.message() == null ? "操作成功" : result.message()));
        task.setFinishedAt(now);
        task.setNextRunAt(now);
        publishTaskRepository.saveAndFlush(task);

        if (task.getType() == TaskType.PUBLISH) {
            ProductListing listing = productListingRepository
                    .findByShopIdAndProductId(task.getShopId(), task.getProductId())
                    .orElseGet(() -> {
                        ProductListing created = new ProductListing();
                        created.setShopId(task.getShopId());
                        created.setProductId(task.getProductId());
                        return created;
                    });
            listing.setPlatformProductId(result.platformProductId());
            listing.setStatus(ListingStatus.ON_SALE);
            productListingRepository.save(listing);
        } else {
            productListingRepository.findByShopIdAndProductId(task.getShopId(), task.getProductId())
                    .ifPresent(listing -> {
                        listing.setStatus(ListingStatus.OFF_SALE);
                        productListingRepository.save(listing);
                    });
        }
    }

    private void markFailure(Long taskId, String message) {
        PublishTask task = publishTaskRepository.findById(taskId).orElse(null);
        if (task == null || task.getStatus() != TaskStatus.RUNNING) {
            return;
        }
        Instant now = Instant.now();
        task.setResultMessage(truncate(message));
        int attempts = task.getAttempts() == null ? 0 : task.getAttempts();
        int maxAttempts = task.getMaxAttempts() == null ? 1 : task.getMaxAttempts();
        if (attempts < maxAttempts) {
            long backoffSeconds = Math.max(0L, appProperties.getPublish().getRetryBackoffSeconds());
            task.setStatus(TaskStatus.PENDING);
            task.setNextRunAt(now.plusSeconds(backoffSeconds * attempts));
            task.setFinishedAt(null);
        } else {
            task.setStatus(TaskStatus.FAILED);
            task.setFinishedAt(now);
            task.setNextRunAt(now);
        }
        publishTaskRepository.saveAndFlush(task);
    }

    private ProductSnapshot toSnapshot(Product product) {
        List<SkuSnapshot> skus = product.getSkus().stream().map(this::toSkuSnapshot).toList();
        Map<String, Object> attributes = product.getAttributes() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(product.getAttributes());
        List<String> images = product.getImages() == null ? List.of() : List.copyOf(product.getImages());
        Map<String, List<com.productwarehouse.product.model.PlatformSpecGroup>> platformSpecs =
                product.getPlatformSpecs() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(product.getPlatformSpecs());
        long stockQuantity = product.getSkus().stream()
                .mapToLong(sku -> sku.getStock() == null ? 0 : sku.getStock()).sum();
        return new ProductSnapshot(product.getId(), product.getProductNo(), product.getTitle(),
                product.getListingTitle(), product.getListingQuantity(), product.getStockCode(), stockQuantity,
                product.getSubtitle(), product.getCategoryName(), product.getBrand(), product.getDescription(),
                product.getMainImageUrl(), product.getPromoVideoUrl(), images, attributes, platformSpecs, skus,
                product.getWechatInfo() == null ? Map.of() : new LinkedHashMap<>(product.getWechatInfo()));
    }

    private SkuSnapshot toSkuSnapshot(ProductSku sku) {
        Map<String, Object> attributes = sku.getAttributes() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(sku.getAttributes());
        return new SkuSnapshot(sku.getSkuCode(), sku.getName(), sku.getPrice(), sku.getStock(), attributes);
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }

    private record ClaimedTask(
            TaskType type,
            PlatformType platform,
            Long productId,
            String platformProductId,
            ShopContext shop,
            ProductSnapshot product
    ) {
    }
}
