package com.productwarehouse.shareimport.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.shareimport.dto.ShareImportRequest;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.service.ShareImportService;
import com.productwarehouse.shareimport.service.WechatKuaishouWindowCaptureService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin HTTP entry point for the independent share-import module. Other inbound
 * channels can call {@link ShareImportService} directly without using MVC.
 */
@RestController
@RequestMapping("/api/share-import")
@RequiredArgsConstructor
public class ShareImportController {

    private final ShareImportService shareImportService;
    private final WechatKuaishouWindowCaptureService windowCaptureService;

    @Operation(summary = "读取微信分享文案中的公开商品链接（快手小店/拼多多），不读取私有卡片")
    @PostMapping("/resolve")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<ShareImportResponse> resolve(@Valid @RequestBody ShareImportRequest request) {
        return ApiResponse.ok(shareImportService.resolve(request));
    }

    @Operation(summary = "读取本机微信里已打开的快手小程序窗口（Windows 桌面插件入口）")
    @PostMapping("/window/kuaishou")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<ShareImportResponse> captureKuaishouWindow() {
        return ApiResponse.ok(windowCaptureService.captureKuaishou());
    }
}
