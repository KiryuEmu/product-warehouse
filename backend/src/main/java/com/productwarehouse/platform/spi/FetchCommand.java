package com.productwarehouse.platform.spi;

public record FetchCommand(
        ShopContext shop,
        String platformProductId
) {
}
