package com.productwarehouse.identity.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Moderate an existing subordinate account: change the display name and optionally reset
 * the password. Username, role and reporting parent stay immutable so the reporting-chain
 * data scope cannot be silently rewritten by an edit.
 */
public record UpdateUserRequest(
        @NotBlank(message = "成员姓名不能为空")
        @Size(max = 60, message = "成员姓名不能超过 60 个字符")
        String displayName,

        @Size(max = 64, message = "新密码最多 64 个字符")
        @Pattern(regexp = "^$|^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "新密码需为 8-64 位，且同时包含字母和数字；留空表示不修改")
        String password
) {
}
