package com.productwarehouse.platform.spi;

import java.math.BigDecimal;
import java.util.Map;

public record SkuSnapshot(
        String skuCode,
        String name,
        BigDecimal price,
        Integer stock,
        Map<String, Object> attributes
) {
}
