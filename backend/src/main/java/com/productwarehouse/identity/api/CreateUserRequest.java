package com.productwarehouse.identity.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Only a superior may add an account; the target role is derived from the creator's role:
 * ADMIN creates SUPERVISOR, SUPERVISOR creates TEAM_LEAD, TEAM_LEAD creates MEMBER.
 */
public record CreateUserRequest(
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_.-]{2,31}$",
                message = "用户名需以字母开头，长度 3-32 位，仅支持字母、数字、下划线、点和短横线")
        String username,

        @NotBlank(message = "成员姓名不能为空")
        @Size(max = 60, message = "成员姓名不能超过 60 个字符")
        String displayName,

        @NotBlank(message = "初始密码不能为空")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "初始密码需为 8-64 位，且同时包含字母和数字")
        String password
) {
}
