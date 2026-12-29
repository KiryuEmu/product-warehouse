package com.productwarehouse.media.dto;

import java.util.Locale;

/**
 * Link-based sourcing and keyword-based sourcing deliberately have separate
 * platform sets: Douyin/WeChat publish flows are unrelated to these two open
 * platform search APIs.
 */
public enum HotSearchPlatform {
    KUAISHOU("快手小店", "快手小店开放平台"),
    PINDUODUO("拼多多", "拼多多开放平台");

    private final String label;
    private final String provider;

    HotSearchPlatform(String label, String provider) {
        this.label = label;
        this.provider = provider;
    }

    public String label() {
        return label;
    }

    public String provider() {
        return provider;
    }

    public static HotSearchPlatform parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
