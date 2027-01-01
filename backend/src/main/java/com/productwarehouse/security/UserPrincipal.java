package com.productwarehouse.security;

import com.productwarehouse.identity.entity.DataScopeType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.Set;

/**
 * Lightweight authenticated principal rebuilt from the database on each request.
 */
public record UserPrincipal(
        Long id,
        String username,
        String displayName,
        Long orgId,
        String orgName,
        String orgPath,
        Set<String> roles,
        Set<String> permissions,
        Set<DataScopeType> dataScopes,
        long tokenVersion
) {
    public Collection<? extends GrantedAuthority> authorities() {
        return permissions.stream()
                .map(p -> (GrantedAuthority) new SimpleGrantedAuthority(p))
                .toList();
    }
}
