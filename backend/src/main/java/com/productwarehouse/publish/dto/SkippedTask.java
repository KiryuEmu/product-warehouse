package com.productwarehouse.publish.dto;

public record SkippedTask(
        Long shopId,
        String reason,
        Long existingTaskId
) {
}
