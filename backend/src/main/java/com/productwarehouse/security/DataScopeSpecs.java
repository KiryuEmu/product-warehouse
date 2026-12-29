package com.productwarehouse.security;

import com.productwarehouse.common.persistence.ScopedEntity;
import org.springframework.data.jpa.domain.Specification;

public final class DataScopeSpecs {

    private DataScopeSpecs() {
    }

    public static <T extends ScopedEntity> Specification<T> visible(DataScope scope, Long userId) {
        return (root, query, cb) -> {
            if (scope.unrestricted()) {
                return cb.conjunction();
            }
            if (scope.visibleUserIds().isEmpty()) {
                return cb.disjunction();
            }
            return root.get("ownerId").in(scope.visibleUserIds());
        };
    }
}
