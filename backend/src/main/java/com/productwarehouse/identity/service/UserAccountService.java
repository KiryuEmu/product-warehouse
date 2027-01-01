package com.productwarehouse.identity.service;

import com.productwarehouse.identity.entity.DataScopeType;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.organization.entity.SysOrg;
import com.productwarehouse.organization.repository.SysOrgRepository;
import com.productwarehouse.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserAccountService {

    private final SysUserRepository userRepository;
    private final SysOrgRepository orgRepository;

    @Transactional(readOnly = true)
    public UserPrincipal loadPrincipal(String username, long tokenVersion) {
        SysUser user = requireActiveUser(username);
        if (user.getTokenVersion() != tokenVersion) {
            throw new BadCredentialsException("登录凭据已失效，请重新登录");
        }
        return toPrincipal(user);
    }

    /** Internal/test helper; bearer tokens must use the version-checking overload above. */
    @Transactional(readOnly = true)
    public UserPrincipal loadPrincipal(String username) {
        return toPrincipal(requireActiveUser(username));
    }

    private SysUser requireActiveUser(String username) {
        SysUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("用户不存在"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new DisabledException("账号已停用");
        }
        return user;
    }

    @Transactional(readOnly = true)
    public UserPrincipal toPrincipal(SysUser user) {
        SysOrg org = orgRepository.findById(user.getOrgId())
                .orElseThrow(() -> new IllegalStateException("用户所属组织不存在: " + user.getOrgId()));
        Set<String> roleCodes = new LinkedHashSet<>();
        Set<String> permissionCodes = new LinkedHashSet<>();
        Set<DataScopeType> dataScopes = new LinkedHashSet<>();
        user.getRoles().forEach(role -> {
            roleCodes.add(role.getCode());
            dataScopes.add(role.getDataScope());
            role.getPermissions().forEach(permission -> permissionCodes.add(permission.getCode()));
        });
        return new UserPrincipal(user.getId(), user.getUsername(), user.getDisplayName(),
                org.getId(), org.getName(), org.getPath(), Set.copyOf(roleCodes),
                Set.copyOf(permissionCodes), Set.copyOf(dataScopes), user.getTokenVersion());
    }
}
