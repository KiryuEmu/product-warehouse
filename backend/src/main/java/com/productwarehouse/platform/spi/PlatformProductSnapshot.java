package com.productwarehouse.platform.spi;

import java.util.List;
import java.util.Map;

/**
 * Platform-neutral result of pulling one product from an external shop
 * (for the reserved official-API collection flow).
 */
public record PlatformProductSnapshot(
        String platformProductId,
        String title,
        String description,
        String mainImageUrl,
        List<String> images,
        Map<String, Object> attributes,
        List<SkuSnapshot> skus
) {
}
