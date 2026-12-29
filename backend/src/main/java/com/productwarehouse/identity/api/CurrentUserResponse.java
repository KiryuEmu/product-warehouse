package com.productwarehouse.identity.api;

import com.productwarehouse.security.UserPrincipal;

import java.util.List;

public record CurrentUserResponse(
        Long id,
        String username,
        String displayName,
        Long orgId,
        String orgName,
        List<String> roles,
        List<String> permissions,
        List<String> dataScopes
) {
    public static CurrentUserResponse from(UserPrincipal principal) {
        return new CurrentUserResponse(
                principal.id(),
                principal.username(),
                principal.displayName(),
                principal.orgId(),
                principal.orgName(),
                principal.roles().stream().sorted().toList(),
                principal.permissions().stream().sorted().toList(),
                principal.dataScopes().stream().map(Enum::name).sorted().toList()
        );
    }
}
