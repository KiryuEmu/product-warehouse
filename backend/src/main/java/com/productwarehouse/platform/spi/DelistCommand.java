package com.productwarehouse.platform.spi;

public record DelistCommand(
        ShopContext shop,
        String platformProductId,
        Long productId
) {
    public DelistCommand(ShopContext shop, String platformProductId) {
        this(shop, platformProductId, null);
    }
}
