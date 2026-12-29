package com.productwarehouse.shop.dto;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.shop.entity.ShopStatus;

import java.time.Instant;

public record ShopResponse(
        Long id,
        String name,
        PlatformType platform,
        String platformShopId,
        ShopStatus status,
        String remark,
        Long ownerId,
        String ownerName,
        Long orgId,
        String orgName,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        boolean manageable,
        boolean distributed,
        String distributedByName,
        WeChatCredentialInfo wechatCredential
) {
}
