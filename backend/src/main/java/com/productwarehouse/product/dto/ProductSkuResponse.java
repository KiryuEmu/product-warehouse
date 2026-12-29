package com.productwarehouse.product.dto;

import java.math.BigDecimal;
import java.util.Map;

public record ProductSkuResponse(
        Long id,
        String skuCode,
        String name,
        BigDecimal price,
        Integer stock,
        Map<String, Object> attributes
) {
}
