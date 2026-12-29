package com.productwarehouse.publish.service;

import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import com.productwarehouse.identity.service.DirectoryService;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.repository.ProductRepository;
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
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.DataScopeSpecs;
import com.productwarehouse.security.ScopeGuard;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskService {

    private static final List<TaskStatus> ACTIVE_STATUSES = List.of(TaskStatus.PENDING, TaskStatus.RUNNING);
    private static final List<TaskType> QUOTA_TYPES = List.of(TaskType.PUBLISH, TaskType.DELIST);

    private final PublishTaskRepository publishTaskRepository;
    private final ProductListingRepository productListingRepository;
    private final ProductRepository productRepository;
    private final ProductDistributionRepository distributionRepository;
    private final ShopDistributionRepository shopDistributionRepository;
    private final ShopRepository shopRepository;
    private final DataScopeService dataScopeService;
    private final ScopeGuard scopeGuard;
    private final DirectoryService directoryService;
    private final AppProperties appProperties;

    @Transactional
    public TaskBatchResponse createPublish(UserPrincipal user, PublishTargetRequest request) {
        return create(user, request, TaskType.PUBLISH);
    }

    @Transactional
    public TaskBatchResponse createDelist(UserPrincipal user, PublishTargetRequest request) {
        return create(user, request, TaskType.DELIST);
    }

    private TaskBatchResponse create(UserPrincipal user, PublishTargetRequest request, TaskType type) {
        DataScope scope = dataScopeService.resolve(user);
        Product product = productRepository.findById(request.productId()).orElse(null);
        boolean visible = product != null && (scope.allows(product.getOrgId(), product.getOwnerId(), user.id())
                || distributionRepository.existsByProductIdAndToUserId(product.getId(), user.id()));
        if (!visible) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw BusinessException.badRequest("已归档商品不能创建发布或下架任务");
        }
        if (product.getSkus() == null || product.getSkus().isEmpty()) {
            throw BusinessException.badRequest("商品没有 SKU，无法创建发布或下架任务");
        }
        if (request.shopIds() == null || request.shopIds().isEmpty()) {
            throw BusinessException.badRequest("请至少选择一个目标店铺");
        }
        if (type == TaskType.PUBLISH && product.getListingPlatform() == null) {
            throw BusinessException.badRequest("商品尚未选择上架平台，请先编辑商品并在「上架平台」中选择目标平台，再创建发布任务");
        }

        Set<Long> distinctShopIds = new LinkedHashSet<>(request.shopIds());
        if (distinctShopIds.size() > 50) {
            throw BusinessException.badRequest("单次最多指定 50 个目标店铺");
        }

        Instant now = Instant.now();
        Instant dayStart = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
        int dailyLimit = appProperties.getPublish().getDailyLimitPerShop();
        Map<Long, String> userNames = directoryService.userDisplayNames();
        Map<Long, String> orgNames = directoryService.orgNames();

        List<TaskResponse> created = new ArrayList<>();
        List<SkippedTask> skipped = new ArrayList<>();

        for (Long shopId : distinctShopIds) {
            Shop shop = shopRepository.findById(shopId).orElse(null);
            boolean shopVisible = shop != null && (scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())
                    || shopDistributionRepository.existsByShopIdAndToUserId(shopId, user.id()));
            if (!shopVisible) {
                skipped.add(new SkippedTask(shopId, "店铺不存在或无权访问", null));
                continue;
            }
            if (shop.getStatus() != ShopStatus.ACTIVE) {
                skipped.add(new SkippedTask(shopId, "店铺已停用", null));
                continue;
            }
            if (type == TaskType.PUBLISH && shop.getPlatform() != product.getListingPlatform()) {
                skipped.add(new SkippedTask(shopId, "上架平台不一致：商品选择的是「"
                        + product.getListingPlatform().getLabel() + "」，该店铺属于「"
                        + shop.getPlatform().getLabel() + "」", null));
                continue;
            }

            Optional<PublishTask> active = publishTaskRepository
                    .findFirstByProductIdAndShopIdAndStatusIn(product.getId(), shopId, ACTIVE_STATUSES);
            if (active.isPresent()) {
                PublishTask existing = active.get();
                String reason = existing.getType() == type
                        ? "该商品在该店铺已有进行中的同类型任务"
                        : "该商品在该店铺有进行中的其他任务";
                skipped.add(new SkippedTask(shopId, reason, existing.getId()));
                continue;
            }

            String platformProductId = null;
            if (type == TaskType.DELIST) {
                Optional<ProductListing> listing = productListingRepository
                        .findByShopIdAndProductId(shopId, product.getId());
                if (listing.isEmpty() || listing.get().getStatus() != ListingStatus.ON_SALE
                        || listing.get().getPlatformProductId() == null
                        || listing.get().getPlatformProductId().isBlank()) {
                    skipped.add(new SkippedTask(shopId, "商品未在该店铺上架", null));
                    continue;
                }
                // The processor executes a delist against the platform-side product id returned by publish.
                platformProductId = listing.get().getPlatformProductId();
            }

            long usedToday = publishTaskRepository.countByShopIdAndTypeInAndCreatedAtGreaterThanEqual(
                    shopId, QUOTA_TYPES, dayStart);
            if (usedToday >= dailyLimit) {
                throw BusinessException.tooManyRequests("店铺「" + shop.getName() + "」今日发布/下架任务已达上限 "
                        + dailyLimit + "，请明日再试或调整配额");
            }

            PublishTask task = new PublishTask();
            task.setTaskNo(nextTaskNo(now));
            task.setType(type);
            task.setStatus(TaskStatus.PENDING);
            task.setProductId(product.getId());
            task.setProductTitle(product.getTitle());
            task.setShopId(shop.getId());
            task.setShopName(shop.getName());
            task.setPlatform(shop.getPlatform());
            task.setPlatformProductId(platformProductId);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("productNo", product.getProductNo());
            payload.put("platformShopId", shop.getPlatformShopId());
            task.setRequestPayload(payload);
            task.setAttempts(0);
            task.setMaxAttempts(appProperties.getPublish().getMaxAttempts());
            task.setNextRunAt(now);
            task.setOwnerId(user.id());
            task.setOrgId(user.orgId());
            PublishTask saved = publishTaskRepository.saveAndFlush(task);
            created.add(toResponse(saved, userNames, orgNames));
        }
        return new TaskBatchResponse(created, skipped);
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskResponse> list(UserPrincipal user, TaskStatus status, TaskType type, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        DataScope scope = dataScopeService.resolve(user);
        Specification<PublishTask> spec = DataScopeSpecs.visible(scope, user.id());
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (type != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), type));
        }
        Page<PublishTask> result = publishTaskRepository.findAll(spec,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, String> userNames = directoryService.userDisplayNames();
        Map<Long, String> orgNames = directoryService.orgNames();
        List<TaskResponse> items = result.getContent().stream()
                .map(task -> toResponse(task, userNames, orgNames))
                .toList();
        return PageResponse.of(items, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public TaskResponse get(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        PublishTask task = publishTaskRepository.findById(id).orElse(null);
        scopeGuard.requireVisible(scope, task, user.id(), "任务");
        return toResponse(task, directoryService.userDisplayNames(), directoryService.orgNames());
    }

    @Transactional
    public TaskResponse retry(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        PublishTask task = publishTaskRepository.findById(id).orElse(null);
        scopeGuard.requireVisible(scope, task, user.id(), "任务");
        if (task.getStatus() != TaskStatus.FAILED) {
            throw BusinessException.conflict("只有失败的任务可以重试");
        }
        task.setStatus(TaskStatus.PENDING);
        task.setAttempts(0);
        task.setResultMessage(null);
        task.setPlatformProductId(null);
        task.setStartedAt(null);
        task.setFinishedAt(null);
        task.setNextRunAt(Instant.now());
        PublishTask saved = publishTaskRepository.saveAndFlush(task);
        return toResponse(saved, directoryService.userDisplayNames(), directoryService.orgNames());
    }

    private TaskResponse toResponse(PublishTask task, Map<Long, String> userNames, Map<Long, String> orgNames) {
        return new TaskResponse(task.getId(), task.getTaskNo(), task.getType(), task.getStatus(),
                task.getProductId(), task.getProductTitle(), task.getShopId(), task.getShopName(),
                task.getPlatform(), task.getPlatformProductId(), task.getResultMessage(),
                task.getAttempts(), task.getMaxAttempts(), task.getNextRunAt(), task.getStartedAt(),
                task.getFinishedAt(), task.getOwnerId(), userNames.get(task.getOwnerId()),
                task.getOrgId(), orgNames.get(task.getOrgId()), task.getCreatedAt(), task.getUpdatedAt(),
                task.getVersion());
    }

    private String nextTaskNo(Instant now) {
        String timestamp = now.atZone(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = "T" + timestamp + "-"
                    + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
            if (!publishTaskRepository.existsByTaskNo(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("无法生成唯一任务编号，请重试");
    }
}
