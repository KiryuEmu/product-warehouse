package com.productwarehouse.media.dto;

import com.productwarehouse.media.model.MediaKind;

public record AiGenerateResponse(
        String url,
        String fileName,
        MediaKind kind,
        String provider,
        String prompt,
        String aspectRatio,
        String message
) {
}
