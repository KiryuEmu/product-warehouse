package com.productwarehouse.security;

import com.productwarehouse.identity.entity.DataScopeType;
import com.productwarehouse.identity.service.HierarchyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class DataScopeService {

    private final HierarchyService hierarchyService;

    /**
     * Multiple roles are combined with a union (the most permissive scope wins).
     */
    @Transactional(readOnly = true)
    public DataScope resolve(UserPrincipal user) {
        Set<DataScopeType> scopes = user.dataScopes();
        if (scopes.contains(DataScopeType.ALL)) {
            return new DataScope(true, Set.of());
        }
        // Every non-admin account always sees its own records. Accounts whose role carries a
        // subtree scope (TEAM_SUBTREE, or legacy ORG_* values) additionally see every account
        // created beneath them in the reporting tree. This replaces the former org-path scope.
        boolean subtree = scopes.contains(DataScopeType.TEAM_SUBTREE)
                || scopes.contains(DataScopeType.ORG_SUBTREE)
                || scopes.contains(DataScopeType.ORG_ONLY);
        Set<Long> visible = subtree ? hierarchyService.selfAndDescendantIds(user.id()) : Set.of(user.id());
        return new DataScope(false, Set.copyOf(visible));
    }
}
