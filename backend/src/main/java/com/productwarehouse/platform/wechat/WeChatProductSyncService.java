package com.productwarehouse.platform.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.media.service.GoodsMediaService;
import com.productwarehouse.media.service.MediaStorageService;
import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.platform.spi.PlatformPublishResult;
import com.productwarehouse.platform.wechat.WeChatProductApiClient.ApiResponse;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.publish.entity.ListingStatus;
import com.productwarehouse.publish.entity.ProductListing;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Keeps warehouse products and configured WeChat Shop shops in step.
 *
 * <p>Only active WECHAT shops with a saved stable-token credential enter this path. Douyin,
 * Kuaishou and unconfigured WeChat shops keep using the original mock adapters. A system
 * create/update is pushed immediately (WeChat draft; listing=0), delete removes the remote
 * product, and the explicit "publish / delist" task flow calls the adapter's real branch.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeChatProductSyncService {

    private static final String ADD_PATH = "/channels/ec/product/add";
    private static final String UPDATE_PATH = "/channels/ec/product/update";
    private static final String GET_PATH = "/channels/ec/product/get";
    private static final String DELETE_PATH = "/channels/ec/product/delete";
    private static final String LISTING_PATH = "/channels/ec/product/listing";
    private static final String DELISTING_PATH = "/channels/ec/product/delisting";
    private static final String VIDEO_INIT_PATH = "/shop/ec/basics/video/initupload";
    private static final String VIDEO_FINISH_PATH = "/shop/ec/basics/video/finishupload";
    private static final String VIDEO_PLAY_PATH = "/shop/ec/basics/video/getplayinfo";
    private static final int VIDEO_SCENE_PRODUCT = 162;
    /** Official product-video limit for scene_type=162. */
    private static final long MAX_PRODUCT_VIDEO_BYTES = 500L * 1024 * 1024;
    /**
     * uploadpart accepts 1-2 MB of content per request; the last part may be smaller.
     * Keep one MiB of file data per request: the multipart envelope also counts toward
     * WeChat's request-size limit, so a 2 MiB file chunk plus the envelope is rejected
     * with errcode 45002 "content size out of limit".
     */
    private static final int VIDEO_PART_BYTES = 1024 * 1024;
    private static final int VIDEO_PLAY_MAX_ATTEMPTS = 20;
    private static final long VIDEO_PLAY_INTERVAL_MS = 1500L;
    private static final Set<Integer> TOKEN_ERRORS = Set.of(40001, 40014, 42001);
    private static final Set<Integer> AUDIT_RUNNING_ERRORS = Set.of(10020047, 10020049);
    private static final int PRODUCT_NOT_FOUND = 10020052;
    private static final int PRODUCT_NOT_LISTED = 10020065;

    private final ShopRepository shopRepository;
    private final ShopWeChatCredentialRepository credentialRepository;
    private final ProductRepository productRepository;
    private final ProductListingRepository listingRepository;
    private final MediaStorageService mediaStorageService;
    private final GoodsMediaService goodsMediaService;
    private final WeChatAccessTokenProvider tokenProvider;
    private final WeChatProductApiClient apiClient;

    public boolean hasCredential(Long shopId) {
        return credentialRepository.findByShopId(shopId).isPresent();
    }

    /**
     * Pushes the draft to every configured WeChat shop allowed by sourceShopId. In ASYNC mode
     * this runs inside the outbox worker transaction after the user's save has committed;
     * SYNC mode keeps the legacy immediate-confirmation semantics.
     */
    public void syncOnSave(Product product) {
        validateOnSave(product);
        for (Shop shop : configuredShops()) {
            // A product configured from one account's live catalogue (templates/addresses are
            // account-specific) is only saved to that chosen shop. Historical payloads without
            // sourceShopId keep the previous fan-out behaviour.
            if (hasSourceShop(product) && !sourceShopId(product).equals(shop.getId())) {
                continue;
            }
            ProductListing listing = listingRepository
                    .findByShopIdAndProductId(shop.getId(), product.getId())
                    .orElseGet(() -> newListing(shop.getId(), product.getId()));
            boolean hasRemote = hasRealPlatformId(listing.getPlatformProductId());
            try {
                // A real listing in ON_SALE state means the user has already submitted it.
                // Editing it updates the draft and re-submits it for review in one call, so
                // the online product converges to the warehouse data after WeChat approval.
                boolean resubmit = hasRemote && listing.getStatus() == ListingStatus.ON_SALE;
                PushResult result = push(shop.getId(), product, listing, hasRemote, resubmit);
                listing.setPlatformProductId(result.platformProductId());
                listing.setSkuMap(result.skuMap());
                // ADD always creates a remote draft. That also applies when a legacy MOCK
                // listing was ON_SALE: its mock state must not masquerade as an online
                // WeChat product until a real publish task submits it for review.
                if (!hasRemote) {
                    listing.setStatus(ListingStatus.OFF_SALE);
                }
                listing.setLastSyncedAt(Instant.now());
                listing.setLastSyncAction(resubmit ? "UPDATE_LISTING" : hasRemote ? "UPDATE" : "ADD");
                listing.setLastSyncError(null);
                listingRepository.saveAndFlush(listing);
            } catch (PlatformApiException ex) {
                String message = truncate(ex.getMessage(), 1000);
                log.warn("WeChat product sync failed (shop={}, product={}): {}", shop.getId(), product.getId(), message);
                throw new PlatformApiException("微信小店同步失败：" + message);
            }
        }
    }

    /**
     * Cheap checks which must reject the local save before it commits, even in ASYNC mode.
     * Rebinding an already synchronized product would leave a real listing orphaned.
     */
    public void validateOnSave(Product product) {
        Long sourceShopId = sourceShopId(product);
        if (sourceShopId != null) {
            assertNoRemoteProductInAnotherShop(product, sourceShopId);
        }
    }

    private static boolean hasSourceShop(Product product) {
        return sourceShopId(product) != null;
    }

    private static Long sourceShopId(Product product) {
        return longValue(product.getWechatInfo() == null ? null : product.getWechatInfo().get("sourceShopId"));
    }

    /**
     * A product uses the templates, addresses and rules of one WeChat account. Rebinding it
     * would silently stop updating a real remote product (or leave an orphan draft in the old
     * shop), so require the user to keep the account or create a new product instead.
     */
    private void assertNoRemoteProductInAnotherShop(Product product, Long sourceShopId) {
        for (ProductListing listing : listingRepository.findByProductId(product.getId())) {
            if (sourceShopId.equals(listing.getShopId()) || !hasRealPlatformId(listing.getPlatformProductId())) {
                continue;
            }
            Shop shop = shopRepository.findById(listing.getShopId()).orElse(null);
            if (shop == null || shop.getPlatform() != PlatformType.WECHAT) {
                continue;
            }
            throw new PlatformApiException("该商品已同步到微信小店「" + shop.getName()
                    + "」，不能直接更换应用账号；本次修改已取消。要使用其他账号，请新建商品；原远端商品仍可在该店铺管理。");
        }
    }

    /** True when at least one WECHAT listing points to a real (non-mock) remote product. */
    public boolean hasRealListing(Long productId) {
        for (ProductListing listing : listingRepository.findByProductId(productId)) {
            if (!hasRealPlatformId(listing.getPlatformProductId())) {
                continue;
            }
            Shop shop = shopRepository.findById(listing.getShopId()).orElse(null);
            if (shop != null && shop.getPlatform() == PlatformType.WECHAT) {
                return true;
            }
        }
        return false;
    }

    /** Called before the local product is deleted. Real remote products are removed first. */
    public void syncOnDelete(Long productId) {
        // Preflight every shop before the first remote call. A missing credential in a
        // second shop must not leave the first shop deleted while the local product remains.
        List<RemoteProduct> targets = new ArrayList<>();
        for (ProductListing listing : listingRepository.findByProductId(productId)) {
            if (!hasRealPlatformId(listing.getPlatformProductId())) {
                continue;
            }
            Shop shop = shopRepository.findById(listing.getShopId()).orElse(null);
            if (shop == null || shop.getPlatform() != PlatformType.WECHAT) {
                continue;
            }
            if (credentialRepository.findByShopId(shop.getId()).isEmpty()) {
                throw new PlatformApiException("微信小店「" + shop.getName()
                        + "」的凭据不可用，无法删除远端商品，本次未删除本地商品");
            }
            targets.add(new RemoteProduct(shop.getId(), listing.getPlatformProductId()));
        }
        for (RemoteProduct target : targets) {
            try {
                deleteRemote(target.shopId(), target.platformProductId());
            } catch (PlatformApiException ex) {
                log.warn("WeChat product delete failed (shop={}, product={}): {}",
                        target.shopId(), productId, ex.getMessage());
                throw new PlatformApiException("微信小店删除失败：" + ex.getMessage());
            }
        }
    }

    /**
     * Real branch of WechatPlatformAdapter.publish: sync fields and submit for listing.
     * The transaction keeps the aggregate (SKUs, JSON fields) attached while WeChat image
     * uploads run; a failure rolls back the local sync bookkeeping so the task can retry.
     */
    @Transactional
    public PlatformPublishResult publishTask(Long shopId, Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new PlatformApiException("商品不存在，无法同步到微信小店"));
        ProductListing listing = listingRepository.findByShopIdAndProductId(shopId, productId)
                .orElseGet(() -> newListing(shopId, productId));
        boolean hasRemote = hasRealPlatformId(listing.getPlatformProductId());
        try {
            PushResult result = push(shopId, product, listing, hasRemote, true);
            listing.setPlatformProductId(result.platformProductId());
            listing.setSkuMap(result.skuMap());
            listing.setStatus(ListingStatus.ON_SALE);
            listing.setLastSyncedAt(Instant.now());
            listing.setLastSyncAction(hasRemote ? "UPDATE_LISTING" : "ADD_LISTING");
            listing.setLastSyncError(null);
            listingRepository.saveAndFlush(listing);
            return new PlatformPublishResult(result.platformProductId(),
                    "已写入微信小店草稿并提交上架审核（listing=1），审核结果以微信小店后台为准。",
                    result.skuMap());
        } catch (PlatformApiException ex) {
            listing.setLastSyncError(truncate(ex.getMessage(), 1000));
            listingRepository.saveAndFlush(listing);
            throw ex;
        }
    }

    public PlatformPublishResult delistTask(Long shopId, Long productId, String platformProductId) {
        try {
            ApiResponse response = withToken(shopId, token -> apiClient.postJson(token, DELISTING_PATH,
                    Map.of("product_id", platformProductId)));
            if (!response.success() && AUDIT_RUNNING_ERRORS.contains(response.errCode())) {
                // A listing submitted for the first time may still be under review, in which
                // case WeChat asks the caller to withdraw that review before delisting.
                cancelAudit(shopId, platformProductId);
                response = withToken(shopId, token -> apiClient.postJson(token, DELISTING_PATH,
                        Map.of("product_id", platformProductId)));
                if (!response.success() && response.errCode() == PRODUCT_NOT_LISTED) {
                    response = new ApiResponse(true, 0, "ok", response.body());
                }
            }
            ensureSuccess(response, "下架商品");
            listingRepository.findByShopIdAndProductId(shopId, productId).ifPresent(listing -> {
                listing.setStatus(ListingStatus.OFF_SALE);
                listing.setLastSyncedAt(Instant.now());
                listing.setLastSyncAction("DELISTING");
                listing.setLastSyncError(null);
                listingRepository.save(listing);
            });
            return new PlatformPublishResult(platformProductId, "已在微信小店下架商品", Map.of());
        } catch (PlatformApiException ex) {
            listingRepository.findByShopIdAndProductId(shopId, productId).ifPresent(listing -> {
                listing.setLastSyncError(truncate(ex.getMessage(), 1000));
                listingRepository.save(listing);
            });
            throw ex;
        }
    }

    private PushResult push(Long shopId, Product product, ProductListing listing,
                            boolean updating, boolean submitListing) {
        Map<String, Object> info = product.getWechatInfo() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(product.getWechatInfo());
        List<String> headSources = distinctNonBlank(stringList(info.get("headImages")));
        if (headSources.isEmpty()) {
            List<String> fallback = new ArrayList<>();
            if (StringUtils.hasText(product.getMainImageUrl())) {
                fallback.add(product.getMainImageUrl());
            }
            if (product.getImages() != null) {
                fallback.addAll(product.getImages());
            }
            headSources = distinctNonBlank(fallback);
        }
        if (headSources.size() < 3) {
            throw new PlatformApiException("微信小店商品主图至少需要 3 张不重复图片，当前仅 "
                    + headSources.size() + " 张，请先在微信商品资料中补充主图");
        }
        if (headSources.size() > 9) {
            throw new PlatformApiException("微信小店商品主图最多 9 张，当前 " + headSources.size() + " 张");
        }

        List<String> categoryIds = distinctNonBlank(stringList(info.get("categoryIds")));
        if (categoryIds.isEmpty() || categoryIds.size() > 10) {
            throw new PlatformApiException("请从微信小店类目树选择完整类目（从一级类目到末级叶子类目）");
        }
        if (product.getSkus() == null || product.getSkus().isEmpty()) {
            throw new PlatformApiException("微信小店商品至少需要 1 个 SKU");
        }

        String title = valueText(info.get("title"));
        if (!StringUtils.hasText(title)) {
            title = StringUtils.hasText(product.getListingTitle()) ? product.getListingTitle().trim()
                    : product.getTitle().trim();
        }
        if (title.length() > 60) {
            throw new PlatformApiException("微信小店商品标题不能超过 60 字符，当前 " + title.length() + " 字符");
        }
        String shortTitle = valueText(info.get("shortTitle"));
        if (shortTitle.length() > 20) {
            throw new PlatformApiException("微信小店商品短标题不能超过 20 字符，当前 " + shortTitle.length() + " 字符");
        }

        // Official image URLs are scoped to the appid that uploaded them. Keep a separate
        // source-URL -> official-URL cache per shop so several WeChat shops never share them.
        Map<String, Object> cachesByShop = new LinkedHashMap<>();
        if (info.get("_uploadedImagesByShop") instanceof Map<?, ?> existingCaches) {
            existingCaches.forEach((key, value) -> {
                if (key != null && value != null) {
                    cachesByShop.put(String.valueOf(key), value);
                }
            });
        }
        Map<String, String> imageCache = new LinkedHashMap<>();
        if (cachesByShop.get(String.valueOf(shopId)) instanceof Map<?, ?> rawCache) {
            rawCache.forEach((key, value) -> {
                if (key != null && value != null) {
                    imageCache.put(String.valueOf(key), String.valueOf(value));
                }
            });
        }
        List<String> officialHeadImages = new ArrayList<>();
        for (String source : headSources) {
            officialHeadImages.add(uploadOrReuse(shopId, source, imageCache));
        }
        List<String> descSources = distinctNonBlank(stringList(info.get("descriptionImages")));
        if (descSources.isEmpty()) {
            descSources = headSources;
        }
        if (descSources.size() > 50) {
            throw new PlatformApiException("微信小店商品详情图片最多 50 张，当前 " + descSources.size() + " 张");
        }
        List<String> officialDescImages = new ArrayList<>();
        for (String source : descSources) {
            officialDescImages.add(uploadOrReuse(shopId, source, imageCache));
        }
        cachesByShop.put(String.valueOf(shopId), imageCache);
        info.remove("_uploadedImages");
        info.put("_uploadedImagesByShop", cachesByShop);

        // A product can carry one header video. WeChat's getplayinfo URL is temporary, so
        // retain the stable upload key (per shop, per local source) and request a fresh
        // URL whenever the product is saved again.
        Map<String, Object> videoCachesByShop = new LinkedHashMap<>();
        if (info.get("_uploadedVideosByShop") instanceof Map<?, ?> existingVideoCaches) {
            existingVideoCaches.forEach((key, value) -> {
                if (key != null && value != null) {
                    videoCachesByShop.put(String.valueOf(key), value);
                }
            });
        }
        Map<String, Object> videoCache = new LinkedHashMap<>();
        if (videoCachesByShop.get(String.valueOf(shopId)) instanceof Map<?, ?> rawVideoCache) {
            rawVideoCache.forEach((key, value) -> {
                if (key != null && value != null) {
                    videoCache.put(String.valueOf(key), value);
                }
            });
        }
        String videoSource = valueText(product.getPromoVideoUrl());
        String officialVideoUrl = "";
        if (StringUtils.hasText(videoSource)) {
            officialVideoUrl = uploadVideoOrReuse(shopId, videoSource, videoCache);
            if (StringUtils.hasText(officialVideoUrl)) {
                videoCachesByShop.put(String.valueOf(shopId), videoCache);
            }
        } else {
            videoCache.clear();
            videoCachesByShop.remove(String.valueOf(shopId));
        }
        if (videoCachesByShop.isEmpty()) {
            info.remove("_uploadedVideosByShop");
        } else {
            info.put("_uploadedVideosByShop", videoCachesByShop);
        }
        product.setWechatInfo(info);

        LinkedHashMap<String, Object> payload = new LinkedHashMap<>();
        if (updating) {
            payload.put("product_id", listing.getPlatformProductId());
        }
        payload.put("title", title);
        if (StringUtils.hasText(shortTitle)) {
            payload.put("short_title", shortTitle);
        }
        payload.put("head_imgs", officialHeadImages);
        if (StringUtils.hasText(officialVideoUrl)) {
            payload.put("head_videos", List.of(Map.of("video_url", officialVideoUrl)));
        } else if (updating) {
            // Official update semantics: omitting head_videos keeps an existing video,
            // while an explicit empty video_url removes it.
            payload.put("head_videos", List.of(Map.of("video_url", "")));
        }
        LinkedHashMap<String, Object> descInfo = new LinkedHashMap<>();
        descInfo.put("imgs", officialDescImages);
        String officialDesc = valueText(info.get("desc"));
        if (!StringUtils.hasText(officialDesc)) {
            officialDesc = StringUtils.hasText(product.getDescription()) ? product.getDescription().trim() : title;
        }
        descInfo.put("desc", officialDesc);
        payload.put("desc_info", descInfo);
        List<Map<String, Object>> categories;
        try {
            categories = categoryIds.stream()
                    .map(id -> Map.<String, Object>of("cat_id", Long.parseLong(id))).toList();
        } catch (NumberFormatException ex) {
            throw new PlatformApiException("微信小店类目 ID 必须为数字，例如 10089、10123、101234");
        }
        // cats_v2 is the current multi-level tree (root -> leaf). Official docs state
        // that when cats_v2 is present it takes precedence and legacy cats is ignored.
        // Send only cats_v2 so a 4+ level leaf from /category/all can be published.
        payload.put("cats_v2", categories);
        List<Map<String, String>> attrs = attributePayload(info.get("attributes"));
        if (!attrs.isEmpty()) {
            payload.put("attrs", attrs);
        }
        if (StringUtils.hasText(product.getStockCode())) {
            payload.put("spu_code", truncate(product.getStockCode().trim(), 64));
        }
        String brandId = valueText(info.get("brandId"));
        if (StringUtils.hasText(brandId)) {
            payload.put("brand_id", brandId);
        }

        int deliverMethod = intValue(info.get("deliverMethod"), 0);
        if (deliverMethod != 0 && deliverMethod != 1 && deliverMethod != 3) {
            throw new PlatformApiException("微信小店发货方式仅支持 0（快递发货）、1（无需快递·手机号发货）或 3（无需快递·可选发货账号）");
        }
        payload.put("deliver_method", deliverMethod);
        if (deliverMethod == 3) {
            List<Integer> acct = intList(info.get("deliverAcctTypes"));
            if (acct.isEmpty()) {
                acct = List.of(3);
            }
            if (acct.stream().anyMatch(v -> v < 1 || v > 4)) {
                throw new PlatformApiException("微信小店发货账号类型仅支持 1-微信 openid、2-QQ号、3-手机号、4-邮箱");
            }
            payload.put("deliver_acct_type", acct);
        }
        if (deliverMethod == 0) {
            Map<String, Object> express = new LinkedHashMap<>();
            String templateId = valueText(info.get("freightTemplateId"));
            if (StringUtils.hasText(templateId)) {
                express.put("template_id", templateId.matches("\\d+") ? Long.parseLong(templateId) : templateId);
            }
            int weight = intValue(info.get("weightGrams"), 0);
            if (weight > 0) {
                express.put("weight", weight);
            }
            if (!express.isEmpty()) {
                payload.put("express_info", express);
            }
        }
        Map<String, Object> extraService = new LinkedHashMap<>();
        int sevenDayReturn = intValue(info.get("sevenDayReturn"), 0);
        if (sevenDayReturn < 0 || sevenDayReturn > 3) {
            throw new PlatformApiException("微信小店七天无理由退货取值仅支持 0、1、2、3");
        }
        extraService.put("seven_day_return", sevenDayReturn);
        extraService.put("freight_insurance", intValue(info.get("freightInsurance"), 0) == 1 ? 1 : 0);
        putFlag(extraService, "damage_guarantee", info.get("damageGuarantee"));
        putFlag(extraService, "fake_one_pay_three", info.get("fakeOnePayThree"));
        putFlag(extraService, "exchange_support", info.get("exchangeSupport"));
        putFlag(extraService, "onsite_installation", info.get("onsiteInstallation"));
        if (info.get("extraServices") instanceof Map<?, ?> configuredExtras) {
            // The available names/types/options come from category/getcategoryproductrule.
            configuredExtras.forEach((rawKey, rawValue) -> {
                String key = valueText(rawKey);
                String value = valueText(rawValue);
                if (!key.matches("[a-z][a-z0-9_]{0,63}") || value.isEmpty()) {
                    return;
                }
                if (value.matches("-?\\d{1,18}")) {
                    extraService.put(key, Long.parseLong(value));
                } else {
                    extraService.put(key, value);
                }
            });
        }
        payload.put("extra_service", extraService);

        String afterSalesDesc = valueText(info.get("afterSalesDesc"));
        if (StringUtils.hasText(afterSalesDesc)) {
            payload.put("aftersale_desc", truncate(afterSalesDesc, 500));
        }
        int limitedPeriod = intValue(info.get("limitedPeriodType"), 0);
        int limitedNum = intValue(info.get("limitedBuyNum"), 0);
        if (limitedPeriod > 0 && limitedNum > 0) {
            if (limitedPeriod > 4) {
                throw new PlatformApiException("微信小店限购周期仅支持 0-4");
            }
            payload.put("limited_info", Map.of("period_type", limitedPeriod, "limited_buy_num", limitedNum));
        }
        String addressId = valueText(info.get("afterSaleAddressId"));
        if (StringUtils.hasText(addressId)) {
            if (!addressId.matches("\\d+")) {
                throw new PlatformApiException("微信小店售后地址 ID 必须为数字");
            }
            payload.put("after_sale_info", Map.of("after_sale_address_id", Long.parseLong(addressId)));
        }
        payload.put("hide_in_window", intValue(info.get("hideInWindow"), 0) == 1 ? 1 : 0);

        Map<String, String> existingSkuMap = listing.getSkuMap() == null
                ? Map.of() : listing.getSkuMap();
        Map<?, ?> skuImages = info.get("skuImages") instanceof Map<?, ?> m ? m : Map.of();
        Map<?, ?> skuBarcodes = info.get("skuBarcodes") instanceof Map<?, ?> m ? m : Map.of();
        Map<?, ?> globalSaleAttributes = info.get("saleAttributes") instanceof Map<?, ?> m ? m : Map.of();
        LinkedHashMap<String, String> newSkuMap = new LinkedHashMap<>();
        List<Map<String, Object>> skus = new ArrayList<>();
        String cover = officialHeadImages.get(0);
        for (ProductSku sku : product.getSkus()) {
            String skuCode = sku.getSkuCode() == null ? "" : sku.getSkuCode().trim();
            if (skuCode.isEmpty()) {
                throw new PlatformApiException("SKU 编码不能为空，无法映射微信小店 SKU");
            }
            if (skuCode.length() > 128) {
                throw new PlatformApiException("SKU 编码「" + skuCode + "」超过 128 字符，无法用作 out_sku_id");
            }
            if (sku.getPrice() == null || sku.getPrice().signum() < 0) {
                throw new PlatformApiException("SKU「" + sku.getName() + "」缺少有效售卖价格");
            }
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            String mappedId = existingSkuMap.get(skuCode);
            if (StringUtils.hasText(mappedId)) {
                row.put("sku_id", mappedId.matches("\\d+") ? Long.parseLong(mappedId) : mappedId);
            } else {
                row.put("out_sku_id", skuCode);
            }
            String skuImageSource = valueText(skuImages.get(skuCode));
            row.put("thumb_img", StringUtils.hasText(skuImageSource)
                    ? uploadOrReuse(shopId, skuImageSource, imageCache) : cover);
            row.put("sale_price", toFen(sku.getPrice()));
            long stock = sku.getStock() == null ? 0L : sku.getStock();
            if (stock < 0 || stock > Integer.MAX_VALUE) {
                throw new PlatformApiException("SKU「" + sku.getName() + "」库存超出微信小店范围");
            }
            row.put("stock_num", stock);
            row.put("sku_code", truncate(skuCode, 100));
            String barcode = valueText(skuBarcodes.get(skuCode));
            if (StringUtils.hasText(barcode)) {
                row.put("bar_code", truncate(barcode, 64));
            }
            // Sale attributes are shared by the product's SKUs; a value saved on one SKU
            // overrides the shared default. The rules are those returned for the category.
            LinkedHashMap<String, Object> mergedSkuAttributes = new LinkedHashMap<>();
            globalSaleAttributes.forEach((k, v) -> {
                if (StringUtils.hasText(valueText(k)) && StringUtils.hasText(valueText(v))) {
                    mergedSkuAttributes.put(valueText(k), valueText(v));
                }
            });
            if (sku.getAttributes() != null) {
                mergedSkuAttributes.putAll(sku.getAttributes());
            }
            List<Map<String, String>> skuAttrs = attributePayload(mergedSkuAttributes);
            if (!skuAttrs.isEmpty()) {
                row.put("sku_attrs", skuAttrs);
            }
            skus.add(row);
            if (StringUtils.hasText(mappedId)) {
                newSkuMap.put(skuCode, mappedId);
            }
        }
        // SKU-specific images are uploaded inside the loop; persist the full image cache once.
        productRepository.saveAndFlush(product);
        payload.put("skus", skus);
        payload.put("listing", submitListing ? 1 : 0);

        if (updating) {
            String existingId = listing.getPlatformProductId();
            ApiResponse response = withToken(shopId, token -> apiClient.postJson(token, UPDATE_PATH, payload));
            if (!response.success() && AUDIT_RUNNING_ERRORS.contains(response.errCode())) {
                // WeChat refuses edits while the draft is under review. Withdraw the pending
                // audit (leaving an already-online version intact) and submit the new draft.
                cancelAudit(shopId, existingId);
                response = withToken(shopId, token -> apiClient.postJson(token, UPDATE_PATH, payload));
            }
            ensureSuccess(response, "更新商品草稿");
            String productId = responseProductId(response.body());
            if (!StringUtils.hasText(productId)) {
                productId = existingId;
            }
            Map<String, String> refreshed = fetchSkuMap(shopId, productId);
            return new PushResult(productId, refreshed.isEmpty() ? newSkuMap : refreshed);
        }

        ApiResponse response = withToken(shopId, token -> apiClient.postJson(token, ADD_PATH, payload));
        ensureSuccess(response, "新增商品");
        String productId = responseProductId(response.body());
        if (!StringUtils.hasText(productId)) {
            throw new PlatformApiException("微信小店新增商品成功但响应缺少 product_id，无法记录映射");
        }
        try {
            return new PushResult(productId, fetchSkuMap(shopId, productId));
        } catch (PlatformApiException ex) {
            // The add call already succeeded remotely. Best-effort cleanup prevents an
            // untracked remote product when the follow-up mapping request fails.
            try {
                deleteRemote(shopId, productId);
            } catch (PlatformApiException cleanupError) {
                log.warn("WeChat product {} was created but cleanup failed: {}", productId, cleanupError.getMessage());
            }
            throw ex;
        }
    }

    private String responseProductId(JsonNode body) {
        String id = text(body.path("data"), "product_id");
        return StringUtils.hasText(id) ? id : text(body, "product_id");
    }

    private Map<String, String> fetchSkuMap(Long shopId, String productId) {
        ApiResponse response = withToken(shopId, token -> apiClient.postJson(token, GET_PATH,
                Map.of("product_id", productId, "data_type", 2)));
        ensureSuccess(response, "读取商品草稿 SKU 映射");
        JsonNode skus = response.body().path("product").path("skus");
        if (!skus.isArray()) {
            skus = response.body().path("data").path("product").path("skus");
        }
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        if (skus.isArray()) {
            for (JsonNode sku : skus) {
                String outSkuId = text(sku, "out_sku_id");
                String skuId = text(sku, "sku_id");
                if (StringUtils.hasText(outSkuId) && StringUtils.hasText(skuId)) {
                    result.put(outSkuId, skuId);
                }
            }
        }
        return result;
    }

    private void deleteRemote(Long shopId, String platformProductId) {
        ApiResponse response = withToken(shopId, token -> apiClient.postJson(token, DELETE_PATH,
                Map.of("product_id", platformProductId)));
        if (!response.success() && response.errCode() == PRODUCT_NOT_FOUND) {
            // Already deleted in the merchant console (or by an earlier, partially-successful
            // request): deletion is idempotent from the warehouse's point of view.
            return;
        }
        if (!response.success() && AUDIT_RUNNING_ERRORS.contains(response.errCode())) {
            cancelAudit(shopId, platformProductId);
            response = withToken(shopId, token -> apiClient.postJson(token, DELETE_PATH,
                    Map.of("product_id", platformProductId)));
            if (!response.success() && response.errCode() == PRODUCT_NOT_FOUND) {
                return;
            }
        }
        ensureSuccess(response, "删除商品");
    }

    private void cancelAudit(Long shopId, String platformProductId) {
        ApiResponse cancel = withToken(shopId, token -> apiClient.postJson(token,
                "/channels/ec/product/audit/cancel", Map.of("product_id", platformProductId)));
        ensureSuccess(cancel, "撤回审核中的微信小店商品");
    }

    /**
     * Uploads (or, when the same local source was uploaded by an earlier save, reuses by
     * upload key) one product header video. A fresh playback URL is fetched for every push
     * because WeChat explicitly documents getplayinfo URLs as temporary and unsuitable for
     * persistent storage.
     */
    private String uploadVideoOrReuse(Long shopId, String source, Map<String, Object> videoCache) {
        VideoFile video = resolveVideoFile(source);
        String cachedUploadKey = valueText(videoCache.get(source));
        if (StringUtils.hasText(cachedUploadKey)) {
            String url = waitForVideoUrl(shopId, cachedUploadKey, true);
            if (StringUtils.hasText(url)) {
                return url;
            }
            // The old upload key is no longer usable. Drop it and upload the local file again.
            videoCache.remove(source);
        }

        long size = video.size();
        if (size <= 0) {
            throw new PlatformApiException("微信小店头图视频为空，无法上传：" + source);
        }
        if (size > MAX_PRODUCT_VIDEO_BYTES) {
            throw new PlatformApiException("微信小店商品头图视频不能超过 500MB，当前 " + size + " 字节");
        }
        LinkedHashMap<String, Object> initPayload = new LinkedHashMap<>();
        initPayload.put("scene_type", VIDEO_SCENE_PRODUCT);
        initPayload.put("file_type", "mp4");
        initPayload.put("file_size", size);
        ApiResponse init = withToken(shopId, token -> apiClient.postJson(token, VIDEO_INIT_PATH, initPayload));
        ensureSuccess(init, "申请上传头图视频");
        String uploadKey = text(init.body().path("data"), "video_upload_key");
        if (!StringUtils.hasText(uploadKey)) {
            throw new PlatformApiException("微信小店申请上传视频成功但响应缺少 video_upload_key");
        }

        List<Map<String, Object>> finishParts = new ArrayList<>();
        byte[] buffer = new byte[VIDEO_PART_BYTES];
        int partNumber = 0;
        long totalRead = 0;
        try (InputStream input = Files.newInputStream(video.path())) {
            while (partNumber < 10000) {
                int read = 0;
                while (read < buffer.length) {
                    int n = input.read(buffer, read, buffer.length - read);
                    if (n < 0) {
                        break;
                    }
                    read += n;
                }
                if (read == 0) {
                    break;
                }
                totalRead += read;
                if (totalRead > MAX_PRODUCT_VIDEO_BYTES) {
                    throw new PlatformApiException("微信小店商品头图视频超过 500MB，已中止上传");
                }
                partNumber++;
                byte[] part = read == buffer.length ? buffer : Arrays.copyOf(buffer, read);
                final int currentPart = partNumber;
                final byte[] currentBytes = part;
                ApiResponse partResponse = withToken(shopId, token ->
                        apiClient.uploadVideoPart(token, uploadKey, currentPart, currentBytes));
                ensureSuccess(partResponse, "上传头图视频分块 " + partNumber);
                String partSha = text(partResponse.body().path("data"), "part_sha");
                if (!StringUtils.hasText(partSha)) {
                    throw new PlatformApiException("微信小店上传视频分块成功但响应缺少 part_sha（分块 "
                            + partNumber + "）");
                }
                LinkedHashMap<String, Object> finishPart = new LinkedHashMap<>();
                finishPart.put("partnum", partNumber);
                finishPart.put("part_sha", partSha);
                finishParts.add(finishPart);
                if (read < buffer.length) {
                    break;
                }
            }
        } catch (IOException ex) {
            throw new PlatformApiException("读取本机头图视频失败：" + source, ex);
        }
        if (partNumber == 0 || finishParts.isEmpty() || totalRead != size) {
            throw new PlatformApiException("本机头图视频在读取过程中发生变化，请重新选择后再保存：" + source);
        }
        if (partNumber >= 10000) {
            // Check whether there is still data after the 10000th part.
            try (InputStream rest = Files.newInputStream(video.path())) {
                if (rest.skip(totalRead) == totalRead && rest.read() >= 0) {
                    throw new PlatformApiException("微信小店头图视频分块数量超过 10000 上限");
                }
            } catch (IOException ex) {
                throw new PlatformApiException("读取本机头图视频失败：" + source, ex);
            }
        }
        LinkedHashMap<String, Object> finishPayload = new LinkedHashMap<>();
        finishPayload.put("video_upload_key", uploadKey);
        finishPayload.put("finish_parts", finishParts);
        ApiResponse finish = withToken(shopId, token -> apiClient.postJson(token, VIDEO_FINISH_PATH, finishPayload));
        ensureSuccess(finish, "完成头图视频上传");
        // Keep the stable key so an ordinary later edit does not resend every video part.
        videoCache.put(source, uploadKey);
        return waitForVideoUrl(shopId, uploadKey, false);
    }

    /**
     * Polls getplayinfo. 10020347 means WeChat is still transcoding. Returns null only
     * when {@code allowReupload} is true and the previously stored upload key was rejected.
     */
    private String waitForVideoUrl(Long shopId, String uploadKey, boolean allowReupload) {
        ApiResponse response = null;
        for (int attempt = 1; attempt <= VIDEO_PLAY_MAX_ATTEMPTS; attempt++) {
            response = withToken(shopId, token -> apiClient.get(token, VIDEO_PLAY_PATH,
                    Map.of("video_upload_key", uploadKey)));
            if (response.success()) {
                String url = text(response.body().path("data"), "url");
                if (!StringUtils.hasText(url)) {
                    throw new PlatformApiException("微信小店读取视频播放信息成功但响应缺少临时视频 URL");
                }
                return url;
            }
            if (response.errCode() == 10020347) {
                if (attempt < VIDEO_PLAY_MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(VIDEO_PLAY_INTERVAL_MS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new PlatformApiException("等待微信小店视频转码时被中断，请稍后再次保存重试");
                    }
                    continue;
                }
                throw new PlatformApiException("微信小店头图视频已上传但仍在转码，请稍后再次保存重试");
            }
            if (allowReupload) {
                return null;
            }
            ensureSuccess(response, "获取头图视频播放地址");
        }
        // Unreachable for valid configurations; keeps a defensive error instead of null URL.
        if (response != null) {
            ensureSuccess(response, "获取头图视频播放地址");
        }
        throw new PlatformApiException("微信小店头图视频播放地址获取失败");
    }

    private VideoFile resolveVideoFile(String source) {
        Path file;
        if (source.startsWith("/api/media/files/")) {
            String fileName = source.substring("/api/media/files/".length());
            if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
                throw new PlatformApiException("本机视频地址不合法：" + source);
            }
            Path root = mediaStorageService.root();
            file = root.resolve(fileName).normalize();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
                throw new PlatformApiException("找不到本机视频文件，无法上传到微信小店：" + source);
            }
        } else if (source.startsWith(GoodsMediaService.URL_PREFIX)) {
            file = goodsMediaService.resolveLocalFile(source)
                    .orElseThrow(() -> new PlatformApiException("找不到 Goods 视频文件，无法上传到微信小店：" + source));
        } else {
            throw new PlatformApiException("微信头图视频不是本机已上传素材，请重新上传 MP4 后再同步：" + source);
        }
        String fileName = file.getFileName().toString();
        String extension = fileName.contains(".")
                ? fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!"mp4".equals(extension)) {
            throw new PlatformApiException("微信小店头图视频目前仅支持 MP4，当前文件：" + fileName);
        }
        try {
            return new VideoFile(file, Files.size(file));
        } catch (IOException ex) {
            throw new PlatformApiException("读取本机头图视频失败：" + source, ex);
        }
    }

    private String uploadOrReuse(Long shopId, String source, Map<String, String> cache) {
        String known = cache.get(source);
        if (StringUtils.hasText(known)) {
            return known;
        }
        if (source.startsWith("https://mmecimage.cn/") || cache.containsValue(source)) {
            return source;
        }
        Path file;
        String fileName;
        if (source.startsWith("/api/media/files/")) {
            fileName = source.substring("/api/media/files/".length());
            if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
                throw new PlatformApiException("本机素材地址不合法：" + source);
            }
            Path root = mediaStorageService.root();
            file = root.resolve(fileName).normalize();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
                throw new PlatformApiException("找不到本机素材文件，无法上传到微信小店：" + source);
            }
        } else if (source.startsWith(GoodsMediaService.URL_PREFIX)) {
            // Promotional material imported from an official product page lives in
            // the Goods folder. It is still uploaded to WeChat so the remote draft
            // never points at a localhost-only address.
            file = goodsMediaService.resolveLocalFile(source)
                    .orElseThrow(() -> new PlatformApiException("找不到 Goods 素材文件，无法上传到微信小店：" + source));
            fileName = file.getFileName().toString();
        } else {
            throw new PlatformApiException("图片不是本机已上传素材，也不是微信官方图片链接，请重新上传后再同步：" + source);
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException ex) {
            throw new PlatformApiException("读取本机素材失败：" + source, ex);
        }
        String extension = fileName.contains(".")
                ? fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        int[] size;
        if ("gif".equals(extension)) {
            // Goods pages can expose GIF detail images. WeChat only accepts
            // bmp/jpg/png/webp, so upload the first frame as a real PNG.
            try {
                BufferedImage frame = ImageIO.read(new ByteArrayInputStream(bytes));
                if (frame == null || frame.getWidth() <= 0 || frame.getHeight() <= 0) {
                    throw new PlatformApiException("无法读取 GIF 素材：" + source);
                }
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                if (!ImageIO.write(frame, "png", png)) {
                    throw new PlatformApiException("无法将 GIF 转换为 PNG：" + source);
                }
                bytes = png.toByteArray();
                fileName = fileName.substring(0, fileName.lastIndexOf('.')) + ".png";
                size = new int[] {frame.getWidth(), frame.getHeight()};
            } catch (IOException ex) {
                throw new PlatformApiException("无法读取 GIF 素材：" + source, ex);
            }
        } else {
            size = imageSize(bytes);
        }
        if (size == null || size[0] <= 0 || size[1] <= 0) {
            throw new PlatformApiException("无法读取图片尺寸（仅支持 JPG / PNG / BMP / WEBP / GIF）：" + source);
        }
        byte[] uploadBytes = bytes;
        String uploadFileName = fileName;
        int[] uploadSize = size;
        ApiResponse response = withToken(shopId, token ->
                apiClient.uploadImage(token, uploadBytes, uploadFileName, uploadSize[0], uploadSize[1]));
        ensureSuccess(response, "上传商品图片");
        String url = text(response.body().path("pic_file"), "img_url");
        if (!StringUtils.hasText(url)) {
            // Some responses put the object under data or pic_file as an array.
            JsonNode alternative = response.body().path("data").path("pic_file");
            url = text(alternative, "img_url");
        }
        if (!StringUtils.hasText(url)) {
            throw new PlatformApiException("微信图片上传成功但响应缺少 img_url");
        }
        cache.put(source, url);
        return url;
    }

    private ApiResponse withToken(Long shopId, Function<String, ApiResponse> call) {
        String token = tokenProvider.getAccessToken(shopId);
        ApiResponse response = call.apply(token);
        if (!response.success() && TOKEN_ERRORS.contains(response.errCode())) {
            String fresh = tokenProvider.forceRefresh(shopId);
            response = call.apply(fresh);
        }
        return response;
    }

    private void ensureSuccess(ApiResponse response, String action) {
        if (!response.success()) {
            String message = "微信小店" + action + "失败";
            if (response.errCode() != 0) {
                message += "（errcode " + response.errCode() + "）";
            }
            if (StringUtils.hasText(response.errMsg())) {
                message += "：" + response.errMsg();
            }
            throw new PlatformApiException(message);
        }
    }

    private List<Shop> configuredShops() {
        List<Shop> shops = shopRepository.findByPlatformAndStatus(PlatformType.WECHAT, ShopStatus.ACTIVE);
        if (shops.isEmpty()) {
            return List.of();
        }
        Set<Long> configured = new LinkedHashSet<>();
        credentialRepository.findByShopIdIn(shops.stream().map(Shop::getId).toList())
                .forEach(credential -> configured.add(credential.getShopId()));
        return shops.stream().filter(shop -> configured.contains(shop.getId())).toList();
    }

    private static ProductListing newListing(Long shopId, Long productId) {
        ProductListing listing = new ProductListing();
        listing.setShopId(shopId);
        listing.setProductId(productId);
        listing.setStatus(ListingStatus.OFF_SALE);
        listing.setSkuMap(new LinkedHashMap<>());
        return listing;
    }

    private static boolean hasRealPlatformId(String value) {
        return StringUtils.hasText(value) && !value.startsWith("MOCK-");
    }

    private static long toFen(BigDecimal yuan) {
        try {
            long fen = yuan.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
            if (fen > 1_000_000_000L) {
                throw new PlatformApiException("SKU 售卖价格超过微信小店上限（1000 万元）");
            }
            return fen;
        } catch (ArithmeticException ex) {
            throw new PlatformApiException("SKU 售卖价格超出范围");
        }
    }

    private static List<Map<String, String>> attributePayload(Object raw) {
        List<Map<String, String>> result = new ArrayList<>();
        if (raw instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                String k = valueText(key);
                String v = valueText(value);
                if (StringUtils.hasText(k) && StringUtils.hasText(v)) {
                    result.add(Map.of("attr_key", k, "attr_value", v));
                }
            });
        }
        return result;
    }

    private static List<String> stringList(Object raw) {
        List<String> result = new ArrayList<>();
        if (raw instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                String value = valueText(item);
                if (StringUtils.hasText(value)) {
                    result.add(value.trim());
                }
            }
        }
        return result;
    }

    private static List<Integer> intList(Object raw) {
        List<Integer> result = new ArrayList<>();
        if (raw instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                int parsed = intValue(item, -1);
                if (parsed >= 0) {
                    result.add(parsed);
                }
            }
        }
        return result;
    }

    private static List<String> distinctNonBlank(List<String> values) {
        return new ArrayList<>(new LinkedHashSet<>(values.stream()
                .filter(StringUtils::hasText).map(String::trim).toList()));
    }

    private static int intValue(Object raw, int fallback) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw != null && String.valueOf(raw).trim().matches("-?\\d+")) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static void putFlag(Map<String, Object> target, String key, Object raw) {
        if (raw == null) {
            return;
        }
        boolean on = raw instanceof Boolean b ? b
                : "1".equals(String.valueOf(raw).trim()) || "true".equalsIgnoreCase(String.valueOf(raw).trim());
        if (on) {
            target.put(key, 1);
        }
    }

    private static String valueText(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    private static Long longValue(Object raw) {
        String value = valueText(raw);
        if (!value.matches("\\d{1,18}")) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return "";
        }
        return node.get(field).asText("").trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    // ---- image dimensions (ImageIO has no built-in WebP reader on the standard JDK) ----

    static int[] imageSize(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        try {
            int[] webp = webpSize(bytes);
            if (webp != null) {
                return webp;
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static int[] webpSize(byte[] b) {
        if (b.length < 30 || b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F'
                || b[8] != 'W' || b[9] != 'E' || b[10] != 'B' || b[11] != 'P') {
            return null;
        }
        String chunk = new String(b, 12, 4, StandardCharsets.US_ASCII);
        int p = 20;
        switch (chunk) {
            case "VP8X" -> {
                int w = 1 + (b[p] & 0xff) + ((b[p + 1] & 0xff) << 8) + ((b[p + 2] & 0xff) << 16);
                int h = 1 + (b[p + 3] & 0xff) + ((b[p + 4] & 0xff) << 8) + ((b[p + 5] & 0xff) << 16);
                return new int[]{w, h};
            }
            case "VP8 " -> {
                if ((b[p + 3] & 0xff) != 0x9d || (b[p + 4] & 0xff) != 0x01 || (b[p + 5] & 0xff) != 0x2a) {
                    return null;
                }
                int w = ((b[p + 6] & 0xff) | ((b[p + 7] & 0xff) << 8)) & 0x3fff;
                int h = ((b[p + 8] & 0xff) | ((b[p + 9] & 0xff) << 8)) & 0x3fff;
                return new int[]{w, h};
            }
            case "VP8L" -> {
                if ((b[p] & 0xff) != 0x2f || b.length < p + 5) {
                    return null;
                }
                int bits = (b[p + 1] & 0xff) | ((b[p + 2] & 0xff) << 8)
                        | ((b[p + 3] & 0xff) << 16) | ((b[p + 4] & 0xff) << 24);
                int w = (bits & 0x3fff) + 1;
                int h = ((bits >>> 14) & 0x3fff) + 1;
                return new int[]{w, h};
            }
            default -> {
                return null;
            }
        }
    }

    private record PushResult(String platformProductId, Map<String, String> skuMap) {
    }

    private record RemoteProduct(Long shopId, String platformProductId) {
    }

    private record VideoFile(Path path, long size) {
    }
}
