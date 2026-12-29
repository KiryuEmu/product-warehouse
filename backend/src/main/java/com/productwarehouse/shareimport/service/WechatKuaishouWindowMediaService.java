package com.productwarehouse.shareimport.service;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.GoodsMediaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adds real main images, detail images and videos to a window-captured product
 * by locating the original CDN URLs in the same machine's WeChat WebView cache
 * and downloading them through the existing Goods media pipeline (SSRF,
 * redirect, size and file-magic checks stay in GoodsMediaService).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatKuaishouWindowMediaService {

    private static final int MAX_IMAGES = 50;
    private static final int MAX_VIDEOS = 5;

    private final AppProperties properties;
    private final WechatWebViewCacheMediaLocator mediaLocator;
    private final GoodsMediaService goodsMediaService;

    public HotLinkProduct attach(HotLinkProduct base, String pageProductId, String pageSellerId) {
        Integer expectedSlots = integerAttribute(base.attributes().get("页面图片数"));
        WechatWebViewCacheMediaLocator.LocatedMedia located = mediaLocator.locate(pageSellerId, expectedSlots);
        List<String> warnings = new ArrayList<>(base.warnings());
        warnings.addAll(located.warnings());

        List<String> mainImages = new ArrayList<>(located.mainImageUrls());
        List<String> detailImages = new ArrayList<>(located.detailImageUrls());
        List<String> videos = new ArrayList<>(located.videoUrls());
        if (mainImages.size() > MAX_IMAGES) {
            warnings.add("主图数量超过 " + MAX_IMAGES + " 张上限，仅处理前 " + MAX_IMAGES + " 张。");
            mainImages = new ArrayList<>(mainImages.subList(0, MAX_IMAGES));
        }
        int remainingImages = Math.max(0, MAX_IMAGES - mainImages.size());
        if (detailImages.size() > remainingImages) {
            warnings.add("图片总数超过 " + MAX_IMAGES + " 张上限，仅处理前 " + remainingImages + " 张详情图。");
            detailImages = new ArrayList<>(detailImages.subList(0, remainingImages));
        }
        if (videos.size() > MAX_VIDEOS) {
            warnings.add("视频数量超过 " + MAX_VIDEOS + " 个上限，仅处理前 " + MAX_VIDEOS + " 个。");
            videos = new ArrayList<>(videos.subList(0, MAX_VIDEOS));
        }

        String mainImageUrl = mainImages.isEmpty() ? null : mainImages.get(0);
        Map<String, Object> attributes = new LinkedHashMap<>(base.attributes());
        if (located.hasAny()) {
            attributes.put("媒体来源", "微信 WebView 缓存定位，快手 CDN 原文件");
        }
        HotLinkProduct withMediaUrls = copy(base, mainImageUrl, detailImages, videos, attributes, warnings,
                base.goodsFolder(), base.assets(), base.downloadWarnings());

        if (!located.hasAny()) {
            if (located.warnings().isEmpty()) {
                warnings.add("本次未自动下载主图、详情图或视频；请确认商品详情页的图片/视频已加载后重试，或人工补充素材。");
            }
            return copy(withMediaUrls, mainImageUrl, detailImages, videos, attributes, warnings,
                    base.goodsFolder(), base.assets(), base.downloadWarnings());
        }
        if (!properties.getGoods().isDownloadEnabled() || goodsMediaService == null) {
            warnings.add("素材下载已在服务端关闭（APP_GOODS_DOWNLOAD_ENABLED=false），未保存到 Goods；已回传找到的媒体地址供人工处理。");
            return copy(withMediaUrls, mainImageUrl, detailImages, videos, attributes, warnings,
                    base.goodsFolder(), base.assets(), base.downloadWarnings());
        }

        List<GoodsMediaService.MediaRequest> requests = new ArrayList<>();
        for (String url : mainImages) {
            requests.add(new GoodsMediaService.MediaRequest("IMAGE", "MAIN", url));
        }
        for (String url : detailImages) {
            requests.add(new GoodsMediaService.MediaRequest("IMAGE", "DETAIL", url));
        }
        for (String url : videos) {
            requests.add(new GoodsMediaService.MediaRequest("VIDEO", "VIDEO", url));
        }
        try {
            HotLinkProduct downloaded = goodsMediaService.downloadWithRoles(withMediaUrls, requests);
            List<HotLinkAsset> assets = downloaded.assets() == null ? List.of() : downloaded.assets();
            long savedImages = assets.stream().filter(a -> "IMAGE".equals(a.kind())).count();
            long savedVideos = assets.stream().filter(a -> "VIDEO".equals(a.kind())).count();
            log.info("WeChat Kuaishou window media located={} images={} videos={} savedImages={} savedVideos={} folder={}",
                    located.hasAny(), requests.size() - videos.size(), videos.size(), savedImages, savedVideos,
                    downloaded.goodsFolder());
            if (assets.isEmpty() && downloaded.downloadWarnings() != null && downloaded.downloadWarnings().isEmpty()) {
                List<String> extra = new ArrayList<>(downloaded.warnings());
                extra.add("素材地址已找到，但未能保存到 Goods；请稍后重试或人工补充素材。");
                return copy(downloaded, downloaded.mainImageUrl(), downloaded.detailImages(), downloaded.videoUrls(),
                        downloaded.attributes(), extra, downloaded.goodsFolder(), downloaded.assets(), downloaded.downloadWarnings());
            }
            return downloaded;
        } catch (RuntimeException ex) {
            log.warn("WeChat Kuaishou window media download failed: {}", ex.getClass().getSimpleName());
            warnings.add("主图/详情图/视频保存到 Goods 失败，请稍后重试或在表单手工补充素材。");
            return copy(withMediaUrls, mainImageUrl, detailImages, videos, attributes, warnings,
                    base.goodsFolder(), base.assets(), base.downloadWarnings());
        }
    }

    private static Integer integerAttribute(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text && text.matches("\\d{1,4}")) {
            return Integer.valueOf(text);
        }
        return null;
    }

    private static HotLinkProduct copy(HotLinkProduct base, String mainImageUrl, List<String> detailImages,
                                       List<String> videoUrls, Map<String, Object> attributes, List<String> warnings,
                                       String goodsFolder, List<HotLinkAsset> assets, List<String> downloadWarnings) {
        return new HotLinkProduct(base.platform(), base.platformLabel(), base.provider(), base.dataSource(),
                base.sourceUrl(), base.externalId(), base.title(), base.listingTitle(), base.shopName(), base.brand(),
                base.categoryName(), base.description(), base.price(), mainImageUrl, detailImages, videoUrls,
                attributes, warnings, base.resolvedAt(), goodsFolder, assets, downloadWarnings);
    }
}
