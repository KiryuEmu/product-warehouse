package com.productwarehouse.distribution.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record DistributionRequest(
        @NotEmpty(message = "请至少选择一个商品")
        @Size(max = 100, message = "单次最多下发 100 个商品")
        List<Long> productIds,

        @NotEmpty(message = "请至少选择一名接收成员")
        @Size(max = 100, message = "单次最多选择 100 名接收成员")
        List<Long> recipientIds,

        @Size(max = 500, message = "备注不能超过 500 个字符")
        String note
) {
}
