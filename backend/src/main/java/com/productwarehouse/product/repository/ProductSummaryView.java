package com.productwarehouse.product.repository;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.product.entity.ProductStatus;

import java.time.Instant;

/**
 * Read-only projection for the product list. Deliberately excludes the large JSON/TEXT
 * columns (description, images, attributes, platformSpecs, wechatInfo) that the list
 * never renders. Keep property names aligned with {@code Product}.
 */
public interface ProductSummaryView {

    Long getId();

    String getProductNo();

    String getTitle();

    String getListingTitle();

    Integer getListingQuantity();

    String getStockCode();

    String getCategoryName();

    String getBrand();

    String getMainImageUrl();

    String getPromoVideoUrl();

    ProductStatus getStatus();

    PlatformType getListingPlatform();

    Long getOwnerId();

    Long getOrgId();

    Instant getCreatedAt();

    Instant getUpdatedAt();
}
