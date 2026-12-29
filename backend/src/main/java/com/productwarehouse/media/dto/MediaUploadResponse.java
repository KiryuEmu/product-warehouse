package com.productwarehouse.media.dto;

public record MediaUploadResponse(
        String url,
        String fileName,
        String originalName,
        String mediaType,
        long size,
        String contentType
) {
}
