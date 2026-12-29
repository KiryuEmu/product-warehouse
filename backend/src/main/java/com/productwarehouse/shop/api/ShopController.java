package com.productwarehouse.shop.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.dto.ShopRequest;
import com.productwarehouse.shop.dto.ShopResponse;
import com.productwarehouse.shop.dto.WeChatCredentialRequest;
import com.productwarehouse.shop.dto.WeChatTokenCheckResponse;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.service.ShopService;
import com.productwarehouse.shop.service.WeChatCredentialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "店铺管理", description = "多平台店铺档案")
@RestController
@RequestMapping("/api/shops")
@RequiredArgsConstructor
public class ShopController {

    private final ShopService shopService;
    private final WeChatCredentialService wechatCredentialService;

    @Operation(summary = "分页查询店铺（受数据范围约束）")
    @GetMapping
    @PreAuthorize("hasAuthority('shop:read')")
    public ApiResponse<PageResponse<ShopResponse>> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) PlatformType platform,
            @RequestParam(required = false) ShopStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(shopService.list(user, keyword, platform, status, page, size));
    }

    @Operation(summary = "查询店铺详情")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('shop:read')")
    public ApiResponse<ShopResponse> get(@PathVariable Long id,
                                         @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(shopService.get(id, user));
    }

    @Operation(summary = "新增店铺")
    @PostMapping
    @PreAuthorize("hasAuthority('shop:write')")
    public ApiResponse<ShopResponse> create(@Valid @RequestBody ShopRequest request,
                                            @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(shopService.create(user, request));
    }

    @Operation(summary = "检测微信小店稳定版 access_token 凭据（只验证，不保存、不回传密钥）")
    @PostMapping("/wechat-credential/check")
    @PreAuthorize("hasAuthority('shop:write')")
    public ApiResponse<WeChatTokenCheckResponse> checkWeChatCredential(
            @Valid @RequestBody WeChatCredentialRequest request) {
        return ApiResponse.ok(wechatCredentialService.check(request));
    }

    @Operation(summary = "编辑店铺")
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('shop:write')")
    public ApiResponse<ShopResponse> update(@PathVariable Long id,
                                            @Valid @RequestBody ShopRequest request,
                                            @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(shopService.update(id, user, request));
    }

    @Operation(summary = "删除店铺（有任务或商品记录时禁止，可改为停用）")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('shop:write')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    @AuthenticationPrincipal UserPrincipal user) {
        shopService.delete(id, user);
        return ApiResponse.ok();
    }
}
