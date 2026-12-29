package com.productwarehouse.media.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.media.dto.AiGenerateRequest;
import com.productwarehouse.media.dto.AiGenerateResponse;
import com.productwarehouse.media.dto.MediaUploadResponse;
import com.productwarehouse.media.service.AiMediaService;
import com.productwarehouse.media.service.MediaStorageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/media")
@RequiredArgsConstructor
public class MediaController {

    private final MediaStorageService mediaStorageService;
    private final AiMediaService aiMediaService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<MediaUploadResponse> upload(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(mediaStorageService.storeUpload(file));
    }

    @PostMapping("/ai/generate")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<AiGenerateResponse> generate(@Valid @RequestBody AiGenerateRequest request) {
        return ApiResponse.ok(aiMediaService.generate(request));
    }
}
