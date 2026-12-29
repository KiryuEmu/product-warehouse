package com.productwarehouse.platform.spi;

import com.productwarehouse.product.model.PlatformSpecGroup;

import java.util.List;
import java.util.Map;

/**
 * Platform-neutral product payload passed to adapters. It is immutable so external API calls
 * can be made outside of any database transaction.
 */
public record ProductSnapshot(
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
        List<SkuSnapshot> skus,
        Map<String, Object> wechatInfo
) {
    /** 兼容不感知微信商品要素的调用方。 */
    public ProductSnapshot(Long id, String productNo, String title, String listingTitle,
                           Integer listingQuantity, String stockCode, long stockQuantity,
                           String subtitle, String categoryName, String brand, String description,
                           String mainImageUrl, String promoVideoUrl, List<String> images,
                           Map<String, Object> attributes,
                           Map<String, List<PlatformSpecGroup>> platformSpecs,
                           List<SkuSnapshot> skus) {
        this(id, productNo, title, listingTitle, listingQuantity, stockCode, stockQuantity, subtitle,
                categoryName, brand, description, mainImageUrl, promoVideoUrl, images, attributes,
                platformSpecs, skus, Map.of());
    }
}
