package com.productwarehouse.media.dto;

import com.productwarehouse.common.model.PlatformType;

/**
 * Official mall entrance shown in the product-sourcing dialog. The URL always
 * points at the platform's own site; the template never proxies a third-party
 * ranking provider or synthesises products for it.
 */
public record HotPortal(
        PlatformType platform,
        String platformLabel,
        String title,
        String homeUrl,
        String description
) {
}
