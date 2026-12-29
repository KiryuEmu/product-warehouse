package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.media.dto.HotLinkProduct;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the plain-text product share copied from the Kuaishou app.
 *
 * <p>Kuaishou product shares do not always contain a URL. A typical message is:
 * {@code 商品标题 ￥7.58 好物推荐，已售300+，100%好评，手慢无。长按复制此条消息，打开【快手】查看商品详情 <口令>}.
 * The trailing code is only useful inside the Kuaishou app; this parser never
 * returns, stores or logs it. Only fields actually present in the message are
 * exposed, and no outbound request is made.</p>
 */
@Component
public class KuaishouPlainTextShareParser {

    static final String PLATFORM = "KUAISHOU";
    static final String PROVIDER = "快手纯文字分享";
    static final String DATA_SOURCE = "快手纯文字分享（本地解析，未访问外部链接）";
    static final String SERVICE_MESSAGE =
            "已识别快手纯文字分享并提取文案中的可用商品信息；未访问外部链接、未生成 Goods 素材。"
                    + "请核对标题与参考价，并在表单中补充图片、SKU、库存与平台规格后保存";

    private static final int MAX_TITLE = 255;
    private static final int MAX_DESCRIPTION = 2000;
    private static final Pattern CALL_TO_ACTION = Pattern.compile(
            "(?:(?:长按|点击)?复制(?:此条|这条|本条)?(?:消息|文字|口令)?[，,。；;\\s]*(?:打开|前往)?\\s*"
                    + "|(?:打开|前往)\\s*)"
                    + "[【\\[]?(?:快手小店|快手极速版|快手)[】\\]]?\\s*(?:APP|App|app)?\\s*"
                    + "[，,\\s]*(?:查看商品详情|查看商品|直接购买|查看详情)");
    private static final Pattern CURRENCY_PRICE = Pattern.compile("[￥¥]\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)");
    private static final Pattern SALES = Pattern.compile("已售\\s*([0-9][0-9,.]*\\s*(?:万|千|亿)?\\s*\\+?)\\s*件?");
    private static final Pattern RATING = Pattern.compile("([0-9]{1,3}(?:\\.[0-9]+)?%)\\s*好评");
    private static final Pattern SELLER_COPY_START = Pattern.compile(
            "好物推荐|已售\\s*[0-9]|[0-9]{1,3}(?:\\.[0-9]+)?%\\s*好评|手慢无");

    /**
     * Returns a normalized candidate only when this is a recognizable Kuaishou
     * product share. Ordinary prose mentioning Kuaishou is not sufficient.
     */
    public Optional<HotLinkProduct> parse(String rawText) {
        if (rawText == null) {
            return Optional.empty();
        }
        String normalized = rawText.replaceAll("\\s+", " ").strip();
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        Matcher cta = CALL_TO_ACTION.matcher(normalized);
        if (!cta.find()) {
            return Optional.empty();
        }
        int ctaStart = cta.start();
        String titleSource;
        String marketing;
        BigDecimal price = null;
        List<String> warnings = new ArrayList<>();

        Matcher currency = CURRENCY_PRICE.matcher(normalized);
        if (currency.find() && currency.start() < ctaStart) {
            titleSource = normalized.substring(0, currency.start()).strip();
            marketing = normalized.substring(currency.end(), ctaStart).strip();
            String amount = currency.group(1).replace(",", "");
            try {
                price = new BigDecimal(amount);
            } catch (NumberFormatException ignored) {
                warnings.add("文案中的参考价格式无法识别，请在表单中手工填写价格。");
            }
        } else {
            String beforeCta = normalized.substring(0, ctaStart).strip();
            Matcher sellerCopy = SELLER_COPY_START.matcher(beforeCta);
            if (sellerCopy.find() && sellerCopy.start() > 0) {
                titleSource = beforeCta.substring(0, sellerCopy.start()).strip();
                marketing = beforeCta.substring(sellerCopy.start()).strip();
            } else {
                titleSource = beforeCta;
                marketing = "";
            }
            warnings.add("文案未标明商品参考价，请在表单中填写价格。");
        }

        if (titleSource.isBlank()) {
            return Optional.empty();
        }
        String title = clip(titleSource, MAX_TITLE);
        if (title.codePointCount(0, title.length()) < titleSource.codePointCount(0, titleSource.length())) {
            warnings.add("分享标题超过 " + MAX_TITLE + " 个字符，已截断，请在表单中核对。");
        }

        String description = marketing.isBlank() ? null : clip(marketing, MAX_DESCRIPTION);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("分享来源", "快手纯文字分享");
        Matcher sales = SALES.matcher(marketing);
        if (sales.find()) {
            attributes.put("销量提示", "已售" + sales.group(1).replaceAll("\\s+", ""));
        }
        Matcher rating = RATING.matcher(marketing);
        if (rating.find()) {
            attributes.put("好评率", rating.group(1));
        }
        if (attributes.size() > 1) {
            warnings.add("销量与好评信息来自分享文案，未经平台页面复核。");
        }
        warnings.add("纯文字分享不包含图片或视频地址，未生成 Goods 素材；请在表单中补充素材。");
        warnings.add("纯文字分享不包含商品编号、SKU、库存、类目或平台规格，请核对后补充。");

        HotLinkProduct product = new HotLinkProduct(
                PlatformType.KUAISHOU,
                "快手小店",
                PROVIDER,
                DATA_SOURCE,
                "",
                "",
                title,
                title,
                null,
                null,
                null,
                description,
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

    private static String clip(String value, int maxCodePoints) {
        int length = value.codePointCount(0, value.length());
        if (length <= maxCodePoints) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }
}
