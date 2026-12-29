package com.productwarehouse.platform.wechat.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.platform.wechat.WeChatAccountCatalogService;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CatalogResponse;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CategoryRuleRequest;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CategoryRuleResponse;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.ShopOption;
import com.productwarehouse.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "微信小店账号资料", description = "实时读取账号类目、填写规则、运费模板、地址与售后内容")
@RestController
@RequestMapping("/api/wechat")
@RequiredArgsConstructor
public class WeChatCatalogController {

    private final WeChatAccountCatalogService service;

    @Operation(summary = "当前用户可见的微信小店及是否已配置稳定版凭据")
    @GetMapping("/shops")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<List<ShopOption>> shops(@AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(service.listShops(user));
    }

    @Operation(summary = "实时读取账号的类目树、运费模板、地址和已有售后内容")
    @GetMapping("/shops/{shopId}/catalog")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<CatalogResponse> catalog(@PathVariable Long shopId,
                                                @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(service.catalog(shopId, user));
    }

    @Operation(summary = "按叶类目实时读取官方商品/销售属性规则与额外服务选项")
    @PostMapping("/shops/{shopId}/category-rule")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<CategoryRuleResponse> rule(@PathVariable Long shopId,
                                                 @RequestBody CategoryRuleRequest request,
                                                 @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(service.rule(shopId, request, user));
    }
}
