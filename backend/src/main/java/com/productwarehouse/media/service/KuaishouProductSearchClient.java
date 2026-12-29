package com.productwarehouse.media.service;

import com.productwarehouse.media.dto.HotSearchPlatform;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotSearchItem;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Official Kuaishou distribution keyword search:
 * {@code open.distribution.cps.kwaimoney.selection.item.list} (GET).
 *
 * <p>The gateway signs the canonical query using the app key, sign secret,
 * timestamp-per-request and sorted business parameters. Credentials and the
 * signed query are never logged or returned to the browser.</p>
 */
@Component
public class KuaishouProductSearchClient {

    static final String METHOD = "open.distribution.cps.kwaimoney.selection.item.list";
    private static final String PROVIDER = "快手小店开放平台";
    private static final String DATA_SOURCE = "官方开放平台关键词搜索";
    private static final int MAX_IMAGES = 50;
    private static final int MAX_VIDEOS = 5;

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public KuaishouProductSearchClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = SearchApiHttp.newClient(properties.getHotSearch());
    }

    public HotSearchPage search(String keyword, String pageToken, int pageSize) {
        AppProperties.HotSearch settings = properties.getHotSearch();
        AppProperties.Kuaishou config = settings.getKuaishou();
        String appKey = trim(config.getAppKey());
        String signSecret = trim(config.getSignSecret());
        String accessToken = trim(config.getAccessToken());
        if (appKey.isEmpty() || signSecret.isEmpty() || accessToken.isEmpty()) {
            throw BusinessException.badRequest(
                    "尚未配置快手小店开放平台关键词搜索凭据，请在服务端 .env 配置 "
                            + "APP_KUAISHOU_APP_KEY、APP_KUAISHOU_SIGN_SECRET、APP_KUAISHOU_ACCESS_TOKEN 后重启");
        }
        if (config.getPlanType() <= 0) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "快手小店关键词搜索的推广计划类型配置无效");
        }

        TreeMap<String, Object> business = new TreeMap<>();
        business.put("keyword", keyword);
        business.put("pageSize", pageSize);
        business.put("planType", config.getPlanType());
        if (pageToken != null && !pageToken.isBlank()) {
            business.put("pageIndex", pageToken.trim());
        }
        final String param;
        try {
            param = objectMapper.writeValueAsString(business);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "无法编码快手小店查询参数");
        }

        String timestamp = String.valueOf(System.currentTimeMillis());
        String signMethod = trim(config.getSignMethod()).isEmpty()
                ? "MD5" : trim(config.getSignMethod()).toUpperCase();
        if (!signMethod.equals("MD5") && !signMethod.equals("HMAC_SHA256")) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "快手小店关键词搜索的签名方式配置无效");
        }
        String version = "1";
        String signSource = "access_token=" + accessToken
                + "&appkey=" + appKey
                + "&method=" + METHOD
                + "&param=" + param
                + "&signMethod=" + signMethod
                + "&timestamp=" + timestamp
                + "&version=" + version
                + "&signSecret=" + signSecret;
        String sign = sign(signSource, signMethod, signSecret);

        String base = trim(config.getBaseUrl());
        if (base.isEmpty()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "快手小店开放平台地址尚未配置");
        }
        String endpoint = base.replaceAll("/+$", "") + "/" + METHOD.replace('.', '/');
        String query = "appkey=" + encode(appKey)
                + "&access_token=" + encode(accessToken)
                + "&signMethod=" + encode(signMethod)
                + "&timestamp=" + encode(timestamp)
                + "&version=" + encode(version)
                + "&method=" + encode(METHOD)
                + "&sign=" + encode(sign)
                + "&param=" + encode(param);
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(endpoint + "?" + query))
                    .timeout(Duration.ofSeconds(Math.max(1, settings.getTimeoutSeconds())))
                    .header("Accept", "application/json")
                    .header("User-Agent", "ProductWarehouse-ProductSearch/1.0")
                    .GET()
                    .build();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "快手小店开放平台地址配置无效");
        }

        JsonNode root = SearchApiHttp.execute(httpClient, settings, objectMapper, request,
                "快手小店", KuaishouProductSearchClient::errorDetails);
        JsonNode result = root.get("result");
        boolean succeeded = result != null && "1".equals(result.asText());
        if (!succeeded) {
            if (result != null || !root.has("data")) {
                throw gateway("快手小店商品搜索失败" + errorDetails(root));
            }
        }
        JsonNode data = root.path("data");
        JsonNode itemList = data.path("itemList");
        List<HotSearchItem> items = new ArrayList<>();
        if (itemList.isArray()) {
            Instant resolvedAt = Instant.now();
            for (JsonNode item : itemList) {
                HotSearchItem mapped = mapItem(item, resolvedAt);
                if (mapped != null) {
                    items.add(mapped);
                }
            }
        }
        String nextToken = data.hasNonNull("pageIndex") ? data.get("pageIndex").asText("").trim() : "";
        if (nextToken.isEmpty() || items.isEmpty() || nextToken.equals(pageToken)) {
            nextToken = null;
        }
        Long total = SearchJson.longValue(data, "total");
        if (total == null) {
            total = SearchJson.longValue(data, "totalNum");
        }
        return new HotSearchPage(items, nextToken, nextToken != null, total);
    }

    private HotSearchItem mapItem(JsonNode item, Instant resolvedAt) {
        if (item == null || !item.isObject()) {
            return null;
        }
        String externalId = SearchJson.text(item, "goodsId");
        if (externalId.isEmpty() || externalId.length() > 128) {
            return null;
        }
        String rawTitle = SearchJson.oneLine(SearchJson.text(item, "goodsTitle"), 500);
        String title = rawTitle.isEmpty() ? "未命名商品" : rawTitle;
        String mainImage = SearchJson.safeHttpUrl(SearchJson.text(item, "goodsImageUrl"));
        Set<String> images = new LinkedHashSet<>();
        if (!mainImage.isEmpty()) {
            images.add(mainImage);
        }
        for (String image : SearchJson.urls(item, "goodsGalleryUrls", "detailImages", "goodsDetailImages")) {
            images.add(image);
            if (images.size() >= MAX_IMAGES) {
                break;
            }
        }
        List<String> detailImages = new ArrayList<>(images);
        String firstImage = mainImage.isEmpty() && !detailImages.isEmpty() ? detailImages.get(0) : mainImage;
        List<String> videos = SearchJson.urls(item, "goodsVideos", "videoUrls");
        if (videos.size() > MAX_VIDEOS) {
            videos = new ArrayList<>(videos.subList(0, MAX_VIDEOS));
        }

        BigDecimal listedPrice = SearchJson.yuanFromCents(item, "goodsPrice");
        BigDecimal discountedPrice = SearchJson.yuanFromCents(item, "zkGoodsPrice");
        BigDecimal price = discountedPrice != null ? discountedPrice : listedPrice;
        BigDecimal originalPrice = discountedPrice != null && listedPrice != null
                && listedPrice.compareTo(discountedPrice) > 0 ? listedPrice : null;
        BigDecimal commissionRate = SearchJson.percentFromPerMille(item, "promotionRate");
        BigDecimal commissionAmount = SearchJson.yuanFromCents(item, "promotionAmount");
        if ((commissionAmount == null || commissionAmount.signum() == 0)
                && commissionRate != null && price != null) {
            commissionAmount = price.multiply(commissionRate)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }

        String description = SearchJson.oneLine(SearchJson.text(item, "goodsDesc"), 2000);
        String category = SearchJson.oneLine(SearchJson.text(item, "categoryName"), 120);
        String categoryId = SearchJson.text(item, "categoryId");
        LinkedHashMap<String, Object> attributes = new LinkedHashMap<>();
        put(attributes, "goodsId", externalId);
        put(attributes, "mallId", SearchJson.text(item, "mallId"));
        put(attributes, "categoryId", categoryId);
        put(attributes, "goodsType", SearchJson.text(item, "goodsType"));
        put(attributes, "distributionApi", METHOD);
        String sourceUrl = OfficialMallCatalog.storefrontHome(HotSearchPlatform.KUAISHOU);

        List<String> warnings = new ArrayList<>();
        if (rawTitle.isEmpty()) {
            warnings.add("平台未返回商品标题，请在上架前核对并修改。");
        }
        if (price == null) {
            warnings.add("平台未返回参考价，请在商品表单中补全售价与库存。");
        }
        String shop = SearchJson.oneLine(SearchJson.text(item, "mallName"), 180);
        if (shop.isEmpty()) {
            shop = SearchJson.oneLine(SearchJson.text(item, "mallFullName"), 180);
        }
        String salesTip = SearchJson.oneLine(SearchJson.text(item, "salesTip"), 80);

        return new HotSearchItem(
                "KUAISHOU", "快手小店", PROVIDER, DATA_SOURCE, sourceUrl, externalId,
                title, title, shop, SearchJson.oneLine(SearchJson.text(item, "brandName"), 120),
                category, description, price, originalPrice, commissionRate, commissionAmount,
                salesTip, firstImage, detailImages, videos, attributes, warnings, resolvedAt,
                null, List.of(), List.of());
    }

    private static void put(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    private static String errorDetails(JsonNode root) {
        if (root == null || !root.isObject()) {
            return "";
        }
        String details = SearchJson.errorSuffix(root, "error_msg", "error_code");
        if (details.isEmpty()) {
            details = SearchJson.errorSuffix(root, "sub_msg", "sub_code");
        }
        if (details.isEmpty()) {
            details = SearchJson.errorSuffix(root, "msg", "code");
        }
        return details;
    }

    private static String sign(String source, String method, String secret) {
        try {
            if ("HMAC_SHA256".equals(method)) {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                return Base64.getEncoder().encodeToString(mac.doFinal(source.getBytes(StandardCharsets.UTF_8)));
            }
            MessageDigest digest = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(digest.digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "无法生成快手小店请求签名");
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static BusinessException gateway(String message) {
        return new BusinessException(HttpStatus.BAD_GATEWAY, message);
    }
}
