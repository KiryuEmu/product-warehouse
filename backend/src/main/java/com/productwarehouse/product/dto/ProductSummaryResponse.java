package com.productwarehouse.product.dto;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.product.entity.ProductStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductSummaryResponse(
        Long id,
        String productNo,
        String title,
        String listingTitle,
        Integer listingQuantity,
        String stockCode,
        long stockQuantity,
        String categoryName,
        String brand,
        String mainImageUrl,
        String promoVideoUrl,
        ProductStatus status,
        PlatformType listingPlatform,
        int skuCount,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Long ownerId,
        String ownerName,
        Long orgId,
        String orgName,
        Instant createdAt,
        Instant updatedAt,
        boolean manageable,
        boolean distributed,
        String distributedByName
) {
}
