package com.productwarehouse.identity.api;

import java.util.List;
import java.time.Instant;

public record UserSummaryResponse(
        Long id,
        String username,
        String displayName,
        Long orgId,
        String orgName,
        String status,
        List<String> roles,
        Long parentId,
        String parentName,
        Instant createdAt
) {
}
