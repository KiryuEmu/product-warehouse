package com.productwarehouse.platform.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@Tag(name = "平台元数据", description = "支持电商平台与当前接入模式")
@RestController
@RequestMapping("/api/platforms")
@RequiredArgsConstructor
public class PlatformController {

    private final AppProperties appProperties;

    @Operation(summary = "列出支持的平台及是否为模拟模式")
    @GetMapping
    public ApiResponse<List<PlatformInfoResponse>> list() {
        boolean mockEnabled = appProperties.getPlatform().isMockEnabled();
        List<PlatformInfoResponse> platforms = Arrays.stream(PlatformType.values())
                .map(type -> new PlatformInfoResponse(type.name(), type.getLabel(), mockEnabled))
                .toList();
        return ApiResponse.ok(platforms);
    }
}
