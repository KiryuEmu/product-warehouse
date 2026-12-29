package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.media.dto.HotLinkProduct;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns visible text read from the WeChat Kuaishou mini-program window into a
 * reviewable product draft. This parser is deliberately pure: the Windows
 * helper performs UI Automation and this class only interprets the captured
 * text. It never contacts Kuaishou and never fabricates fields that are not
 * present in the visible window.
 */
@Component
public class KuaishouWindowCaptureParser {

    public static final String PROVIDER = "微信小程序窗口读取";
    /** Contains the marker the share dialog uses to distinguish this local capture from web links. */
    public static final String DATA_SOURCE = "微信小程序窗口读取（快手短视频，本地 UI Automation）";
    public static final String SOURCE_MARKER = "小程序窗口";
    static final String READ_MESSAGE =
            "已从微信内快手小程序窗口读取到商品信息（本地界面文本）。请在表单核对，并补充缺失字段后保存。";

    private static final Pattern TITLE_NOISE = Pattern.compile(
            "已售|已优惠|券后|到手价|活动价|秒杀价|同款低价|首单|满\\d+减\\d+|好评率|人逛过|店铺销量|粉丝数|总销量|"
                    + "小时|送达|发货|包邮|发出|无理由|退货|包退|立赔|资质保障|立即购买|加入购物车|立即抢购|进店|"
                    + "商品详情|价格说明|展开|收起|评价|店铺体验|商品质量|物流速度|客服表现|平均.*回复|"
                    + "电商服务由|科技有限公司提供|价格保护|^\\d+/\\d+$|^[¥￥]|^\\d+(?:\\.\\d+)?元?$|^\\d+款");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");
    private static final Pattern CURRENCY = Pattern.compile("[¥￥]\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)");
    private static final Pattern CAROUSEL = Pattern.compile("^\\d+/(\\d+)$");
    private static final Pattern SKU_COUNT = Pattern.compile("(\\d+)\\s*款\\s*可选");
    private static final Pattern SOLD = Pattern.compile("已售\\s*([0-9][0-9,]*(?:\\.[0-9]+)?\\s*(?:万|千|亿)?\\s*\\+?)\\s*件?");
    private static final Pattern DISCOUNT = Pattern.compile("已优惠\\s*([0-9][0-9,]*(?:\\.[0-9]+)?\\s*元?)");
    private static final Pattern RECENT_RATING = Pattern.compile("近30天好评率\\s*([0-9]+(?:\\.[0-9]+)?%)");
    private static final Pattern VISITED = Pattern.compile("([0-9][0-9,.]*\\s*(?:万|千|亿)?\\s*\\+?)人逛过");
    private static final Pattern SHOP_SALES = Pattern.compile("店铺销量\\s*([0-9][0-9,.]*\\s*(?:万|千|亿)?\\s*\\+?)");
    private static final Pattern GUARANTEE = Pattern.compile("退货|包退|立赔|保障|包换|保修|假一赔|极速退款|运费险");
    private static final Pattern DELIVERY = Pattern.compile(".*发货.*(?:送达|到达).*");
    private static final Pattern SHIP_FROM = Pattern.compile(".*(?:省|市|区|县).*发出$");
    private static final Pattern SAFE_NUMERIC_ID = Pattern.compile("\\d{6,24}");

    public Optional<HotLinkProduct> parse(List<String> rawTexts) {
        return parse(rawTexts, "", "");
    }

