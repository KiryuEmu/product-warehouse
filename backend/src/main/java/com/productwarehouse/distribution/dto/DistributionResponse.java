package com.productwarehouse.distribution.dto;

import java.time.Instant;

public record DistributionResponse(
        Long id,
        Long productId,
        String productTitle,
        Long fromUserId,
        String fromUserName,
        Long toUserId,
        String toUserName,
        String note,
        Instant createdAt
) {
}
