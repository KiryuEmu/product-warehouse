package com.productwarehouse.common.api;

import java.time.Instant;

/**
 * Uniform response envelope.
 * {@code code == 0} means success; errors carry the HTTP status as code.
 */
public record ApiResponse<T>(int code, String message, T data, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "success", data, Instant.now());
    }

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(0, "success", null, Instant.now());
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null, Instant.now());
    }
}
