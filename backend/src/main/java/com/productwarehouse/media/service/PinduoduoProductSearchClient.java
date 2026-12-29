package com.productwarehouse.media.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotSearchItem;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads keyword results from Pinduoduo's mobile storefront page
 * ({@code mobile.yangkeduo.com/search_result.html}) instead of the DDK open API.
 *
 * <p>The page is server-rendered with the first visible result set in
 * {@code window.rawData.stores.store.data.ssrListData.list}. This client only
 * reads the HTML supplied by that page. It does not create anti-fraud tokens,
 * call private search APIs, or bypass a login / security-verification page.</p>
 *
 * <p>An optional browser Cookie is configured only on the server. If the site
 * redirects to login or presents its verification page, the request fails with
 * an actionable message and the operator has to complete that step in a regular
 * browser. Only the first page is available through the public HTML route;
 * dynamic next-page loading is intentionally not attempted.</p>
 */
@Component
public class PinduoduoProductSearchClient {

    private static final String PROVIDER = "拼多多网页版";
    private static final String DATA_SOURCE = "拼多多移动网页版搜索结果";
    private static final String RAW_MARKER = "window.rawData";
    private static final int MAX_IMAGES = 50;

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public PinduoduoProductSearchClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = SearchApiHttp.newClient(properties.getHotSearch());
    }

    public HotSearchPage search(String keyword, String pageToken, int pageSize) {
        if (pageToken != null && !pageToken.isBlank()) {
            throw BusinessException.badRequest("拼多多网页查找仅提供首屏结果，请重新搜索");
        }
        AppProperties.HotSearch settings = properties.getHotSearch();
        AppProperties.Pinduoduo config = settings.getPinduoduo();
        String baseUrl = trim(config.getBaseUrl()).replaceAll("/+$", "");
        if (baseUrl.isEmpty()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多移动商城地址尚未配置");
        }
        String cookie = cookieHeader(config.getCookie());
        if (cookie.isEmpty()) {
            throw BusinessException.badRequest(
                    "尚未配置拼多多网页登录会话，请在服务端 .env 配置 APP_PINDUODUO_H5_COOKIE 后重启；"
                            + "请先在已登录的浏览器中打开拼多多移动网页版");
        }
        String userAgent = trim(config.getUserAgent());
        if (userAgent.isEmpty() || userAgent.contains("\r") || userAgent.contains("\n")) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多网页浏览器标识配置无效");
        }

        String endpoint = baseUrl + "/search_result.html?search_key="
                + URLEncoder.encode(keyword, StandardCharsets.UTF_8);
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(Math.max(1, settings.getTimeoutSeconds())))
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .header("Cache-Control", "no-cache")
                    .header("Cookie", cookie)
                    .header("Referer", baseUrl + "/")
                    .header("User-Agent", userAgent)
                    .GET()
                    .build();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多移动商城地址配置无效");
        }

        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw gateway("读取拼多多网页搜索结果被中断，请稍后重试");
        } catch (IOException ex) {
            throw gateway("无法连接拼多多移动商城，请检查网络或稍后重试");
        }
        String html;
        try (InputStream body = response.body()) {
            long limit = Math.max(1024, settings.getMaxResponseBytes());
            byte[] bytes = body.readNBytes((int) Math.min(limit + 1, Integer.MAX_VALUE - 8L));
            if (bytes.length > limit) {
                throw gateway("拼多多网页返回的数据过大，已停止读取");
            }
            html = new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw gateway("读取拼多多网页搜索结果失败，请稍后重试");
        }
        int status = response.statusCode();
        if (status >= 300 && status < 400) {
            throw sessionOrVerification(response.headers().firstValue("Location").orElse("") + " " + html);
        }
        if (status < 200 || status >= 300) {
            throw gateway("拼多多网页请求失败（HTTP " + status + "）");
        }

        JsonNode raw = extractRawData(html);
        if (raw == null) {
            throw sessionOrVerification(html);
        }
        JsonNode store = raw.path("stores").path("store");
        JsonNode data = store.path("data");
        if (data.has("hasLogin") && !data.path("hasLogin").asBoolean(true)) {
            throw sessionExpired();
        }
        JsonNode list = data.path("ssrListData").path("list");
        if (!list.isArray()) {
            if (store.has("errorRedirectUrl") || html.contains("psnl_verification")
                    || html.toLowerCase(Locale.ROOT).contains("verifyauthtoken")) {
                throw sessionOrVerification(html);
            }
            throw gateway("拼多多网页未返回商品列表，请稍后重试或更新服务端网页会话");
        }

        List<HotSearchItem> items = new ArrayList<>();
        for (JsonNode item : list) {
            if (!item.isObject() || item.path("needAdLogo").asBoolean(false)) {
                continue;
            }
            HotSearchItem mapped = mapItem(item, baseUrl);
            if (mapped != null) {
                items.add(mapped);
            }
        }
        return new HotSearchPage(List.copyOf(items), null, false, null);
    }

    /** True only for public Pinduoduo/Yangkeduo storefront domains used by copied links. */
    public static boolean isPinduoduoHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.equals("yangkeduo.com") || normalized.endsWith(".yangkeduo.com")
                || normalized.equals("pinduoduo.com") || normalized.endsWith(".pinduoduo.com");
    }

    /**
     * Reads one copied product link from the same authenticated mobile storefront
     * used by keyword search. Only the returned product's own embedded page data
     * is read; no private API, token generation or verification bypass is used.
     */
    public HotLinkProduct resolveProductLink(String pastedUrl) {
        AppProperties.HotSearch settings = properties.getHotSearch();
        AppProperties.Pinduoduo config = settings.getPinduoduo();
        String baseUrl = trim(config.getBaseUrl()).replaceAll("/+$", "");
        if (baseUrl.isEmpty()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多移动商城地址尚未配置");
        }
        String cookie = cookieHeader(config.getCookie());
        if (cookie.isEmpty()) {
            throw BusinessException.badRequest(
                    "尚未配置拼多多网页登录会话，请在服务端 .env 配置 APP_PINDUODUO_H5_COOKIE 后重启；"
                            + "请先在已登录的浏览器中打开拼多多移动网页版");
        }
        String userAgent = trim(config.getUserAgent());
        if (userAgent.isEmpty() || userAgent.contains("\r") || userAgent.contains("\n")) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多网页浏览器标识配置无效");
        }
        URI configured;
        URI current;
        try {
            configured = URI.create(baseUrl);
            current = URI.create(pastedUrl);
        } catch (IllegalArgumentException ex) {
            throw BusinessException.badRequest("商品链接格式不正确，请重新复制官方商品页地址。");
        }
        boolean stubBase = !isPinduoduoHost(configured.getHost());
        boolean allowPrivate = properties.getHot().isAllowPrivateHosts();
        int redirects = 0;
        int redirectLimit = Math.max(0, properties.getHot().getMaxRedirects());
        URI requestTarget = toFetchUri(current, configured, stubBase);

        while (true) {
            validatePddUri(requestTarget, configured, stubBase, allowPrivate);
            String endpoint = requestTarget.toASCIIString();
            HttpRequest request;
            try {
                request = HttpRequest.newBuilder(requestTarget)
                        .timeout(Duration.ofSeconds(Math.max(1, settings.getTimeoutSeconds())))
                        .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "zh-CN,zh;q=0.9")
                        .header("Cache-Control", "no-cache")
                        .header("Cookie", cookie)
                        .header("Referer", baseUrl + "/")
                        .header("User-Agent", userAgent)
                        .GET()
                        .build();
            } catch (IllegalArgumentException ex) {
                throw BusinessException.badRequest("商品链接格式不正确，请重新复制官方商品页地址。");
            }
            HttpResponse<InputStream> response;
            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw gateway("读取拼多多商品详情被中断，请稍后重试");
            } catch (IOException ex) {
                throw gateway("无法连接拼多多移动商城，请检查网络或稍后重试");
            }
            String html;
            try (InputStream body = response.body()) {
                long limit = Math.max(1024, settings.getMaxResponseBytes());
                byte[] bytes = body.readNBytes((int) Math.min(limit + 1, Integer.MAX_VALUE - 8L));
                if (bytes.length > limit) {
                    throw gateway("拼多多商品网页返回的数据过大，已停止读取");
                }
                html = new String(bytes, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw gateway("读取拼多多商品详情失败，请稍后重试");
            }
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("Location").orElse("");
                if (location.isBlank()) {
                    throw sessionOrVerification(location + " " + html);
                }
                if (redirects >= redirectLimit) {
                    throw gateway("拼多多商品链接重定向次数过多，请粘贴最终商品详情页地址");
                }
                try {
                    URI resolved = requestTarget.resolve(location.trim());
                    requestTarget = toFetchUri(resolved, configured, stubBase);
                    redirects++;
                    continue;
                } catch (IllegalArgumentException ex) {
                    throw gateway("拼多多商品链接返回了无效的重定向地址");
                }
            }
            if (status < 200 || status >= 300) {
                throw gateway("拼多多商品页面请求失败（HTTP " + status + "）");
            }
            HotLinkProduct product = parseProductPage(html, endpoint);
            if (product != null) {
                return product;
            }
            throw sessionOrVerification(html);
        }
    }

    private static URI toFetchUri(URI link, URI configured, boolean stubBase) {
        if (!stubBase) {
            return link;
        }
        String path = link.getRawPath() == null || link.getRawPath().isEmpty() ? "/" : link.getRawPath();
        String prefix = configured.getRawPath() == null ? "" : configured.getRawPath().replaceAll("/+$", "");
        String query = link.getRawQuery() == null ? "" : "?" + link.getRawQuery();
        return URI.create(configured.getScheme() + "://" + configured.getRawAuthority() + prefix + path + query);
    }

    private static void validatePddUri(URI uri, URI configured, boolean stubBase, boolean allowPrivate) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (!("https".equals(scheme) || ("http".equals(scheme) && (stubBase || allowPrivate)))
                || host == null || host.isBlank() || uri.getRawUserInfo() != null || uri.getRawAuthority() == null) {
            throw BusinessException.badRequest("仅支持拼多多官方商品网页链接，请粘贴移动商城商品详情页地址。");
        }
        boolean stubHost = stubBase && host.equalsIgnoreCase(configured.getHost());
        if (!stubHost && !isPinduoduoHost(host)) {
            throw BusinessException.badRequest("拼多多商品链接重定向到了非官方域名，已停止解析。");
        }
        int port = uri.getPort();
        if (!allowPrivate && !stubHost && port != -1 && port != 80 && port != 443) {
            throw BusinessException.badRequest("仅支持标准端口的官方商品链接。");
        }
        if (!allowPrivate && !stubHost) {
            try {
                var addresses = java.net.InetAddress.getAllByName(host);
                if (addresses.length == 0) {
                    throw new IOException("No address");
                }
                for (var address : addresses) {
                    if (HotProductLinkService.isInternalAddress(address)) {
                        throw BusinessException.badRequest("商品链接指向了不可访问的内部地址，已停止解析。");
                    }
                }
            } catch (IOException ex) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "无法解析拼多多官方商城域名，请稍后重试。");
            }
        }
    }

    /** Package-visible deterministic mapper; returns null when this is not a product page. */
    HotLinkProduct parseProductPage(String html, String finalUrl) {
        JsonNode raw = extractRawData(html);
        if (raw == null) {
            return null;
        }
        JsonNode store = raw.path("stores").path("store");
        if (!store.isObject()) {
            store = raw.path("store");
        }
        JsonNode data = store.has("initDataObj") ? store.path("initDataObj") : store.path("data");
        if (data.path("needLogin").asBoolean(false)
                || (data.has("hasLogin") && !data.path("hasLogin").asBoolean(true))) {
            throw sessionExpired();
        }
        JsonNode goods = findGoods(data);
        if (goods == null) {
            if (store.has("errorRedirectUrl") || html.contains("psnl_verification")
                    || html.toLowerCase(Locale.ROOT).contains("verifyauthtoken")) {
                throw sessionOrVerification(html);
            }
            return null;
        }
        String externalId = firstText(goods, "goodsID", "goodsId", "goods_id", "goodsIdStr");
        if (externalId.isEmpty() || externalId.length() > 128) {
            return null;
        }
        String title = SearchJson.oneLine(firstText(goods, "goodsName", "goodsTitle", "goods_name", "title"), 500);
        List<String> warnings = new ArrayList<>();
        if (title.isEmpty()) {
            title = "未命名商品";
            warnings.add("拼多多网页未返回商品名称，请核对后使用。");
        }
        BigDecimal price = firstYuan(goods, "minGroupPrice", "groupPrice", "goodsPrice", "price");
        BigDecimal normal = firstYuan(goods, "minNormalPrice", "normalPrice", "marketPrice");
        BigDecimal originalPrice = normal != null && price != null && normal.compareTo(price) > 0 ? normal : null;
        if (price == null) {
            warnings.add("拼多多网页未返回参考价，请到商品页面核对。");
        }
        LinkedHashSet<String> images = new LinkedHashSet<>();
        for (String key : List.of("goodsGallery", "gallery", "goodsImages", "topGallery", "banner",
                "viewImageData", "imageData")) {
            collectUrls(goods.get(key), images);
        }
        String main = SearchJson.safeHttpUrl(firstText(goods, "goodsImageUrl", "imgUrl", "hdThumbUrl",
                "goodsThumbUrl", "thumbUrl", "mainImage", "imageUrl"));
        if (main.isEmpty() && !images.isEmpty()) {
            main = images.iterator().next();
        }
        if (!main.isEmpty()) {
            images.remove(main);
        } else {
            warnings.add("拼多多网页未返回主图，请手动补充商品素材。");
        }
        LinkedHashSet<String> detail = new LinkedHashSet<>();
        for (String key : List.of("detailGallery", "detailImages", "goodsDetail", "goodsDetailImages",
                "detailImageList", "descImages")) {
            collectUrls(goods.get(key), detail);
        }
        images.stream().filter(url -> !detail.contains(url)).limit(MAX_IMAGES).forEach(detail::add);
        List<String> detailImages = detail.stream().limit(MAX_IMAGES).toList();
        LinkedHashSet<String> videos = new LinkedHashSet<>();
        for (String key : List.of("videoGallery", "videoUrls", "goodsVideoUrl", "videoUrl", "video")) {
            collectUrls(goods.get(key), videos);
        }
        List<String> videoUrls = videos.stream().limit(5).toList();
        JsonNode mall = goods.path("mall");
        String shopName = SearchJson.oneLine(firstNonEmpty(mall.path("mallName").asText(""),
                mall.path("shopName").asText(""), firstText(goods, "mallName", "shopName", "mallTitle")), 200);
        String brand = SearchJson.oneLine(firstText(goods, "brandName", "brand", "brand_name"), 100);
        String category = SearchJson.oneLine(firstText(goods, "categoryName", "catName", "optName", "category_name"), 200);
        String description = SearchJson.oneLine(firstText(goods, "goodsDesc", "goodsDescription", "desc"), 2000);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("goodsId", externalId);
        attributes.put("sourceType", DATA_SOURCE);
        String mallId = firstText(mall, "mallID", "mallId");
        if (!mallId.isEmpty()) {
            attributes.put("mallId", SearchJson.oneLine(mallId, 80));
        }
        return new HotLinkProduct(null, "拼多多", PROVIDER, "拼多多移动网页版商品详情",
                finalUrl, externalId, title, title, shopName, brand, category, description,
                price, main, detailImages, videoUrls, attributes,
                List.copyOf(warnings), Instant.now(), null, List.<HotLinkAsset>of(), List.<String>of());
    }

    private static JsonNode findGoods(JsonNode data) {
        for (String key : List.of("goods", "goodsDetail", "goodsData", "goodsInfo")) {
            JsonNode candidate = data.path(key);
            if (candidate.isObject() && !firstText(candidate, "goodsID", "goodsId", "goodsName").isEmpty()) {
                return candidate;
            }
        }
        return null;
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = SearchJson.text(node, field).trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static BigDecimal firstYuan(JsonNode goods, String... fields) {
        for (String field : fields) {
            BigDecimal value = SearchJson.yuanFromCents(goods, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static void collectUrls(JsonNode node, Set<String> destination) {
        if (destination.size() >= MAX_IMAGES) {
            return;
        }
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isTextual()) {
            String url = SearchJson.safeHttpUrl(node.asText());
            if (!url.isEmpty()) {
                destination.add(url);
            }
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectUrls(child, destination);
            }
            return;
        }
        if (node.isObject()) {
            for (String key : List.of("url", "imageUrl", "imgUrl", "src", "videoUrl")) {
                if (node.has(key)) {
                    collectUrls(node.get(key), destination);
                    break;
                }
            }
        }
    }

    /**
     * Extracts the balanced JSON object assigned to window.rawData. The HTML can
     * contain unrelated scripts and braces inside strings, so a simple regular
     * expression is deliberately not used.
     */
    static String extractRawDataJson(String html) {
        if (html == null) {
            return null;
        }
        int marker = html.indexOf(RAW_MARKER);
        while (marker >= 0) {
            int index = marker + RAW_MARKER.length();
            while (index < html.length() && Character.isWhitespace(html.charAt(index))) {
                index++;
            }
            if (index < html.length() && html.charAt(index) == '=') {
                index++;
                while (index < html.length() && Character.isWhitespace(html.charAt(index))) {
                    index++;
                }
                if (index < html.length() && html.charAt(index) == '{') {
                    int end = matchingBrace(html, index);
                    if (end > index) {
                        return html.substring(index, end + 1);
                    }
                }
            }
            marker = html.indexOf(RAW_MARKER, marker + RAW_MARKER.length());
        }
        return null;
    }

    private static int matchingBrace(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int index = start; index < text.length(); index++) {
            char current = text.charAt(index);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    inString = false;
                }
                continue;
            }
            if (current == '"') {
                inString = true;
            } else if (current == '{') {
                depth++;
            } else if (current == '}' && --depth == 0) {
                return index;
            }
            if (index - start > 20_000_000) {
                return -1;
            }
        }
        return -1;
    }

    private JsonNode extractRawData(String html) {
        String json = extractRawDataJson(html);
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            return root != null && root.isObject() ? root : null;
        } catch (JsonProcessingException ignored) {
            return null;
        }
    }

    private HotSearchItem mapItem(JsonNode item, String baseUrl) {
        String externalId = SearchJson.text(item, "goodsID");
        if (externalId.isEmpty() || externalId.length() > 128) {
            return null;
        }
        String title = SearchJson.oneLine(SearchJson.text(item, "goodsName"), 500);
        List<String> warnings = new ArrayList<>();
        if (title.isEmpty()) {
            title = "未命名商品";
            warnings.add("拼多多网页未返回商品名称，请核对后使用。");
        }

        BigDecimal listedPrice = SearchJson.yuanFromCents(item, "price");
        BigDecimal shownPrice = yuanFromPriceInfo(item.path("priceInfo").asText(""));
        BigDecimal price = shownPrice != null ? shownPrice : listedPrice;
        BigDecimal originalPrice = shownPrice != null && listedPrice != null && listedPrice.compareTo(shownPrice) > 0
                ? listedPrice : null;
        if (price == null) {
            warnings.add("拼多多网页未返回参考价，请到商品页面核对。");
        }

        String mainImage = SearchJson.safeHttpUrl(SearchJson.text(item, "imgUrl"));
        if (mainImage.isEmpty()) {
            warnings.add("拼多多网页未返回主图，请手动补充商品素材。");
        }
        String salesTip = SearchJson.oneLine(SearchJson.text(item, "salesTip"), 120);
        String shopName = "";
        String mallId = SearchJson.text(item.path("mallEntrance"), "mall_id");
        if (mallId.isEmpty()) {
            mallId = SearchJson.text(item, "mallId");
        }
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("goodsId", externalId);
        attributes.put("sourceType", "拼多多移动网页版搜索结果");
        if (!mallId.isEmpty()) {
            attributes.put("mallId", SearchJson.oneLine(mallId, 80));
        }

        List<String> detailImages = List.of();
        List<String> videoUrls = List.of();
        return new HotSearchItem(
                "PINDUODUO", "拼多多", PROVIDER, DATA_SOURCE,
                OfficialMallCatalog.storefrontHome(com.productwarehouse.media.dto.HotSearchPlatform.PINDUODUO),
                externalId, title, title, shopName, "", "", "", price, originalPrice,
                null, null, salesTip, mainImage, detailImages, videoUrls, attributes,
                List.copyOf(warnings), Instant.now(), null, List.of(), List.of());
    }

    /** Current page values such as "18.81" are yuan, unlike the numeric fen price. */
    private static BigDecimal yuanFromPriceInfo(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replace(",", "").replace("¥", "").replace("￥", "").trim();
        if (!cleaned.matches("\\d{1,9}(\\.\\d{1,2})?")) {
            return null;
        }
        try {
            return new BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String cookieHeader(String raw) {
        String cookie = trim(raw);
        if (cookie.regionMatches(true, 0, "Cookie:", 0, 7)) {
            cookie = cookie.substring(7).trim();
        }
        if (cookie.contains("\r") || cookie.contains("\n")) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "拼多多网页会话配置无效");
        }
        return cookie;
    }

    private static BusinessException sessionExpired() {
        return BusinessException.badRequest(
                "拼多多网页会话未登录或已过期。请先在普通浏览器登录拼多多移动商城，再更新服务端 "
                        + "APP_PINDUODUO_H5_COOKIE 并重启");
    }

    private static BusinessException sessionOrVerification(String evidence) {
        String lower = evidence == null ? "" : evidence.toLowerCase(Locale.ROOT);
        if (lower.contains("psnl_verification") || lower.contains("verifyauthtoken")
                || lower.contains("安全验证") || lower.contains("obtain_captcha")) {
            return gateway("拼多多网页要求安全验证。请在普通浏览器打开拼多多完成验证，"
                    + "再使用已验证的登录会话更新服务端配置；系统不会自动破解或绕过验证");
        }
        if (lower.contains("login.html") || lower.contains("扫码登录") || lower.contains("手机登录")) {
            return sessionExpired();
        }
        return gateway("拼多多网页未返回可识别的商品结果，可能要求登录、安全验证或页面结构已变化");
    }

    private static BusinessException gateway(String message) {
        return new BusinessException(HttpStatus.BAD_GATEWAY, message);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
