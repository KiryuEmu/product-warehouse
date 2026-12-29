package com.productwarehouse.platform.adapter;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import org.springframework.stereotype.Component;

/**
 * 抖音小店适配器（模板占位，仅支持 mock）。接入官方开放平台时替换为真实 SDK 调用。
 */
@Component
public class DouyinPlatformAdapter extends AbstractMockPlatformAdapter {

    public DouyinPlatformAdapter(AppProperties appProperties) {
        super(appProperties);
    }

    @Override
    public PlatformType platform() {
        return PlatformType.DOUYIN;
    }
}
