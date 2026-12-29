package com.productwarehouse.identity.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.identity.api.CurrentUserResponse;
import com.productwarehouse.identity.api.LoginRequest;
import com.productwarehouse.identity.api.LoginResponse;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.security.IssuedToken;
import com.productwarehouse.security.JwtService;
import com.productwarehouse.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserRepository userRepository;
    private final UserAccountService userAccountService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties properties;

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        if (properties.getNetwork().isEnabled()) {
            throw BusinessException.forbidden("当前为局域网模式，请使用网络账号登录");
        }
        SysUser user = userRepository.findByUsername(request.username().trim()).orElse(null);
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw BusinessException.unauthorized("用户名或密码错误");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw BusinessException.forbidden("账号已停用");
        }
        UserPrincipal principal = userAccountService.toPrincipal(user);
        IssuedToken token = jwtService.issue(principal);
        return new LoginResponse(token.value(), "Bearer", token.expiresInSeconds(), CurrentUserResponse.from(principal));
    }
}
