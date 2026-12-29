package com.productwarehouse.platform.spi;

import com.productwarehouse.common.model.PlatformType;

import java.util.Map;

/**
 * Credentials are deliberately empty in this template. They are a reserved extension point
 * for a secret manager (KMS / Vault / encrypted storage).
 */
public record ShopContext(
        Long shopId,
        PlatformType platform,
        String platformShopId,
        Map<String, Object> credentials
) {
}
