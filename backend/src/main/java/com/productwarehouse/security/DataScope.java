package com.productwarehouse.security;

import java.util.Set;

/**
 * Resolved row-level visibility rule for one request.
 * Non-admin scopes are reporting-line based: an account can see records owned by itself
 * and by every account below it in the hierarchy (including products distributed to it).
 */
public record DataScope(boolean unrestricted, Set<Long> visibleUserIds) {

    public boolean allows(Long orgId, Long ownerId, Long userId) {
        if (unrestricted) {
            return true;
        }
        return ownerId != null && visibleUserIds.contains(ownerId);
    }
}
