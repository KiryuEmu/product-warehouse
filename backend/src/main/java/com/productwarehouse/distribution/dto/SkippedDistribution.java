package com.productwarehouse.distribution.dto;

public record SkippedDistribution(
        Long productId,
        Long recipientId,
        String reason
) {
}
