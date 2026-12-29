package com.productwarehouse.distribution.dto;

import java.util.List;

public record ShopDistributionBatchResponse(
        List<ShopDistributionResponse> created,
        List<SkippedShopDistribution> skipped
) {
}
