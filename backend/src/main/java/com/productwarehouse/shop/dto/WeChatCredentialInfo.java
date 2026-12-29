package com.productwarehouse.shop.dto;

import java.time.Instant;

/**
 * Safe, non-secret status shown only to users who can manage the WeChat shop.
 */
public record WeChatCredentialInfo(
        String appId,
        boolean configured,
        boolean verified,
        String apiMode,
        Instant verifiedAt,
        Instant tokenValidUntil,
        boolean tokenValid
) {
}
