package com.productwarehouse.media.dto;

import com.productwarehouse.media.model.MediaKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AiGenerateRequest(
        @NotNull(message = "请选择生成类型（IMAGE 或 VIDEO）")
        MediaKind kind,

        @NotBlank(message = "请描述想要生成的画面内容")
        @Size(max = 600, message = "画面描述不能超过 600 个字符")
        String prompt,

        @Size(max = 100, message = "风格不能超过 100 个字符")
        String style,

        @Size(max = 16, message = "画面比例参数不合法")
        String aspectRatio
) {
}
