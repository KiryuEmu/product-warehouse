package com.productwarehouse.platform.adapter;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.platform.spi.DelistCommand;
import com.productwarehouse.platform.spi.PlatformPublishResult;
import com.productwarehouse.platform.spi.PublishCommand;
import com.productwarehouse.platform.wechat.WeChatProductSyncService;
import org.springframework.stereotype.Component;

/**
 * 微信小店适配器：已保存稳定版凭据的店铺走官方商品接口，其余店铺仍走 MOCK 模板。
 */
@Component
public class WechatPlatformAdapter extends AbstractMockPlatformAdapter {

    private final WeChatProductSyncService wechatProductSyncService;

    public WechatPlatformAdapter(AppProperties appProperties, WeChatProductSyncService wechatProductSyncService) {
        super(appProperties);
        this.wechatProductSyncService = wechatProductSyncService;
    }

    @Override
    public PlatformType platform() {
        return PlatformType.WECHAT;
    }

    @Override
    public PlatformPublishResult publish(PublishCommand command) {
        if (!wechatProductSyncService.hasCredential(command.shop().shopId())) {
            return super.publish(command);
        }
        return wechatProductSyncService.publishTask(command.shop().shopId(), command.product().id());
    }

    @Override
    public PlatformPublishResult delist(DelistCommand command) {
        if (!wechatProductSyncService.hasCredential(command.shop().shopId())) {
            return super.delist(command);
        }
        return wechatProductSyncService.delistTask(
                command.shop().shopId(), command.productId(), command.platformProductId());
    }
}
