package com.productwarehouse.dashboard.dto;

import java.time.Instant;

public record DashboardOverviewResponse(
        long productCount,
        long shopCount,
        long pendingTaskCount,
        long runningTaskCount,
        long successTaskCount,
        long failedTaskCount,
        Instant generatedAt
) {
}
