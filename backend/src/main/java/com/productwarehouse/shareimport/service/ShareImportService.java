package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.HotProductLinkService;
import com.productwarehouse.shareimport.dto.ShareImportRequest;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import com.productwarehouse.shareimport.spi.ShareLinkResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Independent orchestration for product text shared from a chat or copied from
 * a storefront. It never reads WeChat databases, chat history or clipboards and
 * never makes an outbound request for a mini-program scheme. The same
 * {@link #resolve(String)} entry point can be reused by a future approved
 * WeChat callback adapter; platform additions belong in {@link ShareLinkResolver}.
 */
@Slf4j
@Service
public class ShareImportService {

    private static final int MAX_INPUT_LENGTH = 4000;
    private static final List<String> PRIVATE_SHARE_MARKERS = List.of("小程序://", "wxaurl.cn", "wxaurl.cn/");
    private static final List<String> PLATFORM_LABELS = List.of("快手", "拼多多");

    private final List<ShareLinkResolver> resolvers;
    private final KuaishouPlainTextShareParser plainTextParser;

    @Autowired
    public ShareImportService(List<ShareLinkResolver> resolvers,
                              KuaishouPlainTextShareParser plainTextParser) {
        this.resolvers = resolvers == null ? List.of() : List.copyOf(resolvers);
        this.plainTextParser = plainTextParser;
    }

    /** Convenience constructor for isolated orchestration tests. */
    ShareImportService(List<ShareLinkResolver> resolvers) {
        this(resolvers, new KuaishouPlainTextShareParser());
    }

    public ShareImportResponse resolve(ShareImportRequest request) {
        return resolve(request == null ? null : request.text());
    }

    public ShareImportResponse resolve(String rawText) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            return invalid("请粘贴商品分享文案、商品链接或包含链接的聊天文本");
        }
        if (text.length() > MAX_INPUT_LENGTH) {
            return invalid("分享内容不能超过 " + MAX_INPUT_LENGTH + " 个字符，请仅粘贴商品分享文案或链接");
        }
        // Private chat cards are identifiers, not public product URLs. Refuse
        // before URL extraction/network so even mixed text never causes a fetch.
        if (isPrivateShare(text)) {
            return ShareImportResponse.issue(ShareImportStatus.NEEDS_PUBLIC_LINK, null,
                    "这是微信内的小程序卡片或私有口令，普通网页服务无法读取卡片里的商品。"
                            + "系统没有访问你的微信或聊天记录，也未发起外网请求。请在微信中打开商品，"
                            + "复制含 https:// 的公开商品链接或网页分享文案后重试。",
                    false, "COPY_PUBLIC_LINK_FROM_WECHAT");
        }

        // Kuaishou product shares can be plain text with no URL. Parse only the
        // fields explicitly present in the text; never call a URI resolver or
        // expose the trailing in-app code.
        Optional<HotLinkProduct> plainTextProduct = plainTextParser.parse(text);
        if (plainTextProduct.isPresent()) {
            return ShareImportResponse.resolved(KuaishouPlainTextShareParser.PLATFORM,
                    KuaishouPlainTextShareParser.SERVICE_MESSAGE, plainTextProduct.get());
        }

        String extracted = HotProductLinkService.extractUrl(text);
        if (extracted == null) {
            return invalid("没有识别到可读取的商品分享。请粘贴完整的快手纯文字商品文案"
                    + "（含标题、价格及“打开【快手】查看商品详情”等复制引导语），"
                    + "或粘贴拼多多/快手小店的公开商品网址");
        }
        URI target;
        try {
            target = new URI(extracted);
        } catch (Exception ex) {
            return invalid("商品链接格式不正确，请重新复制公开商品网址");
        }
        String scheme = target.getScheme() == null ? "" : target.getScheme().toLowerCase(Locale.ROOT);
        String host = target.getHost() == null ? "" : target.getHost().toLowerCase(Locale.ROOT);
        if (!("http".equals(scheme) || "https".equals(scheme)) || host.isBlank()
                || target.getRawUserInfo() != null) {
            return ShareImportResponse.issue(ShareImportStatus.BLOCKED_UNSAFE_TARGET, null,
                    "仅支持不含账号信息的公开 http(s) 商品链接", false, "PASTE_PUBLIC_PRODUCT_LINK");
        }
        if (target.getPort() != -1 && target.getPort() != 80 && target.getPort() != 443) {
            return ShareImportResponse.issue(ShareImportStatus.BLOCKED_UNSAFE_TARGET, null,
                    "商品分享链接仅支持标准网页端口，请复制官方商品详情页地址", false, "PASTE_PUBLIC_PRODUCT_LINK");
        }
        if (target.getRawFragment() != null) {
            try {
                target = new URI(target.getScheme(), target.getRawAuthority(), target.getRawPath(),
                        target.getRawQuery(), null);
            } catch (Exception ignored) {
                // Classification can continue with the original URL.
            }
        }
        for (ShareLinkResolver resolver : resolvers) {
            if (resolver.supports(target)) {
                try {
                    return resolver.resolve(target);
                } catch (BusinessException ex) {
                    return ShareImportFailures.fromBusiness(resolver.platform(), ex);
                } catch (RuntimeException ex) {
                    // Deliberately omit raw input and upstream bodies from logs.
                    log.warn("Share import resolver failed: platform={}, exception={}",
                            resolver.platform(), ex.getClass().getSimpleName());
                    return ShareImportResponse.issue(ShareImportStatus.CONTENT_UNAVAILABLE, resolver.platform(),
                            "读取商品分享链接失败，请稍后重试；若持续失败，请核对链接是否可在浏览器正常打开",
                            true, "RETRY_LATER");
                }
            }
        }
        String label = PLATFORM_LABELS.stream().filter(text::contains).findFirst().orElse(null);
        return ShareImportResponse.issue(ShareImportStatus.UNSUPPORTED_PLATFORM, null,
                (label == null ? "该网页" : "检测到" + label + "分享文案，但其中链接不属于已接入的公开商品网页")
                        + "暂不支持此链接。当前可读取快手小店、拼多多的公开商品网页链接；"
                        + "微信小程序卡片不能直接读取，其他平台请使用表单手工录入。",
                false, "USE_SUPPORTED_LINK_OR_MANUAL");
    }

    private static boolean isPrivateShare(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String marker : PRIVATE_SHARE_MARKERS) {
            if (lower.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private static ShareImportResponse invalid(String message) {
        return ShareImportResponse.issue(ShareImportStatus.INVALID_LINK, null, message,
                false, "PASTE_PUBLIC_PRODUCT_LINK");
    }
}
