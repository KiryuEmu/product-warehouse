package com.productwarehouse.publish.dto;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.entity.TaskType;

import java.time.Instant;

public record TaskResponse(
        Long id,
        String taskNo,
        TaskType type,
        TaskStatus status,
        Long productId,
        String productTitle,
        Long shopId,
        String shopName,
        PlatformType platform,
        String platformProductId,
        String resultMessage,
        Integer attempts,
        Integer maxAttempts,
        Instant nextRunAt,
        Instant startedAt,
        Instant finishedAt,
        Long ownerId,
        String ownerName,
        Long orgId,
        String orgName,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
}
