package com.productwarehouse.security;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.persistence.ScopedEntity;
import org.springframework.stereotype.Component;

@Component
public class ScopeGuard {

    /**
     * Hides inaccessible resources behind a 404 to avoid leaking their existence.
     */
    public void requireVisible(DataScope scope, ScopedEntity entity, Long userId, String resourceName) {
        if (entity == null || !scope.allows(entity.getOrgId(), entity.getOwnerId(), userId)) {
            throw BusinessException.notFound(resourceName + "不存在或无权访问");
        }
    }
}
