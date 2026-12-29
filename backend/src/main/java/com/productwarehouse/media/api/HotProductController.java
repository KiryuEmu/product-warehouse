package com.productwarehouse.media.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotLinkRequest;
import com.productwarehouse.media.dto.HotPortal;
import com.productwarehouse.media.dto.HotSearchCollectRequest;
import com.productwarehouse.media.dto.HotSearchItem;
import com.productwarehouse.media.dto.HotSearchRequest;
import com.productwarehouse.media.dto.HotSearchResponse;
import com.productwarehouse.media.dto.HotSearchProviderStatus;
import com.productwarehouse.media.service.HotProductLinkService;
import com.productwarehouse.media.service.ProductKeywordSearchService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/hot-products")
@RequiredArgsConstructor
public class HotProductController {

    private final HotProductLinkService hotProductLinkService;
    private final ProductKeywordSearchService productKeywordSearchService;

    /** Official buyer-side mall entrances; no third-party ranking feed is proxied. */
    @GetMapping("/portals")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<List<HotPortal>> portals() {
        return ApiResponse.ok(hotProductLinkService.portals());
    }

    /** Parses a pasted official product link (or share text containing one). */
    @PostMapping("/resolve-link")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<HotLinkProduct> resolveLink(@Valid @RequestBody HotLinkRequest request) {
        return ApiResponse.ok(hotProductLinkService.resolveLink(request));
    }

    /**
     * Official Kuaishou / Pinduoduo keyword lookup. The response contains only
     * normalized product leads and an opaque server session for pagination.
     */
    @PostMapping("/search")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<HotSearchResponse> search(@Valid @RequestBody HotSearchRequest request) {
        return ApiResponse.ok(productKeywordSearchService.search(request));
    }

    /**
     * Saves selected search leads into isolated Goods folders. External IDs must
     * belong to the server-side session; no arbitrary download URL is accepted.
     */
    @PostMapping("/search/collect")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<List<HotSearchItem>> collectSearchResults(
            @Valid @RequestBody HotSearchCollectRequest request) {
        return ApiResponse.ok(productKeywordSearchService.collect(request));
    }

    @Operation(summary = "查询快手小店/拼多多真实开放平台凭据配置就绪情况（不返回任何密钥）")
    @GetMapping("/search/providers")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<List<HotSearchProviderStatus>> searchProviders() {
        return ApiResponse.ok(productKeywordSearchService.providerStatuses());
    }
}
