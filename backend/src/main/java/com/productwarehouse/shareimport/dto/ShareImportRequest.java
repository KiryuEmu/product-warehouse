package com.productwarehouse.shareimport.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Text pasted by an operator. {@code channel} is intentionally open-ended so a
 * future WeChat callback adapter can record its origin without changing the API.
 */
public record ShareImportRequest(
        @NotBlank(message = "请粘贴商品分享文案或链接")
        @Size(max = 4000, message = "分享内容不能超过 4000 个字符")
        String text,
        @Size(max = 24, message = "来源标识不能超过 24 个字符")
        String channel
) {
    public ShareImportRequest(String text) {
        this(text, null);
    }
}
