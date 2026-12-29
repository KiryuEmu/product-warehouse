package com.productwarehouse.platform.spi;

import java.util.Map;

public record PlatformPublishResult(
        String platformProductId,
        String message,
        Map<String, String> skuMap
) {
    public PlatformPublishResult(String platformProductId, String message) {
        this(platformProductId, message, Map.of());
    }
}
