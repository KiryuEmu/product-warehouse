package com.productwarehouse.platform.spi;

import java.util.Map;

public record PublishCommand(
        ShopContext shop,
        ProductSnapshot product,
        String existingPlatformProductId,
        Map<String, String> existingSkuMap
) {
    public PublishCommand(ShopContext shop, ProductSnapshot product) {
        this(shop, product, null, Map.of());
    }
}
