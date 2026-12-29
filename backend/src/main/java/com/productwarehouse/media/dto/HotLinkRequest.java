package com.productwarehouse.media.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Accepts either a bare official product URL or a whole share message; the
 * server extracts the first http(s) link before validating the allow-list.
 */
public record HotLinkRequest(
        @NotBlank(message = "请粘贴官方商品链接")
        @Size(max = 4000, message = "粘贴内容不能超过 4000 个字符")
        String url
) {
}