    public Optional<HotLinkProduct> parse(List<String> rawTexts, String pageProductId, String pageSellerId) {
        String safeProductId = pageProductId != null && SAFE_NUMERIC_ID.matcher(pageProductId).matches() ? pageProductId : "";
        String safeSellerId = pageSellerId != null && SAFE_NUMERIC_ID.matcher(pageSellerId).matches() ? pageSellerId : "";
        List<String> tokens = normalize(rawTexts);
        if (tokens.isEmpty()) {
            return Optional.empty();
        }
        String compact = String.join("", tokens);
        String joined = String.join("\n", tokens);
        boolean productPage = tokens.stream().anyMatch("商品详情"::equals)
                && tokens.stream().anyMatch(t -> t.contains("立即购买") || t.contains("加入购物车")
                || t.contains("立即抢购") || t.contains("进店") || t.contains("已售罄"));
        if (!productPage) {
            return Optional.empty();
        }

        int titleIndex = findTitleIndex(tokens);
        if (titleIndex < 0) {
            return Optional.empty();
        }
        String title = clip(tokens.get(titleIndex), 255);
        LinkedHashMap<String, Object> attributes = new LinkedHashMap<>();
        LinkedHashSet<String> warnings = new LinkedHashSet<>();
        attributes.put("分享来源", "微信小程序窗口读取（快手短视频）");
        if (!safeSellerId.isEmpty()) {
            attributes.put("平台店铺ID", safeSellerId);
        }

        // Price: the DOM exposes the amount as several text nodes ("¥", "7", ".", "58").
        BigDecimal price = null;
        String priceKind = null;
        Matcher currency = CURRENCY.matcher(compact);
        if (currency.find()) {
            try {
                price = new BigDecimal(currency.group(1).replace(",", ""));
                priceKind = priceKindBefore(compact, currency.start());
                attributes.put("价格类型", priceKind);
            } catch (NumberFormatException ignored) {
                // Leave price null and let the warning below ask for manual filling.
            }
        }
        Matcher discount = DISCOUNT.matcher(joined);
        if (discount.find()) {
            attributes.put("已优惠", discount.group(1).trim());
        }
        Matcher sold = SOLD.matcher(joined);
        if (sold.find()) {
            attributes.put("已售", "已售" + sold.group(1).replaceAll("\\s+", "") + "件");
        }
        Matcher rating = RECENT_RATING.matcher(joined);
        if (rating.find()) {
            attributes.put("近30天好评率", rating.group(1));
        }
        Matcher visited = VISITED.matcher(joined);
        if (visited.find()) {
            attributes.put("浏览热度", visited.group(1).replaceAll("\\s+", "") + "人逛过");
        }
        Matcher shopSales = SHOP_SALES.matcher(joined);
        if (shopSales.find()) {
            attributes.put("店铺销量", shopSales.group(1).replaceAll("\\s+", ""));
        }

        Matcher skuCount = SKU_COUNT.matcher(joined);
        Integer skuOptionCount = skuCount.find() ? Integer.valueOf(skuCount.group(1)) : null;
        if (skuOptionCount != null) {
            attributes.put("可选款式", skuOptionCount + "款可选");
        }
        Integer imageCount = null;
        for (String token : tokens) {
            Matcher carousel = CAROUSEL.matcher(token);
            if (carousel.matches()) {
                imageCount = Integer.valueOf(carousel.group(1));
                attributes.put("页面图片数", imageCount);
                break;
            }
        }

        // Service and fulfilment lines are meaningful but optional; only copy what is present.
        LinkedHashSet<String> guarantees = new LinkedHashSet<>();
        for (String token : tokens) {
            if (token.length() <= 20 && GUARANTEE.matcher(token).find()) {
                guarantees.add(token);
            }
        }
        if (!guarantees.isEmpty()) {
            attributes.put("服务保障", String.join("；", guarantees));
        }
        Optional<String> delivery = tokens.stream().filter(t -> t.length() <= 60 && DELIVERY.matcher(t).matches()).findFirst();
        delivery.ifPresent(t -> attributes.put("发货时效", t));
        tokens.stream().filter(t -> t.length() <= 30 && SHIP_FROM.matcher(t).matches()).findFirst()
                .ifPresent(t -> attributes.put("发货地", t));
        if (tokens.stream().anyMatch("包邮"::equals)) {
            attributes.put("运费", "包邮");
        }
        if (tokens.stream().anyMatch(t -> t.equals("现货") || t.equals("预售") || t.equals("已售罄"))) {
            attributes.put("货期状态", tokens.stream().filter(t -> t.equals("现货") || t.equals("预售") || t.equals("已售罄")).findFirst().orElse(""));
        }

        // Shop information is shown in the "店铺体验" card; its name is the text just before that label.
        int shopExperience = indexOf(tokens, "店铺体验");
        String shopName = null;
        if (shopExperience > 0) {
            String candidateName = tokens.get(shopExperience - 1);
            if (candidateName.length() <= 40 && !TITLE_NOISE.matcher(candidateName).find()
                    && !candidateName.matches("^[0-9.,%万+\\s-]+$")) {
                shopName = candidateName;
                attributes.put("店铺", shopName);
            }
            if (shopExperience + 1 < tokens.size()) {
                String ratingValue = tokens.get(shopExperience + 1);
                if (ratingValue.length() <= 12) {
                    attributes.put("店铺体验", ratingValue);
                }
            }
        }
        tokens.stream().filter(t -> t.startsWith("粉丝数") && t.length() <= 60).findFirst()
                .ifPresent(t -> attributes.put("店铺粉丝与总销量", t));
        tokens.stream().filter(t -> t.endsWith("秒回复") && t.length() <= 30).findFirst()
                .ifPresent(t -> attributes.put("客服表现", t));

        // Seller highlights: short, non-UI lines between the title and the fulfilment block.
        int highlightsEnd = tokens.size();
        for (int i = titleIndex + 1; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (token.equals("现货") || token.equals("预售") || token.startsWith("预计") || token.equals("包邮")
                    || token.startsWith("商品评价") || token.equals("店铺体验") || SHIP_FROM.matcher(token).matches()) {
                highlightsEnd = i;
                break;
            }
        }
        List<String> highlights = new ArrayList<>();
        for (int i = titleIndex + 1; i < highlightsEnd; i++) {
            String token = tokens.get(i);
            if (token.length() >= 3 && token.length() <= 40 && !TITLE_NOISE.matcher(token).find()
                    && CJK.matcher(token).find() && !token.equals(title) && !highlights.contains(token)) {
                highlights.add(token);
            }
        }

        // Product parameter pairs follow the last "商品详情" heading and stop at "展开"/"价格说明".
        Map<String, Object> parameters = parseParameters(tokens);
        if (!parameters.isEmpty()) {
            attributes.put("商品参数", parameters);
        }
        if (!highlights.isEmpty()) {
            attributes.put("卖点", String.join("；", highlights));
        }

        warnings.add("已读取微信内置「快手短视频」小程序窗口的当前可见文本（本地 UI Automation）；未调用快手官方接口，字段未经平台接口复核。");
        if (price == null) {
            warnings.add("页面未识别到参考价，请在表单中手工填写价格。");
        } else if ("券后价".equals(priceKind)) {
            warnings.add("参考价为页面显示的券后价，实际到手价与优惠条件以小程序下单页为准。");
        } else {
            warnings.add("参考价为页面显示价格，实际到手价与优惠条件以小程序下单页为准。");
        }
        if (skuOptionCount != null) {
            warnings.add("页面只显示“" + skuOptionCount + "款可选”，未读取具体规格、条码、价格或库存；系统未根据款数自动生成多条 SKU。");
        } else {
            warnings.add("页面未提供可结构化的 SKU 规格、条码或库存，请人工补充。");
        }
        if (safeProductId.isEmpty()) {
            warnings.add("页面地址未解析出商品编号，且未提供公开商品链接、类目或平台规格；不保证可与其他来源自动合并，请核对标题和店铺信息后在表单中手动保存，不自动发布。");
        } else {
            warnings.add("已从当前页面地址解析出商品编号；页面文本未提供可直接分享的公开链接、类目或平台规格，不保证可与其他来源自动合并，请核对标题和店铺信息后在表单中手动保存，不自动发布。");
        }

        List<String> highlightCopy = List.copyOf(highlights);
        HotLinkProduct product = new HotLinkProduct(
                PlatformType.KUAISHOU,
                "快手小店",
                PROVIDER,
                DATA_SOURCE,
                "",
                safeProductId,
                title,
                title,
                shopName,
                null,
                null,
                highlightCopy.isEmpty() ? null : String.join("\n", highlightCopy),
                price,
                null,
                List.of(),
                List.of(),
                Collections.unmodifiableMap(attributes),
                List.copyOf(warnings),
                Instant.now(),
                null,
                List.of(),
                List.of());
        return Optional.of(product);
    }

