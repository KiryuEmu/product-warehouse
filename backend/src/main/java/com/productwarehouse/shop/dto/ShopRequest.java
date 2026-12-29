package com.productwarehouse.shop.dto;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.shop.entity.ShopStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ShopRequest(
        @NotBlank(message = "店铺名称不能为空")
        @Size(max = 120, message = "店铺名称不能超过 120 个字符")
        String name,

        @NotNull(message = "所属平台不能为空")
        PlatformType platform,

        @Size(max = 128, message = "平台店铺 ID 不能超过 128 个字符")
        String platformShopId,

        ShopStatus status,

        @Size(max = 500, message = "备注不能超过 500 个字符")
        String remark,

        /**
         * Optional WeChat Shop stable-token credential. Required only when configuring the
         * official API for a WECHAT shop (or during a forced refresh).
         */
        @Valid
        WeChatCredentialRequest wechatCredential
) {
    /**
     * Compatibility constructor for existing callers that do not configure credentials.
     */
    public ShopRequest(String name, PlatformType platform, String platformShopId, ShopStatus status, String remark) {
        this(name, platform, platformShopId, status, remark, null);
    }
}
