package com.productwarehouse.product.dto;

import java.math.BigDecimal;

/**
 * Aggregated SKU figures used by the product list, computed in the database so the list
 * does not need to load every SKU entity (including SKU attributes) just for the summary.
 */
public record ProductSkuStats(
        Long productId,
        Long skuCount,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Long stockQuantity
) {
}
