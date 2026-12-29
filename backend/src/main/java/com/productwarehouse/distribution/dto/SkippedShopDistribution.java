package com.productwarehouse.distribution.dto;

public record SkippedShopDistribution(
        Long shopId,
        Long recipientId,
        String reason
) {
}
