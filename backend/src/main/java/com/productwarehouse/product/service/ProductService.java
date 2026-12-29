package com.productwarehouse.product.service;

import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.distribution.entity.ProductDistribution;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.identity.service.DirectoryService;
import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.platform.wechat.WeChatProductSyncService;
import com.productwarehouse.platform.wechat.outbox.WechatSyncJobService;
import com.productwarehouse.platform.wechat.outbox.WechatSyncStatusResponse;
import com.productwarehouse.product.dto.ProductDetailResponse;
import com.productwarehouse.product.dto.ProductRequest;
import com.productwarehouse.product.dto.ProductSkuStats;
import com.productwarehouse.product.dto.ProductSkuRequest;
import com.productwarehouse.product.dto.ProductSkuResponse;
import com.productwarehouse.product.dto.ProductSummaryResponse;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.product.repository.ProductSkuRepository;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.product.repository.ProductSummaryView;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.DataScopeSpecs;
import com.productwarehouse.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductSkuRepository productSkuRepository;
    private final PublishTaskRepository publishTaskRepository;
    private final ProductListingRepository productListingRepository;
    private final ProductDistributionRepository distributionRepository;
    private final DataScopeService dataScopeService;
    private final DirectoryService directoryService;
    private final WeChatProductSyncService wechatProductSyncService;
    private final WechatSyncJobService wechatSyncJobService;

    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> list(UserPrincipal user, String keyword, ProductStatus status,
                                                     int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        DataScope scope = dataScopeService.resolve(user);
        Specification<Product> spec = visibleProductsSpec(scope, user);
        if (keyword != null && !keyword.isBlank()) {
            String pattern = likePattern(keyword.trim());
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.<String>get("title")), pattern, '\\'),
                    cb.like(cb.lower(root.<String>get("listingTitle")), pattern, '\\'),
                    cb.like(cb.lower(root.<String>get("productNo")), pattern, '\\'),
                    cb.like(cb.lower(root.<String>get("brand")), pattern, '\\'),
                    cb.like(cb.lower(root.<String>get("categoryName")), pattern, '\\')));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        // Only the summary columns are selected. The page's SKU figures, distribution flags
        // and display names are loaded in bounded batches below instead of pulling every
        // SKU / JSON column / user / distribution row for the whole workspace.
        Page<ProductSummaryView> result = productRepository.findBy(spec,
                query -> query.sortBy(Sort.by(Sort.Direction.DESC, "id"))
                        .as(ProductSummaryView.class)
                        .page(PageRequest.of(safePage, safeSize)));
        List<ProductSummaryView> rows = result.getContent();
        List<Long> productIds = rows.stream().map(ProductSummaryView::getId).toList();
        Map<Long, ProductSkuStats> skuStats = new HashMap<>();
        if (!productIds.isEmpty()) {
            for (ProductSkuStats stats : productSkuRepository.summarizeByProductIds(productIds)) {
                skuStats.put(stats.productId(), stats);
            }
        }
        Map<Long, ProductDistribution> assignments = assignmentsFor(user.id(), productIds);
        Set<Long> userIds = new HashSet<>();
        Set<Long> orgIds = new HashSet<>();
        for (ProductSummaryView row : rows) {
            userIds.add(row.getOwnerId());
            orgIds.add(row.getOrgId());
        }
        assignments.values().forEach(assignment -> userIds.add(assignment.getFromUserId()));
        Map<Long, String> userNames = directoryService.userDisplayNamesByIds(userIds);
        Map<Long, String> orgNames = directoryService.orgNamesByIds(orgIds);
        List<ProductSummaryResponse> items = rows.stream()
                .map(product -> toSummary(product, skuStats.get(product.getId()),
                        userNames, orgNames, scope, assignments, user.id()))
                .toList();
        return PageResponse.of(items, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    /** Reporting-line ownership OR a direct distribution grant, expressed as one subquery. */
    private Specification<Product> visibleProductsSpec(DataScope scope, UserPrincipal user) {
        Specification<Product> spec = DataScopeSpecs.visible(scope, user.id());
        if (!scope.unrestricted()) {
            spec = spec.or((root, query, cb) -> {
                Subquery<Long> assigned = query.subquery(Long.class);
                Root<ProductDistribution> distribution = assigned.from(ProductDistribution.class);
                assigned.select(distribution.get("productId"))
                        .where(cb.equal(distribution.get("toUserId"), user.id()));
                return root.get("id").in(assigned);
            });
        }
        return spec;
    }

    @Transactional(readOnly = true)
    public ProductDetailResponse get(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Product product = productRepository.findById(id).orElse(null);
        if (product == null) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        Map<Long, ProductDistribution> assignments = new HashMap<>();
        if (!scope.allows(product.getOrgId(), product.getOwnerId(), user.id())) {
            ProductDistribution distribution = distributionRepository
                    .findByProductIdAndToUserId(id, user.id()).orElse(null);
            if (distribution == null) {
                throw BusinessException.notFound("商品不存在或无权访问");
            }
            assignments.put(product.getId(), distribution);
        }
        return detailFor(product, scope, assignments, user.id());
    }

    @Transactional
    public ProductDetailResponse create(UserPrincipal user, ProductRequest request) {
        Product product = new Product();
        product.setProductNo(nextProductNo());
        product.setOwnerId(user.id());
        product.setOrgId(user.orgId());
        product.setStatus(ProductStatus.DRAFT);
        applyChanges(product, request, true);
        Product saved = productRepository.saveAndFlush(product);
        syncWechatOnSave(saved);
        DataScope scope = dataScopeService.resolve(user);
        return detailFor(saved, scope, Map.of(), user.id());
    }

    /**
     * Copies a visible, non-archived product into a new local DRAFT owned by the caller.
     * Content, SKUs and media URLs are copied by value/reference, while the source product,
     * its distribution grants, listings, publish tasks and sync state are left untouched.
     * The copy intentionally does not enqueue or execute a WeChat sync: it is a local edit
     * source. A later explicit save of the copy follows the normal product-save workflow.
     */
    @Transactional
    public ProductDetailResponse copyLocal(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Product source = productRepository.findById(id).orElse(null);
        if (source == null) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        boolean manageable = scope.allows(source.getOrgId(), source.getOwnerId(), user.id());
        boolean distributed = !manageable
                && distributionRepository.existsByProductIdAndToUserId(id, user.id());
        if (!manageable && !distributed) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        if (source.getStatus() == ProductStatus.ARCHIVED) {
            throw BusinessException.badRequest("已归档商品不能复制为本地商品");
        }

        Product copy = new Product();
        copy.setProductNo(nextProductNo());
        copy.setOwnerId(user.id());
        copy.setOrgId(user.orgId());
        copy.setStatus(ProductStatus.DRAFT);
        copy.setTitle(source.getTitle());
        copy.setListingTitle(source.getListingTitle());
        copy.setListingQuantity(source.getListingQuantity());
        copy.setSubtitle(source.getSubtitle());
        copy.setCategoryName(source.getCategoryName());
        copy.setBrand(source.getBrand());
        copy.setDescription(source.getDescription());
        copy.setStockCode(source.getStockCode());
        copy.setMainImageUrl(source.getMainImageUrl());
        copy.setPromoVideoUrl(source.getPromoVideoUrl());
        copy.setImages(source.getImages() == null
                ? new ArrayList<>() : new ArrayList<>(source.getImages()));
        copy.setAttributes(source.getAttributes() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(source.getAttributes()));
        copy.setPlatformSpecs(source.getPlatformSpecs() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(source.getPlatformSpecs()));
        copy.setListingPlatform(source.getListingPlatform());
        copy.setSourcePlatform(source.getSourcePlatform());
        copy.setSourceProductId(source.getSourceProductId());
        // Official-account fields are content, but private "_" upload/reuse caches belong to
        // the source row and must not be shared by the copy.
        copy.setWechatInfo(new LinkedHashMap<>(sanitizeWechatInfo(source.getWechatInfo())));
        List<ProductSku> skuCopies = new ArrayList<>();
        for (ProductSku sourceSku : source.getSkus()) {
            ProductSku sku = new ProductSku();
            sku.setProduct(copy);
            sku.setSkuCode(sourceSku.getSkuCode());
            sku.setName(sourceSku.getName());
            sku.setPrice(sourceSku.getPrice());
            sku.setStock(sourceSku.getStock());
            sku.setAttributes(sourceSku.getAttributes() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(sourceSku.getAttributes()));
            skuCopies.add(sku);
        }
        copy.setSkus(skuCopies);
        Product saved = productRepository.saveAndFlush(copy);
        return detailFor(saved, scope, Map.of(), user.id());
    }

    @Transactional
    public ProductDetailResponse update(Long id, UserPrincipal user, ProductRequest request) {
        DataScope scope = dataScopeService.resolve(user);
        Product product = loadManageable(id, user, scope);
        applyChanges(product, request, false);
        Product saved = productRepository.saveAndFlush(product);
        syncWechatOnSave(saved);
        return detailFor(saved, scope, Map.of(), user.id());
    }

    @Transactional
    public void delete(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Product product = loadManageable(id, user, scope);
        if (wechatSyncJobService.hasActiveJobs(id)) {
            throw BusinessException.conflict("该商品正在排队或同步到微信小店，请等待同步完成后重试删除");
        }
        boolean hasTasks = publishTaskRepository.existsByProductId(id);
        if (hasTasks) {
            // Old mock-only products keep their historical delete guard. A product that was
            // really published to WeChat may be deleted, but only when nothing is in flight
            // and the remote product can be removed first.
            if (!wechatProductSyncService.hasRealListing(id)) {
                throw BusinessException.conflict("该商品已有发布任务，不能删除；可改为归档");
            }
            if (publishTaskRepository.existsByProductIdAndStatusIn(id,
                    List.of(TaskStatus.PENDING, TaskStatus.RUNNING))) {
                throw BusinessException.conflict("该商品有进行中的发布/下架任务，请等待任务结束后再删除");
            }
        }
        try {
            wechatProductSyncService.syncOnDelete(id);
        } catch (PlatformApiException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
        if (hasTasks) {
            // These are local mirrors of the just-deleted remote product. Remove dependent
            // rows explicitly because publish_task / product_listing do not cascade.
            publishTaskRepository.deleteByProductId(id);
            publishTaskRepository.flush();
        }
        if (productListingRepository.existsByProductId(id)) {
            productListingRepository.deleteByProductId(id);
            productListingRepository.flush();
        }
        productRepository.delete(product);
    }

    /**
     * Sync progress for one readable product. PENDING/RUNNING means the local save succeeded
     * and the durable worker still owes WeChat a draft push; FAILED carries the last safe error.
     */
    @Transactional(readOnly = true)
    public WechatSyncStatusResponse wechatSyncStatus(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Product product = productRepository.findById(id).orElse(null);
        if (product == null) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        if (!scope.allows(product.getOrgId(), product.getOwnerId(), user.id())
                && !distributionRepository.existsByProductIdAndToUserId(id, user.id())) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        return wechatSyncJobService.statusFor(id);
    }

    /**
     * Retry is a write operation, so a distributed viewer (read/publish only) cannot invoke it.
     * The row lock and state checks live in the outbox service inside this transaction.
     */
    @Transactional
    public WechatSyncStatusResponse retryWechatSync(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        loadManageable(id, user, scope);
        return wechatSyncJobService.retryFailed(id);
    }

    /**
     * Editing / deleting is reserved for the owner and that owner's superiors.
     * A member who only received a distributed product may read and publish it, not rewrite it.
     */
    private Product loadManageable(Long id, UserPrincipal user, DataScope scope) {
        Product product = productRepository.findById(id).orElse(null);
        if (product == null) {
            throw BusinessException.notFound("商品不存在或无权访问");
        }
        if (scope.allows(product.getOrgId(), product.getOwnerId(), user.id())) {
            return product;
        }
        if (distributionRepository.existsByProductIdAndToUserId(id, user.id())) {
            throw BusinessException.forbidden("上级下发的商品仅可查看和发布/下架，不能编辑或删除");
        }
        throw BusinessException.notFound("商品不存在或无权访问");
    }

    private Map<Long, ProductDistribution> assignmentsFor(Long userId, List<Long> productIds) {
        Map<Long, ProductDistribution> assignments = new HashMap<>();
        if (productIds.isEmpty()) {
            return assignments;
        }
        for (ProductDistribution distribution
                : distributionRepository.findByToUserIdAndProductIdInOrderByIdDesc(userId, productIds)) {
            assignments.putIfAbsent(distribution.getProductId(), distribution);
        }
        return assignments;
    }

    /** Names for exactly one product detail response rather than the entire directory. */
    private ProductDetailResponse detailFor(Product product, DataScope scope,
                                            Map<Long, ProductDistribution> assignments, Long viewerId) {
        Set<Long> userIds = new HashSet<>();
        userIds.add(product.getOwnerId());
        assignments.values().forEach(assignment -> userIds.add(assignment.getFromUserId()));
        Map<Long, String> userNames = directoryService.userDisplayNamesByIds(userIds);
        Map<Long, String> orgNames = directoryService.orgNamesByIds(Set.of(product.getOrgId()));
        return toDetail(product, userNames, orgNames, scope, assignments, viewerId);
    }

    private void applyChanges(Product product, ProductRequest request, boolean creating) {
        product.setTitle(request.title().trim());
        product.setListingTitle(request.listingTitle().trim());
        product.setListingQuantity(request.listingQuantity());
        product.setSubtitle(trimToNull(request.subtitle()));
        product.setCategoryName(trimToNull(request.categoryName()));
        product.setBrand(trimToNull(request.brand()));
        product.setDescription(trimToNull(request.description()));
        product.setStockCode(trimToNull(request.stockCode()));
        product.setMainImageUrl(trimToNull(request.mainImageUrl()));
        product.setPromoVideoUrl(trimToNull(request.promoVideoUrl()));

        List<String> images = new ArrayList<>();
        if (request.images() != null) {
            for (String image : request.images()) {
                if (image != null && !image.isBlank()) {
                    images.add(image.trim());
                }
            }
        }
        product.setImages(images);
        product.setAttributes(request.attributes() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(request.attributes()));
        product.setPlatformSpecs(sanitizePlatformSpecs(request.platformSpecs()));
        product.setListingPlatform(request.listingPlatform());
        product.setSourcePlatform(request.sourcePlatform());
        product.setSourceProductId(trimToNull(request.sourceProductId()));
        if (request.wechatInfo() != null) {
            Map<String, Object> merged = sanitizeWechatInfo(request.wechatInfo());
            // Internal upload caches (keys starting with "_") are never sent to or accepted
            // from the browser. Carry them over from the persisted row so a later edit keeps
            // reusing the official image URLs instead of uploading the same files again.
            if (product.getWechatInfo() != null) {
                product.getWechatInfo().forEach((key, value) -> {
                    if (key != null && key.startsWith("_")) {
                        merged.put(key, value);
                    }
                });
            }
            product.setWechatInfo(merged);
        } else if (product.getWechatInfo() == null) {
            product.setWechatInfo(new LinkedHashMap<>());
        }

        if (request.status() != null) {
            product.setStatus(request.status());
        } else if (creating) {
            product.setStatus(ProductStatus.DRAFT);
        }

        syncSkus(product, request.skus());
    }

    /**
     * 平台规格按 DOUYIN / WECHAT / KUAISHOU 分组保存。每个平台可以配置自己的规格维度与取值，
     * 发布时由适配器按目标平台读取对应那一组规格。
     */
    private Map<String, List<PlatformSpecGroup>> sanitizePlatformSpecs(
            Map<String, List<PlatformSpecGroup>> requested) {
        Map<String, List<PlatformSpecGroup>> result = new LinkedHashMap<>();
        if (requested == null || requested.isEmpty()) {
            return result;
        }
        for (Map.Entry<String, List<PlatformSpecGroup>> entry : requested.entrySet()) {
            String rawKey = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
            PlatformType type;
            try {
                type = PlatformType.valueOf(rawKey);
            } catch (IllegalArgumentException ex) {
                throw BusinessException.badRequest("不支持的平台规格: " + entry.getKey());
            }
            List<PlatformSpecGroup> rawGroups = entry.getValue();
            if (rawGroups == null || rawGroups.isEmpty()) {
                continue;
            }
            if (rawGroups.size() > 5) {
                throw BusinessException.badRequest(type.getLabel() + " 规格维度最多 5 组");
            }
            Set<String> dimensionNames = new HashSet<>();
            List<PlatformSpecGroup> groups = new ArrayList<>();
            for (PlatformSpecGroup group : rawGroups) {
                if (group == null) {
                    continue;
                }
                String name = trimToNull(group.name());
                if (name == null) {
                    throw BusinessException.badRequest(type.getLabel() + " 规格维度名称不能为空");
                }
                if (name.length() > 30) {
                    throw BusinessException.badRequest(type.getLabel() + " 规格维度名称不能超过 30 个字符");
                }
                if (!dimensionNames.add(name)) {
                    throw BusinessException.badRequest(type.getLabel() + " 规格维度「" + name + "」重复");
                }
                if (group.values() == null || group.values().isEmpty()) {
                    throw BusinessException.badRequest(type.getLabel() + " 规格维度「" + name + "」至少需要一个规格值");
                }
                if (group.values().size() > 20) {
                    throw BusinessException.badRequest(type.getLabel() + " 规格维度「" + name + "」最多 20 个规格值");
                }
                Set<String> values = new LinkedHashSet<>();
                for (String rawValue : group.values()) {
                    String value = rawValue == null ? "" : rawValue.trim();
                    if (value.isEmpty()) {
                        throw BusinessException.badRequest(type.getLabel() + " 规格维度「" + name + "」的规格值不能为空");
                    }
                    if (value.length() > 50) {
                        throw BusinessException.badRequest(type.getLabel() + " 规格值「" + value + "」不能超过 50 个字符");
                    }
                    values.add(value);
                }
                groups.add(new PlatformSpecGroup(name, new ArrayList<>(values)));
            }
            if (!groups.isEmpty()) {
                result.put(type.name(), groups);
            }
        }
        return result;
    }

    private void syncSkus(Product product, List<ProductSkuRequest> requestedSkus) {
        Map<String, ProductSku> existingByCode = new LinkedHashMap<>();
        for (ProductSku sku : product.getSkus()) {
            existingByCode.put(sku.getSkuCode(), sku);
        }
        Set<String> seenCodes = new HashSet<>();
        for (ProductSkuRequest requested : requestedSkus) {
            String code = requested.skuCode().trim();
            if (!seenCodes.add(code)) {
                throw BusinessException.badRequest("SKU 编码重复: " + code);
            }
            ProductSku sku = existingByCode.remove(code);
            if (sku == null) {
                sku = new ProductSku();
                sku.setProduct(product);
                product.getSkus().add(sku);
            }
            sku.setSkuCode(code);
            sku.setName(requested.name().trim());
            sku.setPrice(requested.price());
            sku.setStock(requested.stock());
            sku.setAttributes(requested.attributes() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(requested.attributes()));
        }
        // Anything left in the map was removed from the request: orphanRemoval deletes it.
        product.getSkus().removeAll(existingByCode.values());
    }

    private ProductSummaryResponse toSummary(ProductSummaryView product, ProductSkuStats stats,
                                             Map<Long, String> userNames, Map<Long, String> orgNames,
                                             DataScope scope, Map<Long, ProductDistribution> assignments,
                                             Long viewerId) {
        int skuCount = stats == null || stats.skuCount() == null ? 0 : Math.toIntExact(stats.skuCount());
        BigDecimal minPrice = stats == null ? null : stats.minPrice();
        BigDecimal maxPrice = stats == null ? null : stats.maxPrice();
        long stockQuantity = stats == null || stats.stockQuantity() == null ? 0 : stats.stockQuantity();
        boolean manageable = scope.allows(product.getOrgId(), product.getOwnerId(), viewerId);
        ProductDistribution distribution = assignments.get(product.getId());
        boolean distributed = distribution != null && !manageable;
        return new ProductSummaryResponse(
                product.getId(), product.getProductNo(), product.getTitle(), product.getListingTitle(),
                product.getListingQuantity(), product.getStockCode(), stockQuantity,
                product.getCategoryName(), product.getBrand(), product.getMainImageUrl(),
                product.getPromoVideoUrl(), product.getStatus(), product.getListingPlatform(), skuCount,
                minPrice, maxPrice, product.getOwnerId(), userNames.get(product.getOwnerId()),
                product.getOrgId(), orgNames.get(product.getOrgId()),
                product.getCreatedAt(), product.getUpdatedAt(), manageable, distributed,
                distributed ? userNames.get(distribution.getFromUserId()) : null);
    }

    private ProductDetailResponse toDetail(Product product, Map<Long, String> userNames, Map<Long, String> orgNames,
                                           DataScope scope, Map<Long, ProductDistribution> assignments, Long viewerId) {
        List<ProductSkuResponse> skuResponses = product.getSkus().stream()
                .map(sku -> new ProductSkuResponse(sku.getId(), sku.getSkuCode(), sku.getName(),
                        sku.getPrice(), sku.getStock(), sku.getAttributes() == null ? Map.of() : sku.getAttributes()))
                .toList();
        boolean manageable = scope.allows(product.getOrgId(), product.getOwnerId(), viewerId);
        ProductDistribution distribution = assignments.get(product.getId());
        boolean distributed = distribution != null && !manageable;
        long stockQuantity = product.getSkus().stream()
                .mapToLong(sku -> sku.getStock() == null ? 0 : sku.getStock()).sum();
        return new ProductDetailResponse(
                product.getId(), product.getProductNo(), product.getTitle(), product.getListingTitle(),
                product.getListingQuantity(), product.getStockCode(), stockQuantity, product.getSubtitle(),
                product.getCategoryName(), product.getBrand(), product.getDescription(),
                product.getMainImageUrl(), product.getPromoVideoUrl(),
                product.getImages() == null ? List.of() : product.getImages(),
                product.getAttributes() == null ? Map.of() : product.getAttributes(),
                product.getPlatformSpecs() == null ? Map.of() : product.getPlatformSpecs(),
                product.getStatus(), product.getListingPlatform(),
                product.getSourcePlatform(), product.getSourceProductId(), skuResponses,
                product.getOwnerId(), userNames.get(product.getOwnerId()),
                product.getOrgId(), orgNames.get(product.getOrgId()),
                product.getVersion(), product.getCreatedAt(), product.getUpdatedAt(), manageable, distributed,
                distributed ? userNames.get(distribution.getFromUserId()) : null,
                sanitizeWechatInfo(product.getWechatInfo()));
    }

    private void syncWechatOnSave(Product product) {
        try {
            if (wechatSyncJobService.isAsyncEnabled()) {
                // Keep the real remote-account guard synchronous: allowing a bad rebind to
                // commit would orphan a remote listing before the worker even sees the job.
                wechatProductSyncService.validateOnSave(product);
                wechatSyncJobService.enqueue(product.getId());
            } else {
                wechatProductSyncService.syncOnSave(product);
            }
        } catch (PlatformApiException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    /** Internal upload caches start with "_" and are never accepted from or returned to the browser. */
    private static Map<String, Object> sanitizeWechatInfo(Map<String, Object> raw) {
        Map<String, Object> clean = new LinkedHashMap<>();
        if (raw == null) {
            return clean;
        }
        raw.forEach((key, value) -> {
            if (key != null && !key.startsWith("_")) {
                clean.put(key, value);
            }
        });
        return clean;
    }

    private String nextProductNo() {
        String date = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE);
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = "P" + date + "-"
                    + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
            if (!productRepository.existsByProductNo(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("无法生成唯一商品编号，请重试");
    }

    private static String likePattern(String keyword) {
        String escaped = keyword.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
