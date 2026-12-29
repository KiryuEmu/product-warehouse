package com.productwarehouse.media.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A new search supplies only keyword/platform. Loading another page repeats the
 * keyword plus the opaque server-issued session and page tokens.
 */
public record HotSearchRequest(
        @NotBlank(message = "请输入搜索关键词")
        @Size(max = 80, message = "搜索关键词不能超过 80 个字符")
        String keyword,
        @NotBlank(message = "请选择搜索平台")
        String platform,
        String searchId,
        String pageToken,
        @Min(value = 1, message = "每页数量至少为 1")
        @Max(value = 50, message = "每页数量最多为 50")
        Integer pageSize) {
}
