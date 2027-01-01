package com.productwarehouse.identity.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.identity.api.CreateUserRequest;
import com.productwarehouse.identity.api.UpdateUserRequest;
import com.productwarehouse.identity.api.UserSummaryResponse;
import com.productwarehouse.identity.entity.SysRole;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysRoleRepository;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.organization.repository.SysOrgRepository;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Account management strictly follows the reporting chain.
 * Nothing here can be reached without an authenticated superior holding the matching permission.
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserRepository userRepository;
    private final SysRoleRepository roleRepository;
    private final SysOrgRepository orgRepository;
    private final PasswordEncoder passwordEncoder;
    private final DataScopeService dataScopeService;
    private final HierarchyService hierarchyService;
    private final DirectoryService directoryService;
    private final ProductRepository productRepository;
    private final ShopRepository shopRepository;
    private final PublishTaskRepository publishTaskRepository;
    private final ProductDistributionRepository productDistributionRepository;
    private final ShopDistributionRepository shopDistributionRepository;

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> list(UserPrincipal actor) {
        DataScope scope = dataScopeService.resolve(actor);
        Map<Long, String> orgNames = directoryService.orgNames();
        Map<Long, String> userNames = directoryService.userDisplayNames();
        return userRepository.findAllByOrderByIdAsc().stream()
                .filter(user -> scope.unrestricted() || scope.visibleUserIds().contains(user.getId()))
                .map(user -> toResponse(user, orgNames, userNames))
                .toList();
    }

    @Transactional
    public UserSummaryResponse create(UserPrincipal actor, CreateUserRequest request) {
        String targetRole = nextRoleFor(actor.roles());
        String username = request.username().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsername(username)) {
            throw BusinessException.conflict("用户名已存在");
        }
        SysRole role = roleRepository.findByCode(targetRole)
                .orElseThrow(() -> new IllegalStateException("缺少内置角色: " + targetRole));
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setDisplayName(request.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setOrgId(actor.orgId());
        user.setParentId(actor.id());
        user.setStatus(UserStatus.ACTIVE);
        user.setRoles(new LinkedHashSet<>(Set.of(role)));
        SysUser saved = userRepository.saveAndFlush(user);
        return toResponse(saved, directoryService.orgNames(), directoryService.userDisplayNames());
    }

    @Transactional
    public UserSummaryResponse updateStatus(UserPrincipal actor, Long targetId, UserStatus newStatus) {
        SysUser target = userRepository.findById(targetId)
                .orElseThrow(() -> BusinessException.notFound("成员不存在或无权管理"));
        DataScope scope = dataScopeService.resolve(actor);
        if (target.getId().equals(actor.id())) {
            throw BusinessException.conflict("不能修改自己的账号状态");
        }
        if (hasRole(target, "ADMIN")) {
            throw BusinessException.forbidden("管理员账号不可停用");
        }
        if (!scope.unrestricted() && !scope.visibleUserIds().contains(target.getId())) {
            throw BusinessException.notFound("成员不存在或无权管理");
        }
        if (newStatus == UserStatus.DISABLED) {
            List<SysUser> affected = new ArrayList<>();
            for (Long id : hierarchyService.selfAndDescendantIds(target.getId())) {
                SysUser member = userRepository.findById(id).orElse(null);
                if (member != null) {
                    member.setStatus(UserStatus.DISABLED);
                    // Revoke every token, including tokens of already-disabled descendants:
                    // re-enabling an account must never revive a credential issued before disabling.
                    member.setTokenVersion(member.getTokenVersion() + 1);
                    affected.add(member);
                }
            }
            userRepository.saveAll(affected);
        } else {
            ensureAncestorsActive(target);
            target.setStatus(UserStatus.ACTIVE);
            userRepository.saveAndFlush(target);
        }
        return toResponse(target, directoryService.orgNames(), directoryService.userDisplayNames());
    }

    /** Change a subordinate's display name and optionally reset their password. */
    @Transactional
    public UserSummaryResponse update(UserPrincipal actor, Long targetId, UpdateUserRequest request) {
        SysUser target = loadManageableUser(actor, targetId, "不能修改当前登录账号");
        target.setDisplayName(request.displayName().trim());
        if (request.password() != null && !request.password().isBlank()) {
            target.setPasswordHash(passwordEncoder.encode(request.password()));
            // Password reset is also a credential change: invalidate every previously issued JWT.
            target.setTokenVersion(target.getTokenVersion() + 1);
        }
        SysUser saved = userRepository.saveAndFlush(target);
        return toResponse(saved, directoryService.orgNames(), directoryService.userDisplayNames());
    }

    /**
     * Delete a subordinate account after removing only its own incoming/outgoing grants.
     * Owned business data is never silently deleted or re-owned: the operator must resolve
     * subordinates, products, shops and publish tasks first. The protected admin and the
     * current login are always refused.
     */
    @Transactional
    public void delete(UserPrincipal actor, Long targetId) {
        SysUser target = loadManageableUser(actor, targetId, "不能删除当前登录账号");
        long children = userRepository.countByParentId(targetId);
        if (children > 0) {
            throw BusinessException.conflict("该成员名下仍有 " + children + " 个下级账号，请先删除或处理下级账号");
        }
        long products = productRepository.countByOwnerId(targetId);
        if (products > 0) {
            throw BusinessException.conflict("该成员名下仍有 " + products + " 个商品，请先删除或转移这些商品后再删除账号");
        }
        long shops = shopRepository.countByOwnerId(targetId);
        if (shops > 0) {
            throw BusinessException.conflict("该成员名下仍有 " + shops + " 家店铺，请先删除或转移这些店铺后再删除账号");
        }
        long tasks = publishTaskRepository.countByOwnerId(targetId);
        if (tasks > 0) {
            throw BusinessException.conflict("该成员名下仍有 " + tasks + " 条发布任务，请先处理这些任务后再删除账号");
        }
        productDistributionRepository.deleteByFromUserIdOrToUserId(targetId, targetId);
        shopDistributionRepository.deleteByFromUserIdOrToUserId(targetId, targetId);
        userRepository.delete(target);
        userRepository.flush();
    }

    private SysUser loadManageableUser(UserPrincipal actor, Long targetId, String selfMessage) {
        SysUser target = userRepository.findById(targetId)
                .orElseThrow(() -> BusinessException.notFound("成员不存在或无权管理"));
        if (target.getId().equals(actor.id())) {
            throw BusinessException.conflict(selfMessage);
        }
        if (hasRole(target, "ADMIN")) {
            throw BusinessException.forbidden("管理员账号受保护，不能修改或删除");
        }
        DataScope scope = dataScopeService.resolve(actor);
        if (!scope.unrestricted() && !scope.visibleUserIds().contains(target.getId())) {
            throw BusinessException.notFound("成员不存在或无权管理");
        }
        return target;
    }

    private void ensureAncestorsActive(SysUser target) {
        Set<Long> visited = new HashSet<>();
        Long parentId = target.getParentId();
        while (parentId != null && visited.add(parentId)) {
            Long currentParentId = parentId;
            SysUser parent = userRepository.findById(currentParentId)
                    .orElseThrow(() -> new IllegalStateException("上级账号不存在: " + currentParentId));
            if (parent.getStatus() != UserStatus.ACTIVE) {
                throw BusinessException.conflict("上级账号已停用，请先启用上级账号");
            }
            parentId = parent.getParentId();
        }
    }

    private String nextRoleFor(Set<String> roles) {
        if (roles.contains("ADMIN")) {
            return "SUPERVISOR";
        }
        if (roles.contains("SUPERVISOR")) {
            return "TEAM_LEAD";
        }
        if (roles.contains("TEAM_LEAD")) {
            return "MEMBER";
        }
        throw BusinessException.forbidden("当前角色不能创建账号");
    }

    private boolean hasRole(SysUser user, String code) {
        return user.getRoles().stream().anyMatch(role -> code.equals(role.getCode()));
    }

    private UserSummaryResponse toResponse(SysUser user, Map<Long, String> orgNames, Map<Long, String> userNames) {
        return new UserSummaryResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getOrgId(),
                orgNames.get(user.getOrgId()),
                user.getStatus().name(),
                user.getRoles().stream().map(SysRole::getCode).sorted().toList(),
                user.getParentId(),
                user.getParentId() == null ? null : userNames.get(user.getParentId()),
                user.getCreatedAt());
    }
}
