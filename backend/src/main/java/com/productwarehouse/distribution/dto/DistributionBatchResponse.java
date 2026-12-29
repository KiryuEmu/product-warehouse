package com.productwarehouse.distribution.dto;

import java.util.List;

public record DistributionBatchResponse(
        List<DistributionResponse> created,
        List<SkippedDistribution> skipped
) {
}
