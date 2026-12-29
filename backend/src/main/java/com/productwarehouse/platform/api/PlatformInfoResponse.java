package com.productwarehouse.platform.api;

public record PlatformInfoResponse(
        String code,
        String label,
        boolean mockEnabled
) {
}
