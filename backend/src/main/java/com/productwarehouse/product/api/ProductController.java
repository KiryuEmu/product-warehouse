package com.productwarehouse.product.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.product.dto.ProductDetailResponse;
import com.productwarehouse.product.dto.ProductRequest;
import com.productwarehouse.product.dto.ProductSummaryResponse;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.service.ProductService;
import com.productwarehouse.platform.wechat.outbox.WechatSyncStatusResponse;
import com.productwarehouse.security.UserPrincipal;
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

@Tag(name = "商品仓库", description = "商品与 SKU 管理")
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @Operation(summary = "分页查询商品（受组织/负责人数据范围约束）")
    @GetMapping
    @PreAuthorize("hasAuthority('product:read')")
    public ApiResponse<PageResponse<ProductSummaryResponse>> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(productService.list(user, keyword, status, page, size));
    }

    @Operation(summary = "查询商品详情（含 SKU、图片、属性）")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('product:read')")
    public ApiResponse<ProductDetailResponse> get(@PathVariable Long id,
                                                  @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.get(id, user));
    }

    @Operation(summary = "查询商品微信小店同步进度（持久任务与各店最近同步结果，不含凭据）")
    @GetMapping("/{id}/wechat-sync")
    @PreAuthorize("hasAuthority('product:read')")
    public ApiResponse<WechatSyncStatusResponse> wechatSync(@PathVariable Long id,
                                                             @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.wechatSyncStatus(id, user));
    }

    @Operation(summary = "重试已耗尽自动重试次数的微信小店同步任务（不重复排队）")
    @PostMapping("/{id}/wechat-sync/retry")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<WechatSyncStatusResponse> retryWechatSync(
            @PathVariable Long id, @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.retryWechatSync(id, user));
    }

    @Operation(summary = "创建商品")
    @PostMapping
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<ProductDetailResponse> create(@Valid @RequestBody ProductRequest request,
                                                     @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.create(user, request));
    }

    @Operation(summary = "复制可见商品为当前账号的本地草稿（不复制下发、发布、上架、同步状态）")
    @PostMapping("/{id}/copy-local")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<ProductDetailResponse> copyLocal(@PathVariable Long id,
                                                        @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.copyLocal(id, user));
    }

    @Operation(summary = "更新商品（SKU 按 skuCode 同步：更新、新增、移除）")
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<ProductDetailResponse> update(@PathVariable Long id,
                                                     @Valid @RequestBody ProductRequest request,
                                                     @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(productService.update(id, user, request));
    }

    @Operation(summary = "删除商品（已有发布任务时禁止删除，可改为归档）")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('product:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id,
                                    @AuthenticationPrincipal UserPrincipal user) {
        productService.delete(id, user);
        return ApiResponse.ok();
    }
}
