package com.productwarehouse.dashboard.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.dashboard.dto.DashboardOverviewResponse;
import com.productwarehouse.dashboard.service.DashboardService;
import com.productwarehouse.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "概览看板", description = "按当前用户数据范围统计")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @Operation(summary = "概览统计：商品、店铺与各状态任务数量")
    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('dashboard:view')")
    public ApiResponse<DashboardOverviewResponse> overview(@AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(dashboardService.overview(user));
    }
}
