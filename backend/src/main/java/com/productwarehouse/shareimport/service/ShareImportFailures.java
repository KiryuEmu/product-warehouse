package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import org.springframework.http.HttpStatus;

/**
 * Converts existing user-facing platform errors into stable share-import
 * outcomes. Keep message matching narrow: only adapters in this module call it.
 */
final class ShareImportFailures {

    private ShareImportFailures() {
    }

    static ShareImportResponse fromBusiness(String platform, BusinessException error) {
        String message = error.getMessage() == null || error.getMessage().isBlank()
                ? "暂时无法读取该商品分享链接，请稍后重试"
                : error.getMessage();
        HttpStatus http = error.getStatus();

        if (containsAny(message, "尚未配置", "未配置", "尚未授权", "未授权", "安全验证", "验证码", "登录")
                || http == HttpStatus.UNAUTHORIZED || http == HttpStatus.FORBIDDEN) {
            boolean verification = message.contains("安全验证") || message.contains("验证码");
            return ShareImportResponse.issue(ShareImportStatus.NEEDS_AUTH, platform, message,
                    verification, verification ? "REFRESH_AUTH_SESSION" : "CONFIGURE_SERVER_AUTH");
        }
        if (containsAny(message, "非官方域名", "重定向到了", "不安全", "内网", "标准端口")) {
            return ShareImportResponse.issue(ShareImportStatus.BLOCKED_UNSAFE_TARGET, platform, message,
                    false, "PASTE_PUBLIC_PRODUCT_LINK");
        }
        if (containsAny(message, "格式不正确", "重定向次数过多", "无效的重定向", "仅支持")) {
            return ShareImportResponse.issue(ShareImportStatus.INVALID_LINK, platform, message,
                    false, "PASTE_PUBLIC_PRODUCT_LINK");
        }
        if (http == HttpStatus.TOO_MANY_REQUESTS || containsAny(message, "HTTP 429", "访问过于频繁", "稍后再试")) {
            return ShareImportResponse.issue(ShareImportStatus.RATE_LIMITED, platform, message,
                    true, "RETRY_LATER");
        }
        if (containsAny(message, "结构已变化", "未返回可识别", "未返回商品", "未返回可识别的商品", "页面结构")) {
            return ShareImportResponse.issue(ShareImportStatus.UPSTREAM_CHANGED, platform, message,
                    false, "UPDATE_SERVER_ADAPTER");
        }
        boolean transientFailure = http == HttpStatus.GATEWAY_TIMEOUT || http == HttpStatus.BAD_GATEWAY
                || http == HttpStatus.SERVICE_UNAVAILABLE
                || containsAny(message, "超时", "无法连接", "被中断", "HTTP 5");
        return ShareImportResponse.issue(ShareImportStatus.CONTENT_UNAVAILABLE, platform, message,
                transientFailure, transientFailure ? "RETRY_LATER" : "IMPORT_MANUALLY");
    }

    private static boolean containsAny(String message, String... needles) {
        for (String needle : needles) {
            if (message.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
