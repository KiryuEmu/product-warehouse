package com.productwarehouse.organization.api;

import java.util.List;

public record OrgNodeResponse(
        Long id,
        Long parentId,
        String name,
        String path,
        Integer sortOrder,
        List<OrgNodeResponse> children
) {
}
