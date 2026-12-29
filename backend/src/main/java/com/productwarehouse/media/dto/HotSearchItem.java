package com.productwarehouse.media.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One keyword-search result. Amounts are in yuan (converted from the smallest
 * currency unit only at the provider boundary); commissions are percentages.
 */
public record HotSearchItem(
        String platform,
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
        BigDecimal originalPrice,
        BigDecimal commissionRate,
        BigDecimal commissionAmount,
        String salesTip,
        String mainImageUrl,
        List<String> detailImages,
        List<String> videoUrls,
        Map<String, Object> attributes,
        List<String> warnings,
        Instant resolvedAt,
        String goodsFolder,
        List<HotLinkAsset> assets,
        List<String> downloadWarnings) {

    public HotSearchItem withGoods(String folder, List<HotLinkAsset> downloaded, List<String> problems) {
        return new HotSearchItem(
                platform, platformLabel, provider, dataSource, sourceUrl, externalId,
                title, listingTitle, shopName, brand, categoryName, description,
                price, originalPrice, commissionRate, commissionAmount, salesTip,
                mainImageUrl, detailImages, videoUrls, attributes, warnings, resolvedAt,
                folder, List.copyOf(downloaded == null ? List.of() : downloaded),
                List.copyOf(problems == null ? List.of() : problems));
    }

    public HotSearchItem withDownloadWarning(String warning) {
        List<String> next = new ArrayList<>(downloadWarnings == null ? List.of() : downloadWarnings);
        next.add(warning);
        return new HotSearchItem(
                platform, platformLabel, provider, dataSource, sourceUrl, externalId,
                title, listingTitle, shopName, brand, categoryName, description,
                price, originalPrice, commissionRate, commissionAmount, salesTip,
                mainImageUrl, detailImages, videoUrls, attributes, warnings, resolvedAt,
                goodsFolder, assets, List.copyOf(next));
    }
}
