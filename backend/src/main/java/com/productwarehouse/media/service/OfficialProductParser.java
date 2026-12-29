package com.productwarehouse.media.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.media.dto.HotLinkProduct;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads only fields that an official product page exposes to an anonymous
 * browser. It never calls private merchant APIs, never logs in, and never
 * invents missing price / stock / SKU values.
 */
@Component
@RequiredArgsConstructor
public class OfficialProductParser {

    public static final String PROVIDER = "官方商城公开商品页";
    public static final String DATA_SOURCE = "OFFICIAL_LINK";

    private static final Pattern META_TAG = Pattern.compile("<meta\\b[^>]*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))");
    private static final Pattern SCRIPT = Pattern.compile(
            "<script\\b([^>]*)>(.*?)</script\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MEDIA_TAG = Pattern.compile(
            "<(img|video)\\b[^>]*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile(
            "<title\\b[^>]*>(.*?)</title\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern PRICE_NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Set<String> GENERIC_TITLES = Set.of(
            "抖音", "抖音商城", "微信小店", "快手", "快手电商", "快手小店", "商品详情", "电商", "商城");

    private final ObjectMapper objectMapper;

    public HotLinkProduct parse(PlatformType platform, URI sourceUri, String html) {
        if (html == null || html.isBlank()) {
            throw unreadable(platform);
        }
        if (platform == PlatformType.WECHAT && "store.weixin.qq.com".equalsIgnoreCase(sourceUri.getHost())) {
            HotLinkProduct wechat = parseWeChatProduct(sourceUri, html);
            if (wechat != null) {
                return wechat;
            }
        }
        return parseStructuredPage(platform, sourceUri, html);
    }

