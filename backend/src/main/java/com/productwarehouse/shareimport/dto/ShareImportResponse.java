package com.productwarehouse.shareimport.dto;

import com.productwarehouse.media.dto.HotLinkProduct;

/**
 * Stable import result shared by the REST controller and future inbound
 * channels. The raw source text is never echoed back.
 */
public record ShareImportResponse(
        ShareImportStatus status,
        boolean success,
        String platform,
        String message,
        boolean retryable,
        String nextAction,
        HotLinkProduct product
) {
    public static ShareImportResponse issue(ShareImportStatus status, String platform, String message,
                                            boolean retryable, String nextAction) {
        return new ShareImportResponse(status, false, platform, message, retryable, nextAction, null);
    }

    public static ShareImportResponse resolved(String platform, String message, HotLinkProduct product) {
        return new ShareImportResponse(ShareImportStatus.RESOLVED, true, platform, message,
                false, "REVIEW_AND_SAVE", product);
    }
}
