package com.productwarehouse.organization.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.organization.entity.SysOrg;
import com.productwarehouse.organization.repository.SysOrgRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Tag(name = "组织架构", description = "组织树查询")
@RestController
@RequestMapping("/api/orgs")
@RequiredArgsConstructor
public class OrgController {

    private final SysOrgRepository orgRepository;

    @Operation(summary = "组织树（需要 org:read 权限）")
    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('org:read')")
    @Transactional(readOnly = true)
    public ApiResponse<List<OrgNodeResponse>> tree() {
        List<SysOrg> all = orgRepository.findAllByOrderBySortOrderAscIdAsc();
        Map<Long, List<SysOrg>> byParent = new HashMap<>();
        for (SysOrg org : all) {
            byParent.computeIfAbsent(org.getParentId(), key -> new ArrayList<>()).add(org);
        }
        return ApiResponse.ok(buildChildren(null, byParent));
    }

    private List<OrgNodeResponse> buildChildren(Long parentId, Map<Long, List<SysOrg>> byParent) {
        List<OrgNodeResponse> nodes = new ArrayList<>();
        for (SysOrg org : byParent.getOrDefault(parentId, List.of())) {
            nodes.add(new OrgNodeResponse(org.getId(), org.getParentId(), org.getName(), org.getPath(),
                    org.getSortOrder(), buildChildren(org.getId(), byParent)));
        }
        return nodes;
    }
}
