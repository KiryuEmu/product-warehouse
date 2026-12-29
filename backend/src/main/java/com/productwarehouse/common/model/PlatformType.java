package com.productwarehouse.common.model;

import lombok.Getter;

/**
 * Supported third-party shops. Labels are user-facing Chinese display names.
 */
@Getter
public enum PlatformType {
    DOUYIN("抖音小店"),
    WECHAT("微信小店"),
    KUAISHOU("快手小店");

    private final String label;

    PlatformType(String label) {
        this.label = label;
    }
}
