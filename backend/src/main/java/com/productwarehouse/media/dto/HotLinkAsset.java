package com.productwarehouse.media.dto;

/**
 * A promotional file downloaded from an official product page into Goods/.
 * {@code url} is the authenticated-local static address accepted by product
 * forms and by the WeChat media uploader; {@code sourceUrl} records provenance.
 */
public record HotLinkAsset(
        String kind,
        String role,
        String fileName,
        String relativePath,
        String url,
        String sourceUrl,
        long sizeBytes
) {
}
