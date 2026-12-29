package com.productwarehouse.network.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.productwarehouse.identity.entity.DataScopeType;
import com.productwarehouse.identity.entity.SysPermission;
import com.productwarehouse.identity.entity.SysRole;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysPermissionRepository;
import com.productwarehouse.identity.repository.SysRoleRepository;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.network.entity.NetworkAccount;
import com.productwarehouse.network.repository.NetworkAccountRepository;
import com.productwarehouse.organization.entity.SysOrg;
import com.productwarehouse.organization.repository.SysOrgRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the existing RBAC/DataScope monolith working in LAN mode. Passwords never
 * come from the browser into this projection: projected users receive a random,
 * unusable BCrypt hash and all real verification happens in pw-auth-agent.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NetworkProjectionService {

    private final SysUserRepository userRepository;
    private final SysRoleRepository roleRepository;
    private final SysPermissionRepository permissionRepository;
    private final SysOrgRepository orgRepository;
    private final NetworkAccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * @param accounts array returned by the agent's /control/accounts
     * @param nodes    trusted node list, used only to enrich the home device name
     */
    /**
     * Serialized within this node: the startup initializer, login/directory refresh and
     * the scheduled background sync can otherwise race on the first role/permission seed.
     */
    @Transactional
    public synchronized void sync(JsonNode accounts, JsonNode nodes) {
        SysOrg networkOrg = ensureNetworkOrg();
        ensureRoles();
        Map<String, String> nodeNames = new LinkedHashMap<>();
        if (nodes != null && nodes.isArray()) {
            for (JsonNode node : nodes) {
                nodeNames.put(node.path("nodeId").asText(""), node.path("nodeName").asText(""));
            }
        }
        List<PendingParent> parentLinks = new ArrayList<>();
        if (accounts != null && accounts.isArray()) {
            for (JsonNode a : accounts) {
                String uid = a.path("accountUid").asText("").trim();
                String username = a.path("username").asText("").trim();
                String handle = a.path("handle").asText("").trim().toLowerCase(Locale.ROOT);
                if (uid.isEmpty() || username.isEmpty() || handle.isEmpty()) {
                    continue;
                }
                String displayName = a.path("displayName").asText(username).trim();
                String role = a.path("role").asText("MEMBER").trim();
                String parentUid = a.path("parentUid").isNull() ? null : blankToNull(a.path("parentUid").asText(null));
                String homeNodeId = a.path("homeNodeId").asText("");
                String homeNodeCode = a.path("homeNodeCode").asText("").toLowerCase(Locale.ROOT);
                String status = a.path("status").asText("ACTIVE");
                long version = a.path("version").asLong(0);
                long updatedMs = a.path("updatedAt").asLong(0);
                Instant updatedAt = updatedMs > 0 ? Instant.ofEpochMilli(updatedMs) : Instant.now();

                NetworkAccount mapping = accountRepository.findByNetworkUid(uid).orElse(null);
                SysUser user = mapping == null ? null : userRepository.findById(mapping.getLocalUserId()).orElse(null);
                if (user == null) {
                    user = new SysUser();
                    user.setUsername(handle);
                    user.setPasswordHash(passwordEncoder.encode("lan-projection-" + UUID.randomUUID()));
                }
                user.setDisplayName(clamp(displayName, 120));
                user.setOrgId(networkOrg.getId());
                user.setStatus("ACTIVE".equalsIgnoreCase(status) ? UserStatus.ACTIVE : UserStatus.DISABLED);
                SysRole sysRole = roleRepository.findByCode(role)
                        .orElseThrow(() -> new IllegalStateException("缺少内置角色: " + role));
                user.setRoles(new LinkedHashSet<>(Set.of(sysRole)));
                // Parent is linked in a second pass once every account has a local id.
                SysUser saved = userRepository.saveAndFlush(user);

                if (mapping == null) {
                    mapping = new NetworkAccount();
                    mapping.setNetworkUid(uid);
                    mapping.setLocalUserId(saved.getId());
                }
                mapping.setHandle(handle);
                mapping.setUsername(clamp(username, 64));
                mapping.setDisplayName(clamp(displayName, 120));
                mapping.setHomeNodeId(clamp(homeNodeId, 64));
                mapping.setHomeNodeCode(clamp(homeNodeCode, 32));
                mapping.setHomeNodeName(clamp(nodeNames.getOrDefault(homeNodeId, homeNodeCode), 120));
                mapping.setRole(role);
                mapping.setParentUid(parentUid);
                mapping.setStatus(user.getStatus().name());
                mapping.setRecordVersion(version);
                mapping.setUpdatedAt(updatedAt);
                accountRepository.saveAndFlush(mapping);
                parentLinks.add(new PendingParent(saved, parentUid));
            }
        }
        for (PendingParent link : parentLinks) {
            Long parentId = null;
            if (link.parentUid() != null) {
                parentId = accountRepository.findByNetworkUid(link.parentUid())
                        .map(NetworkAccount::getLocalUserId).orElse(null);
            }
            if (!java.util.Objects.equals(link.user().getParentId(), parentId)) {
                link.user().setParentId(parentId);
                userRepository.save(link.user());
            }
        }
    }

    private record PendingParent(SysUser user, String parentUid) {
    }

    @Transactional
    public SysOrg ensureNetworkOrg() {
        return orgRepository.findAll().stream()
                .filter(org -> "局域网成员".equals(org.getName()) && org.getParentId() == null)
                .findFirst()
                .orElseGet(() -> {
                    SysOrg org = new SysOrg(null, "局域网成员", 99);
                    org.setPath("/");
                    SysOrg saved = orgRepository.saveAndFlush(org);
                    saved.setPath("/" + saved.getId() + "/");
                    return orgRepository.saveAndFlush(saved);
                });
    }

    /**
     * Create the same built-in permission/role catalogue as standalone mode when
     * the database was booted with app.seed-demo=false. Demo users are never created.
     */
    @Transactional
    public void ensureRoles() {
        if (roleRepository.findByCode("ADMIN").isPresent() && roleRepository.findByCode("MEMBER").isPresent()) {
            return;
        }
        Map<String, SysPermission> permissions = new LinkedHashMap<>();
        for (SysPermission permission : permissionRepository.findAll()) {
            permissions.put(permission.getCode(), permission);
        }
        for (String[] def : PERMISSIONS) {
            if (!permissions.containsKey(def[0])) {
                permissions.put(def[0], permissionRepository.save(new SysPermission(def[0], def[1], def[2])));
            }
        }
        ensureRole("ADMIN", "系统管理员", DataScopeType.ALL, "拥有全部权限，数据范围为全部", permissions, null);
        ensureRole("SUPERVISOR", "主管", DataScopeType.TEAM_SUBTREE, "管理本人及下辖汇报链的数据，可添加组长",
                permissions, new String[]{"dashboard:view", "product:read", "product:write", "product:delete",
                        "product:publish", "product:distribute", "shop:read", "shop:write", "shop:distribute",
                        "task:read", "task:retry", "org:read", "user:read", "user:create", "user:manage"});
        ensureRole("TEAM_LEAD", "组长", DataScopeType.TEAM_SUBTREE, "管理本人及下辖组员的数据，可添加组员",
                permissions, new String[]{"dashboard:view", "product:read", "product:write", "product:publish",
                        "product:distribute", "shop:read", "shop:distribute", "task:read", "task:retry", "org:read",
                        "user:read", "user:create", "user:manage"});
        ensureRole("MEMBER", "组员", DataScopeType.SELF, "只能查看和操作自己的、以及上级下发的商品",
                permissions, new String[]{"dashboard:view", "product:read", "product:write", "product:publish",
                        "shop:read", "task:read"});
    }

    private void ensureRole(String code, String name, DataScopeType scope, String description,
                            Map<String, SysPermission> permissions, String[] codes) {
        if (roleRepository.findByCode(code).isPresent()) {
            return;
        }
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setDataScope(scope);
        role.setDescription(description);
        Set<SysPermission> granted = codes == null
                ? new LinkedHashSet<>(permissions.values())
                : new LinkedHashSet<>(Arrays.stream(codes).map(permissions::get).toList());
        role.setPermissions(granted);
        roleRepository.save(role);
    }

    private static final String[][] PERMISSIONS = {
            {"dashboard:view", "查看概览看板", "dashboard"},
            {"product:read", "查看商品", "product"},
            {"product:write", "创建/编辑商品", "product"},
            {"product:publish", "发布/下架商品", "product"},
            {"product:delete", "删除商品", "product"},
            {"product:distribute", "下发商品给下辖成员", "product"},
            {"shop:read", "查看店铺", "shop"},
            {"shop:write", "管理店铺", "shop"},
            {"shop:distribute", "下发店铺给下辖成员", "shop"},
            {"task:read", "查看任务", "task"},
            {"task:retry", "重试任务", "task"},
            {"user:read", "查看用户", "identity"},
            {"user:create", "添加下级账号", "identity"},
            {"user:manage", "启用或停用下辖账号", "identity"},
            {"org:read", "查看组织", "organization"}
    };

    private static String clamp(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
