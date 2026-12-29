package com.productwarehouse.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Map;

public record ProductSkuRequest(
        @NotBlank(message = "SKU 编码不能为空")
        @Size(max = 64, message = "SKU 编码不能超过 64 个字符")
        String skuCode,

        @NotBlank(message = "SKU 名称不能为空")
        @Size(max = 255, message = "SKU 名称不能超过 255 个字符")
        String name,

        @NotNull(message = "SKU 价格不能为空")
        @DecimalMin(value = "0.00", message = "SKU 价格不能为负数")
        @Digits(integer = 10, fraction = 2, message = "SKU 价格最多两位小数")
        BigDecimal price,

        @NotNull(message = "SKU 库存不能为空")
        @Min(value = 0, message = "SKU 库存不能为负数")
        Integer stock,

        Map<String, Object> attributes
) {
}
