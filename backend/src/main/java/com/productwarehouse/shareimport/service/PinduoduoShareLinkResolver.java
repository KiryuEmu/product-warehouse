package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.GoodsMediaService;
import com.productwarehouse.media.service.PinduoduoProductSearchClient;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.spi.ShareLinkResolver;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;

/** Reuses the authenticated mobile-storefront reader and saves real assets to Goods. */
@Component
public class PinduoduoShareLinkResolver implements ShareLinkResolver {

    private static final String PLATFORM = "PINDUODUO";

    private final PinduoduoProductSearchClient client;
    private final GoodsMediaService goodsMediaService;
    private final AppProperties properties;

    public PinduoduoShareLinkResolver(PinduoduoProductSearchClient client,
                                      GoodsMediaService goodsMediaService,
                                      AppProperties properties) {
        this.client = client;
        this.goodsMediaService = goodsMediaService;
        this.properties = properties;
    }

    @Override
    public String platform() {
        return PLATFORM;
    }

    @Override
    public boolean supports(URI target) {
        return target != null && PinduoduoProductSearchClient.isPinduoduoHost(target.getHost());
    }

    @Override
    public ShareImportResponse resolve(URI target) {
        try {
            HotLinkProduct product = client.resolveProductLink(target.toASCIIString());
            if (properties.getGoods().isDownloadEnabled() && goodsMediaService != null) {
                product = goodsMediaService.download(product);
            }
            return resolved(product);
        } catch (BusinessException ex) {
            return ShareImportFailures.fromBusiness(PLATFORM, ex);
        }
    }

    private static ShareImportResponse resolved(HotLinkProduct product) {
        List<?> assets = product.assets() == null ? List.of() : product.assets();
        long images = assets.stream()
                .filter(asset -> asset instanceof com.productwarehouse.media.dto.HotLinkAsset hot && "IMAGE".equals(hot.kind()))
                .count();
        long videos = assets.stream()
                .filter(asset -> asset instanceof com.productwarehouse.media.dto.HotLinkAsset hot && "VIDEO".equals(hot.kind()))
                .count();
        String message = assets.isEmpty()
                ? "已读取拼多多商品信息；页面未提供可下载的图片或视频，已保留来源地址，请在表单中核对或补充素材"
                : "已读取拼多多商品信息并保存 " + images + " 张图片、" + videos + " 个视频到 Goods/"
                + (product.goodsFolder() == null ? "" : product.goodsFolder());
        return ShareImportResponse.resolved(PLATFORM, message, product);
    }
}
