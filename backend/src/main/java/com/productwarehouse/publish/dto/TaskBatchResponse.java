package com.productwarehouse.publish.dto;

import java.util.List;

public record TaskBatchResponse(
        List<TaskResponse> created,
        List<SkippedTask> skipped
) {
}
