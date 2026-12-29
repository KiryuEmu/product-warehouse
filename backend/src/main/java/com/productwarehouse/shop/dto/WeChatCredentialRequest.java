package com.productwarehouse.shop.dto;

import jakarta.validation.constraints.Size;

/**
 * Input mirroring the fields sent to WeChat's getStableAccessToken API.
 * {@code grant_type} is fixed to {@code client_credential} by the backend.
 */
public record WeChatCredentialRequest(
        @Size(max = 64, message = "appid 过长")
        String appId,

        @Size(max = 128, message = "secret 过长")
        String appSecret,

        Boolean forceRefresh
) {
}
