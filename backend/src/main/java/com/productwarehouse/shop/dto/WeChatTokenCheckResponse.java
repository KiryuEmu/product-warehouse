package com.productwarehouse.shop.dto;

import java.time.Instant;

/**
 * Result of probing WeChat's stable_token API. The issued access_token is deliberately
 * NOT included: it is a server-side secret and the probe never persists it.
 */
public record WeChatTokenCheckResponse(
        boolean success,
        String message,
        String errCode,
        String errMsg,
        String solution,
        Long expiresIn,
        Instant checkedAt,
        Instant tokenValidUntil,
        String endpoint,
        String apiMode
) {
}
