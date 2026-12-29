package com.productwarehouse.identity.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.identity.service.AuthService;
import com.productwarehouse.network.service.NetworkService;
import com.productwarehouse.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "认证", description = "登录与当前用户信息")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final NetworkService networkService;

    @Operation(summary = "账号密码登录，返回 JWT 与当前用户")
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok(networkService.isEnabled() ? networkService.login(request) : authService.login(request));
    }

    @Operation(summary = "查询当前登录用户、角色、权限与数据范围")
    @GetMapping("/me")
    public ApiResponse<CurrentUserResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(CurrentUserResponse.from(principal));
    }
}
