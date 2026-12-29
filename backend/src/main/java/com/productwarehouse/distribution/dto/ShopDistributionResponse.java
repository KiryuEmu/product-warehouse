package com.productwarehouse.distribution.dto;

import java.time.Instant;

public record ShopDistributionResponse(
        Long id,
        Long shopId,
        String shopName,
        Long fromUserId,
        String fromUserName,
        Long toUserId,
        String toUserName,
        String note,
        Instant createdAt
) {
}
