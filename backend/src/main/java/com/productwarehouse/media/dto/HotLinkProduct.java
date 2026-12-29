package com.productwarehouse.media.dto;

import com.productwarehouse.common.model.PlatformType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Fields publicly readable from an official mall product page, shaped for
 * mapping into the product form. No price / stock / SKU is invented when the
 * page does not expose it; the frontend asks the operator to complete them.
 */
public record HotLinkProduct(
        /**
         * Product platform used for publishing. Null for media-only search sources
         * (Pinduoduo search uses a dedicated code and does not extend the publishing enum).
         */
        PlatformType platform,
        String platformLabel,
        String provider,
        String dataSource,
        String sourceUrl,
        String externalId,
        String title,
        String listingTitle,
        String shopName,
        String brand,
        String categoryName,
        String description,
        BigDecimal price,
        String mainImageUrl,
        List<String> detailImages,
        List<String> videoUrls,
        Map<String, Object> attributes,
        List<String> warnings,
        Instant resolvedAt,
        String goodsFolder,
        List<HotLinkAsset> assets,
        List<String> downloadWarnings
) {
}