    private static List<String> normalize(List<String> rawTexts) {
        if (rawTexts == null || rawTexts.isEmpty()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>(rawTexts.size());
        for (String raw : rawTexts) {
            if (raw == null) {
                continue;
            }
            String normalized = raw.replace('\uFFFC', ' ')
                    .replaceAll("[\\u200B\\u200C\\u200D\\uFEFF]", "")
                    .replaceAll("\\s+", " ")
                    .strip();
            if (!normalized.isEmpty()) {
                tokens.add(normalized);
            }
        }
        return tokens;
    }

    private static int findTitleIndex(List<String> tokens) {
        int end = tokens.size();
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (token.startsWith("商品评价") || token.startsWith("该店铺其他商品评价")
                    || token.equals("店铺体验") || token.equals("商品质量")) {
                end = i;
                break;
            }
        }
        int bestIndex = -1;
        int bestLength = -1;
        for (int i = 0; i < end; i++) {
            String token = tokens.get(i);
            int length = token.codePointCount(0, token.length());
            if (length < 6 || length > 255) {
                continue;
            }
            if (TITLE_NOISE.matcher(token).find()) {
                continue;
            }
            int cjk = 0;
            Matcher matcher = CJK.matcher(token);
            while (matcher.find()) {
                cjk++;
            }
            if (cjk < 2) {
                continue;
            }
            if (length > bestLength) {
                bestLength = length;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    private static String priceKindBefore(String compact, int currencyStart) {
        for (String label : List.of("券后价", "券后", "到手价", "活动价", "秒杀价", "拼团价", "预售到手价", "预估到手价")) {
            if (compact.substring(0, currencyStart).endsWith(label)) {
                return "券后价".equals(label) || "券后".equals(label) ? "券后价" : label;
            }
        }
        return "页面参考价";
    }

    private static Map<String, Object> parseParameters(List<String> tokens) {
        int start = -1;
        for (int i = tokens.size() - 1; i >= 0; i--) {
            if (tokens.get(i).equals("商品详情")) {
                start = i + 1;
                break;
            }
        }
        if (start < 0) {
            return Map.of();
        }
        int end = tokens.size();
        for (int i = start; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (token.equals("展开") || token.equals("收起") || token.equals("价格说明")
                    || token.equals("进店") || token.contains("立即购买") || token.equals("商品评价")) {
                end = i;
                break;
            }
        }
        int count = end - start;
        if (count < 2 || count % 2 != 0) {
            return Map.of();
        }
        LinkedHashMap<String, Object> parameters = new LinkedHashMap<>();
        for (int i = start; i < end; i += 2) {
            String label = tokens.get(i);
            String value = tokens.get(i + 1);
            if (label.length() > 20 || value.length() > 200 || label.equals(value)
                    || label.matches("^[0-9.,%¥￥+\\s-]+$") || value.matches("^[¥￥]$")) {
                return Map.of();
            }
            parameters.put(label, value);
        }
        return parameters;
    }

    private static int indexOf(List<String> tokens, String target) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equals(target)) {
                return i;
            }
        }
        return -1;
    }

    private static String clip(String value, int maxCodePoints) {
        int length = value.codePointCount(0, value.length());
        if (length <= maxCodePoints) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }
}
