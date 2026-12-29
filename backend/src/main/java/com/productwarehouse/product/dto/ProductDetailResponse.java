package com.productwarehouse.product.dto;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ProductDetailResponse(
        Long id,
        String productNo,
        String title,
        String listingTitle,
        Integer listingQuantity,
        String stockCode,
        long stockQuantity,
        String subtitle,
        String categoryName,
        String brand,
        String description,
        String mainImageUrl,
        String promoVideoUrl,
        List<String> images,
        Map<String, Object> attributes,
        Map<String, List<PlatformSpecGroup>> platformSpecs,
        ProductStatus status,
        PlatformType listingPlatform,
        PlatformType sourcePlatform,
        String sourceProductId,
        List<ProductSkuResponse> skus,
        Long ownerId,
        String ownerName,
        Long orgId,
        String orgName,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        boolean manageable,
        boolean distributed,
        String distributedByName,
        Map<String, Object> wechatInfo
) {
}