    /**
     * WeChat's official web shop embeds the product data as {@code window.data = {...};}.
     * Newer versions also expose product galleries and videos in that public data or
     * as regular HTML media tags. The walk is deliberately key-driven (img/image/pic/
     * video-like names) and ignores logos, avatars, icons and QR codes. Price and SKU
     * stay unknown because the share page does not expose them reliably.
     */
    private HotLinkProduct parseWeChatProduct(URI sourceUri, String html) {
        JsonNode data = readWindowData(html);
        if (data == null) {
            return null;
        }
        String errorTitle = text(data.path("error").path("title"));
        JsonNode resp = data.path("resp");
        int code = resp.path("code").isNumber() ? resp.path("code").asInt() : 0;
        if (!errorTitle.isBlank() || code != 0) {
            String detail = !errorTitle.isBlank() ? errorTitle : text(resp.path("msg"));
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "微信小店页面提示“" + (detail.isBlank() ? "商品链接无效或已下架" : detail) + "”，请确认商品仍在售。");
        }
        JsonNode info = data.path("productInfo");
        String title = cleanText(text(info.path("title")), 255);
        if (title.isBlank()) {
            return null;
        }
        String copyWxappUrl = text(info.path("copyWxappUrl"));
        String shopName = "";
        Matcher shopMatcher = Pattern.compile("微信小店://([^/]+)/").matcher(copyWxappUrl);
        if (shopMatcher.find()) {
            shopName = limit(shopMatcher.group(1).trim(), 128);
        }
        String poster = sanitizeImage(text(data.path("posterImageUrl")), sourceUri);
        LinkedHashSet<String> imageSet = new LinkedHashSet<>();
        LinkedHashSet<String> videoSet = new LinkedHashSet<>();
        if (poster != null) {
            imageSet.add(poster);
        }
        // productInfo is the stable public entry; walking the whole response also
        // catches detail galleries placed beside it by newer web shop releases.
        collectMedia(data.path("productInfo"), "IMAGE", sourceUri, imageSet, videoSet);
        collectMedia(data, "IMAGE", sourceUri, imageSet, videoSet);
        collectHtmlMedia(html, sourceUri, imageSet, videoSet);
        List<String> images = imageSet.stream().limit(50).toList();
        List<String> videos = videoSet.stream().limit(5).toList();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("官方来源", "微信小店");
        if (!copyWxappUrl.isBlank()) {
            attributes.put("微信小店商品标识", limit(copyWxappUrl, 128));
        }
        String externalId = limit(copyWxappUrl.isBlank() ? lastPathSegment(sourceUri) : copyWxappUrl, 128);
        List<String> warnings = warningsFor(null);
        return build(PlatformType.WECHAT, sourceUri, externalId, title, shopName, "", "", "",
                null, images, videos, attributes, warnings);
    }

    /** Collects URL values below keys that mean product imagery or video. */
    private void collectMedia(JsonNode node, String inheritedKind, URI base,
                              LinkedHashSet<String> images, LinkedHashSet<String> videos) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(item -> collectMedia(item, inheritedKind, base, images, videos));
            return;
        }
        if (!node.isObject()) {
            return;
        }
        var fields = node.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String key = normalizedKey(entry.getKey());
            JsonNode value = entry.getValue();
            if (isExcludedMediaKey(key)) {
                continue;
            }
            boolean video = isVideoKey(key);
            boolean image = isImageKey(key);
            if (value.isTextual()) {
                if (video) {
                    addMediaText(value.asText(), base, null, videos);
                } else if (image) {
                    addMediaText(value.asText(), base, images, null);
                }
            } else if (value.isContainerNode()) {
                if (video) {
                    collectKind(value, "VIDEO", base, images, videos);
                } else if (image) {
                    collectKind(value, "IMAGE", base, images, videos);
                } else {
                    collectMedia(value, inheritedKind, base, images, videos);
                }
            }
        }
    }

    /** Inside an image/video container, child key names still take precedence. */
    private void collectKind(JsonNode node, String kind, URI base,
                             LinkedHashSet<String> images, LinkedHashSet<String> videos) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isTextual()) {
            if ("VIDEO".equals(kind)) {
                addMediaText(node.asText(), base, null, videos);
            } else {
                addMediaText(node.asText(), base, images, null);
            }
            return;
        }
        if (node.isArray()) {
            node.forEach(item -> collectKind(item, kind, base, images, videos));
            return;
        }
        if (!node.isObject()) {
            return;
        }
        var fields = node.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String key = normalizedKey(entry.getKey());
            JsonNode value = entry.getValue();
            if (isExcludedMediaKey(key)) {
                continue;
            }
            if (isVideoKey(key)) {
                collectKind(value, "VIDEO", base, images, videos);
            } else if (isImageKey(key)) {
                collectKind(value, "IMAGE", base, images, videos);
            } else {
                collectKind(value, kind, base, images, videos);
            }
        }
    }

    private static void addMediaText(String raw, URI base, LinkedHashSet<String> images,
                                     LinkedHashSet<String> videos) {
        String url = sanitizeImage(raw, base);
        if (url == null) {
            return;
        }
        if (images != null && images.size() < 50) {
            images.add(url);
        }
        if (videos != null && videos.size() < 5) {
            videos.add(url);
        }
    }

    private static String normalizedKey(String key) {
        return key == null ? "" : key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }

    private static boolean isExcludedMediaKey(String key) {
        return key.contains("avatar") || key.contains("logo") || key.contains("icon")
                || key.contains("qrcode") || key.contains("qrCode".toLowerCase(Locale.ROOT))
                || key.contains("emoji") || key.contains("emoji") || key.contains("badge");
    }

    private static boolean isVideoKey(String key) {
        return key.contains("video") || key.contains("movie");
    }

    private static boolean isImageKey(String key) {
        // Bare url/src/href fields are ambiguous inside generic objects. Image-specific
        // names such as imageUrl/imgUrl/thumbUrl, however, are common gallery payload keys
        // and must not be discarded merely because they contain "url".
        if (key.isEmpty() || key.equals("url") || key.equals("src")
                || key.equals("href") || key.equals("link")) {
            return false;
        }
        return key.contains("img") || key.contains("image") || key.contains("pic")
                || key.contains("photo") || key.contains("poster") || key.contains("thumb")
                || key.contains("cover") || key.contains("gallery");
    }

    /** Fallback for image/video tags rendered directly in the public HTML. */
    private static void collectHtmlMedia(String html, URI base, LinkedHashSet<String> images,
                                         LinkedHashSet<String> videos) {
        Matcher matcher = MEDIA_TAG.matcher(html);
        while (matcher.find()) {
            String tag = matcher.group(1).toLowerCase(Locale.ROOT);
            Map<String, String> attrs = attributes(matcher.group());
            if ("video".equals(tag)) {
                String poster = sanitizeImage(attrs.get("poster"), base);
                if (poster != null && isLikelyWeChatMediaHost(poster) && images.size() < 50) {
                    images.add(poster);
                }
                for (String key : List.of("src", "data-src")) {
                    addDomMedia(attrs.get(key), base, videos, true);
                }
            } else {
                for (String key : List.of("src", "data-src", "data-original")) {
                    addDomMedia(attrs.get(key), base, images, false);
                }
            }
        }
    }

    private static void addDomMedia(String raw, URI base, LinkedHashSet<String> target, boolean video) {
        String url = sanitizeImage(raw, base);
        if (url == null || (!video && target.size() >= 50) || (video && target.size() >= 5)) {
            return;
        }
        if (isLikelyWeChatMediaHost(url)) {
            target.add(url);
        }
    }

    private static boolean isLikelyWeChatMediaHost(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) {
                return false;
            }
            host = host.toLowerCase(Locale.ROOT);
            return host.endsWith("mmecimage.cn") || host.endsWith("wxqcloud.qq.com.cn")
                    || host.endsWith("mmbiz.qpic.cn") || host.endsWith("res.wx.qq.com")
                    || host.endsWith("gtimg.com");
        } catch (Exception ex) {
            return false;
        }
    }

    private JsonNode readWindowData(String html) {
        int marker = html.indexOf("window.data");
        if (marker < 0) {
            return null;
        }
        int equals = html.indexOf('=', marker + "window.data".length());
        if (equals < 0) {
            return null;
        }
        int brace = html.indexOf('{', equals + 1);
        if (brace < 0) {
            return null;
        }
        int end = balancedObjectEnd(html, brace);
        if (end < 0) {
            return null;
        }
        try {
            return objectMapper.readTree(html.substring(brace, end + 1));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int balancedObjectEnd(String source, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
            } else if (ch == '"') {
                inString = true;
            } else if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * Generic structured fallback for other official product pages that render
     * OpenGraph or schema.org Product metadata server-side. Pages that only ship
     * a JavaScript shell are reported as unreadable instead of guessed.
     */
    private HotLinkProduct parseStructuredPage(PlatformType platform, URI sourceUri, String html) {
        String label = platformLabel(platform);
        Map<String, List<String>> meta = metaTags(html);
        JsonNode product = jsonLdProduct(html);

        String jsonName = product == null ? "" : cleanText(text(product.path("name")), 255);
        String ogTitle = limit(cleanText(first(meta, "og:title"), 255), 255);
        String twitterTitle = limit(cleanText(first(meta, "twitter:title"), 255), 255);
        String docTitle = limit(cleanText(firstMatch(TITLE, html, 1), 255), 255);
        boolean trustedMetaTitle = !ogTitle.isBlank() || !twitterTitle.isBlank();
        boolean trustedDocTitle = product != null || trustedMetaTitle || !first(meta, "og:image").isBlank();
        String title = firstUsableTitle(jsonName, ogTitle, twitterTitle, trustedDocTitle ? docTitle : "");
        if (title.isBlank()) {
            throw unreadable(platform);
        }

        String description = "";
        String brand = "";
        String category = "";
        BigDecimal price = null;
        String currency = "";
        List<String> images = new ArrayList<>();
        List<String> videos = new ArrayList<>();
        if (product != null) {
            description = cleanText(text(product.path("description")), 10000);
            brand = limit(cleanText(extractTextOrName(product.path("brand")), 128), 128);
            JsonNode categoryNode = product.path("category");
            category = limit(cleanText(categoryNode.isArray() && !categoryNode.isEmpty()
                    ? categoryNode.get(0).asText() : text(categoryNode), 128), 128);
            collectImages(product.path("image"), sourceUri, images);
            collectVideos(product.path("video"), sourceUri, videos);
            price = extractOfferPrice(product.path("offers"));
            currency = limit(extractOfferCurrency(product.path("offers")), 16);
        }
        if (description.isBlank()) {
            description = cleanText(firstNonBlank(first(meta, "og:description"),
                    first(meta, "twitter:description"), first(meta, "description")), 10000);
        }
        if (images.isEmpty()) {
            collectMetaImages(meta, sourceUri, images);
        }
        if (videos.isEmpty()) {
            for (String key : List.of("og:video", "og:video:url", "og:video:secure_url", "twitter:player:stream")) {
                List<String> values = meta.get(key);
                if (values != null) {
                    values.forEach(value -> addVideo(value, sourceUri, videos));
                }
            }
        }
        if (price == null) {
            price = parsePrice(firstNonBlank(first(meta, "product:price:amount"), first(meta, "og:price:amount")));
        }
        if (currency.isBlank()) {
            currency = limit(cleanText(firstNonBlank(first(meta, "product:price:currency"),
                    first(meta, "og:price:currency")), 16), 16);
        }

        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("官方来源", label);
        if (!brand.isBlank()) {
            attributes.put("品牌", brand);
        }
        if (!category.isBlank()) {
            attributes.put("页面类目", category);
        }
        if (!currency.isBlank()) {
            attributes.put("币种", currency);
        }
        String externalId = product == null ? "" : firstNonBlank(text(product.path("sku")),
                text(product.path("productID")), text(product.path("mpn")));
        if (externalId.isBlank()) {
            externalId = lastPathSegment(sourceUri);
        }

        return build(platform, sourceUri, limit(externalId, 128), title, "", brand, category,
                description,
                price, new ArrayList<>(new LinkedHashSet<>(images)), videos, attributes, warningsFor(price));
    }

    private HotLinkProduct build(PlatformType platform, URI sourceUri, String externalId, String title,
                                 String shopName, String brand, String category, String description,
                                 BigDecimal price, List<String> images, List<String> videos,
                                 Map<String, Object> attributes,
                                 List<String> warnings) {
        String mainImage = images.isEmpty() ? null : images.get(0);
        return new HotLinkProduct(
                platform,
                platformLabel(platform),
                PROVIDER,
                DATA_SOURCE,
                sourceUri.toString(),
                externalId,
                title,
                title,
                shopName.isBlank() ? null : shopName,
                brand.isBlank() ? null : brand,
                category.isBlank() ? null : category,
                description.isBlank() ? null : description,
                price,
                mainImage,
                List.copyOf(images),
                List.copyOf(videos),
                attributes,
                List.copyOf(warnings),
                Instant.now(),
                null,
                List.of(),
                List.of()
        );
    }

    private static List<String> warningsFor(BigDecimal price) {
        List<String> warnings = new ArrayList<>();
        if (price == null) {
            warnings.add("官方页面未公开展示价格，请在商品表单中手动填写 SKU 价格与库存。");
        }
        warnings.add("官方页面仅提供公开展示的字段，商品规格、库存与素材请在上架前人工核对。");
        return warnings;
    }

    private static BusinessException unreadable(PlatformType platform) {
        return new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY,
                "未能从该" + platformLabel(platform) + "页面读取到商品信息：该页面可能需要登录或由脚本动态加载，"
                        + "当前仅支持可直接读取的公开发布页。请打开原链接核对，或手动填写商品表单。");
    }

    public static String platformLabel(PlatformType platform) {
        return switch (platform) {
            case DOUYIN -> "抖音商城";
            case WECHAT -> "微信小店";
            case KUAISHOU -> "快手小店";
        };
    }

    // ------------------------------------------------------------------ parsing helpers

    private static Map<String, List<String>> metaTags(String html) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        Matcher tag = META_TAG.matcher(html);
        while (tag.find()) {
            Map<String, String> attrs = attributes(tag.group());
            String key = firstNonBlank(attrs.get("property"), attrs.get("name"), attrs.get("itemprop"));
            String content = attrs.get("content");
            if (!key.isBlank() && content != null) {
                result.computeIfAbsent(key.toLowerCase(Locale.ROOT), ignored -> new ArrayList<>())
                        .add(HtmlUtils.htmlUnescape(content).trim());
            }
        }
        return result;
    }

    private static Map<String, String> attributes(String tag) {
        Map<String, String> attrs = new LinkedHashMap<>();
        Matcher matcher = ATTRIBUTE.matcher(tag);
        while (matcher.find()) {
            String value = matcher.group(2) != null ? matcher.group(2)
                    : matcher.group(3) != null ? matcher.group(3) : matcher.group(4);
            attrs.putIfAbsent(matcher.group(1).toLowerCase(Locale.ROOT), value);
        }
        return attrs;
    }

    private JsonNode jsonLdProduct(String html) {
        Matcher script = SCRIPT.matcher(html);
        while (script.find()) {
            if (!script.group(1).toLowerCase(Locale.ROOT).contains("application/ld+json")) {
                continue;
            }
            String body = script.group(2).trim();
            body = body.replaceFirst("(?s)^<!--", "").replaceFirst("(?s)-->$", "").trim();
            body = body.replaceFirst("(?s)^//\\s*<!\\[CDATA\\[", "").replaceFirst("(?s)//\\s*\\]\\]>$", "").trim();
            if (body.isBlank()) {
                continue;
            }
            try {
                JsonNode found = findProduct(objectMapper.readTree(body));
                if (found != null) {
                    return found;
                }
            } catch (Exception ignored) {
                // Malformed JSON-LD must not break other page metadata.
            }
        }
        return null;
    }

    private static JsonNode findProduct(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            JsonNode type = node.get("@type");
            if (type != null) {
                List<String> names = new ArrayList<>();
                if (type.isArray()) {
                    type.forEach(item -> names.add(item.asText("")));
                } else {
                    names.add(type.asText(""));
                }
                boolean productType = names.stream().map(value -> value.toLowerCase(Locale.ROOT))
                        .anyMatch(value -> value.contains("product"));
                if (productType && (node.has("name") || node.has("image") || node.has("offers"))) {
                    return node;
                }
            }
            if (node.has("@graph")) {
                JsonNode graph = findProduct(node.get("@graph"));
                if (graph != null) {
                    return graph;
                }
            }
            var fields = node.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                if ("@graph".equals(entry.getKey())) {
                    continue;
                }
                JsonNode child = entry.getValue();
                if (child.isContainerNode()) {
                    JsonNode found = findProduct(child);
                    if (found != null) {
                        return found;
                    }
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                JsonNode found = findProduct(item);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String firstUsableTitle(String... candidates) {
        for (String candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String value = candidate.trim();
            if (value.isBlank() || GENERIC_TITLES.contains(value)) {
                continue;
            }
            return value;
        }
        return "";
    }

    private static void collectImages(JsonNode node, URI base, List<String> out) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isTextual()) {
            addImage(node.asText(), base, out);
        } else if (node.isArray()) {
            node.forEach(item -> collectImages(item, base, out));
        } else if (node.isObject()) {
            addImage(text(node.path("url")), base, out);
            addImage(text(node.path("contentUrl")), base, out);
        }
    }

    private static void collectMetaImages(Map<String, List<String>> meta, URI base, List<String> out) {
        for (String key : List.of("og:image", "og:image:url", "og:image:secure_url", "twitter:image", "twitter:image:src")) {
            List<String> values = meta.get(key);
            if (values != null) {
                values.forEach(value -> addImage(value, base, out));
            }
        }
    }

    private static void collectVideos(JsonNode node, URI base, List<String> out) {
        if (node == null || node.isNull() || out.size() >= 5) {
            return;
        }
        if (node.isTextual()) {
            addVideo(node.asText(), base, out);
        } else if (node.isArray()) {
            node.forEach(item -> collectVideos(item, base, out));
        } else if (node.isObject()) {
            addVideo(text(node.path("contentUrl")), base, out);
            addVideo(text(node.path("url")), base, out);
            if (out.isEmpty()) {
                addVideo(text(node.path("embedUrl")), base, out);
            }
        }
    }

    private static void addVideo(String raw, URI base, List<String> out) {
        String video = sanitizeImage(raw, base);
        if (video != null && out.size() < 5 && !out.contains(video)) {
            URI uri = URI.create(video);
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            // Only direct video files are downloaded. HLS/DASH manifests need a
            // media pipeline not present in this application and are skipped.
            if (path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".mov")
                    || path.endsWith(".webm")) {
                out.add(video);
            }
        }
    }

    private static void addImage(String raw, URI base, List<String> out) {
        String image = sanitizeImage(raw, base);
        if (image != null && out.size() < 12 && !out.contains(image)) {
            out.add(image);
        }
    }

    private static String sanitizeImage(String raw, URI base) {
        if (raw == null) {
            return null;
        }
        String candidate = raw.trim();
        if (candidate.isEmpty() || candidate.length() > 1020) {
            return null;
        }
        if (candidate.startsWith("//")) {
            candidate = base.getScheme() + ":" + candidate;
        }
        try {
            URI resolved = base.resolve(candidate);
            String scheme = resolved.getScheme();
            if (resolved.getHost() == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
                return null;
            }
            String value = resolved.toString();
            return value.length() <= 1024 ? value : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static BigDecimal extractOfferPrice(JsonNode offers) {
        if (offers == null || offers.isNull()) {
            return null;
        }
        if (offers.isArray()) {
            for (JsonNode offer : offers) {
                BigDecimal price = extractOfferPrice(offer);
                if (price != null) {
                    return price;
                }
            }
            return null;
        }
        if (!offers.isObject()) {
            return null;
        }
        for (String key : List.of("price", "lowPrice", "highPrice")) {
            JsonNode value = offers.get(key);
            if (value != null && !value.isNull()) {
                BigDecimal parsed = value.isNumber() ? value.decimalValue() : parsePrice(value.asText());
                if (parsed != null) {
                    return parsed;
                }
            }
        }
        return null;
    }

    private static String extractOfferCurrency(JsonNode offers) {
        if (offers == null || offers.isNull()) {
            return "";
        }
        if (offers.isArray()) {
            for (JsonNode offer : offers) {
                String currency = extractOfferCurrency(offer);
                if (!currency.isBlank()) {
                    return currency;
                }
            }
        }
        return offers.isObject() ? text(offers.path("priceCurrency")) : "";
    }

    private static BigDecimal parsePrice(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Matcher matcher = PRICE_NUMBER.matcher(raw.replace(",", ""));
        if (!matcher.find()) {
            return null;
        }
        try {
            return new BigDecimal(matcher.group());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String extractTextOrName(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isArray() && !node.isEmpty()) {
            return extractTextOrName(node.get(0));
        }
        return text(node.path("name"));
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        return node.isValueNode() ? node.asText("") : "";
    }

    private static String first(Map<String, List<String>> meta, String key) {
        List<String> values = meta.get(key);
        return values == null || values.isEmpty() ? "" : values.get(0);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String firstMatch(Pattern pattern, String source, int group) {
        Matcher matcher = pattern.matcher(source);
        return matcher.find() ? matcher.group(group) : "";
    }

    private static String cleanText(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        String decoded = HtmlUtils.htmlUnescape(raw);
        String plain = TAG.matcher(decoded).replaceAll(" ");
        plain = HtmlUtils.htmlUnescape(plain).replace('\u00A0', ' ');
        plain = plain.replaceAll("\\s+", " ").trim();
        return limit(plain, maxLength);
    }

    private static String limit(String value, int maxCodePoints) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.codePointCount(0, trimmed.length()) <= maxCodePoints) {
            return trimmed;
        }
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, maxCodePoints));
    }

    private static String lastPathSegment(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isBlank() || "/".equals(path)) {
            return uri.getHost() == null ? "" : uri.getHost();
        }
        String[] parts = path.split("/");
        return parts.length == 0 ? "" : parts[parts.length - 1];
    }
}
