package com.productwarehouse.distribution.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.distribution.dto.ShopDistributionBatchResponse;
import com.productwarehouse.distribution.dto.ShopDistributionRequest;
import com.productwarehouse.distribution.service.ShopDistributionService;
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

@Tag(name = "店铺下发", description = "上级把仓库店铺绑定给下辖成员，用于查看与发布任务选择")
@RestController
@RequestMapping("/api/shop-distributions")
@RequiredArgsConstructor
public class ShopDistributionController {

    private final ShopDistributionService shopDistributionService;

    @Operation(summary = "批量下发店铺", description = "只有管理员、主管、组长可操作；只能下发给自己可见且下辖成员可接收的店铺")
    @PostMapping
    @PreAuthorize("hasAuthority('shop:distribute')")
    public ApiResponse<ShopDistributionBatchResponse> distribute(
            @AuthenticationPrincipal UserPrincipal actor,
            @Valid @RequestBody ShopDistributionRequest request) {
        return ApiResponse.ok(shopDistributionService.distribute(actor, request));
    }
}
