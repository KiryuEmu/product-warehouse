package com.productwarehouse.publish.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PublishTargetRequest(
        @NotNull(message = "商品 ID 不能为空")
        Long productId,

        @NotEmpty(message = "请至少选择一个目标店铺")
        @Size(max = 50, message = "单次最多指定 50 个目标店铺")
        List<@NotNull(message = "店铺 ID 不能为空") Long> shopIds
) {
}
