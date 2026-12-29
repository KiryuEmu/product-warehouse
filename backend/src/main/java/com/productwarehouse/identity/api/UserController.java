package com.productwarehouse.identity.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.identity.service.UserService;
import com.productwarehouse.network.service.NetworkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "人员与账号", description = "逐级开户、汇报链内成员查询与账号启停")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final NetworkService networkService;

    @Operation(summary = "查询可见成员：管理员看全部，主管/组长看本人及下辖成员")
    @GetMapping
    @PreAuthorize("hasAuthority('user:read')")
    public ApiResponse<List<UserSummaryResponse>> list(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.isEnabled() ? networkService.listUsers(actor) : userService.list(actor));
    }

    @Operation(summary = "由上一级添加下级账号（管理员→主管，主管→组长，组长→组员）")
    @PostMapping
    @PreAuthorize("hasAuthority('user:create')")
    public ApiResponse<UserSummaryResponse> create(@AuthenticationPrincipal UserPrincipal actor,
                                                   @Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.ok(networkService.isEnabled()
                ? networkService.createUser(actor, request) : userService.create(actor, request));
    }

    @Operation(summary = "启用或停用下辖账号；停用会级联至全部下辖成员")
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('user:manage')")
    public ApiResponse<UserSummaryResponse> updateStatus(@AuthenticationPrincipal UserPrincipal actor,
                                                         @PathVariable Long id,
                                                         @Valid @RequestBody UpdateUserStatusRequest request) {
        return ApiResponse.ok(networkService.isEnabled()
                ? networkService.updateStatus(actor, id, request.status())
                : userService.updateStatus(actor, id, request.status()));
    }

    @Operation(summary = "修改下辖成员资料：姓名与可选密码重置（单机模式）")
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('user:manage')")
    public ApiResponse<UserSummaryResponse> update(@AuthenticationPrincipal UserPrincipal actor,
                                                   @PathVariable Long id,
                                                   @Valid @RequestBody UpdateUserRequest request) {
        if (networkService.isEnabled()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "局域网模式的账号资料由网络目录管理，请在认证助手/网络管理端处理");
        }
        return ApiResponse.ok(userService.update(actor, id, request));
    }

    @Operation(summary = "删除下辖成员账号（不能删除管理员/自己；有下级或名下资产时拒绝）")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('user:manage')")
    public ApiResponse<Void> delete(@AuthenticationPrincipal UserPrincipal actor, @PathVariable Long id) {
        if (networkService.isEnabled()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "局域网模式的账号由网络目录管理，请在认证助手/网络管理端处理");
        }
        userService.delete(actor, id);
        return ApiResponse.ok();
    }
}
