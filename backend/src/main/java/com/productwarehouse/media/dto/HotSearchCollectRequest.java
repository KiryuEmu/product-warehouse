package com.productwarehouse.media.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The server resolves these IDs against its own search session before any download. */
public record HotSearchCollectRequest(
        @NotBlank(message = "缺少搜索会话标识，请重新搜索")
        String searchId,
        @NotBlank(message = "请选择搜索平台")
        String platform,
        @NotEmpty(message = "请至少选择一件商品")
        @Size(max = 30, message = "一次最多采集 30 件商品")
        List<@NotBlank(message = "商品标识不能为空") @Size(max = 128, message = "商品标识过长") String> externalIds) {
}
