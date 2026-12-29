package com.productwarehouse.distribution.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.distribution.dto.DistributionBatchResponse;
import com.productwarehouse.distribution.dto.DistributionRequest;
import com.productwarehouse.distribution.service.DistributionService;
import com.productwarehouse.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "商品下发", description = "上级向下辖成员下发仓库商品数据")
@RestController
@RequestMapping("/api/distributions")
@RequiredArgsConstructor
public class DistributionController {

    private final DistributionService distributionService;

    @Operation(summary = "批量下发商品给下辖成员（需要 product:distribute 权限）")
    @PostMapping
    @PreAuthorize("hasAuthority('product:distribute')")
    public ApiResponse<DistributionBatchResponse> distribute(@AuthenticationPrincipal UserPrincipal actor,
                                                              @Valid @RequestBody DistributionRequest request) {
        return ApiResponse.ok(distributionService.distribute(actor, request));
    }
}
