package com.productwarehouse.media.service;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.media.dto.HotSearchPlatform;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Curated directory of official buyer-side entrances and the domains whose
 * product pages may be fetched by the link resolver. Domain matching is
 * suffix-based on a dot boundary, so {@code evil-douyin.com} never matches
 * {@code douyin.com}.
 */
final class OfficialMallCatalog {

    /**
     * Buyer-side portal chosen for Pinduoduo keyword-search leads. This is a
     * display source only; keyword results still come from the configured
     * open-platform provider, never from scraping this page.
     */
    static final String PINDUODUO_STOREFRONT_HOME =
            "https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564"
                    + "&is_back=1&bsch_is_search_mall=&bsch_show_active_page=";

    record MallSite(
            PlatformType platform,
            String title,
            String homeUrl,
            String description,
            List<String> officialDomains
    ) {
    }

    private static final List<MallSite> SITES = List.of(
            new MallSite(
                    PlatformType.DOUYIN,
                    "抖音商城",
                    "https://www.douyin.com/",
                    "打开抖音官方入口，登录后进入「商城」搜索商品；点开商品详情，复制浏览器地址或分享链接再回来解析。",
                    List.of("douyin.com", "jinritemai.com")
            ),
            new MallSite(
                    PlatformType.WECHAT,
                    "微信小店",
                    "https://store.weixin.qq.com/shop",
                    "打开微信小店官方商城，搜索并进入商品详情页，复制网页地址或商品分享链接再回来解析。公开商品页可直接读取标题、主图与店铺。",
                    List.of("store.weixin.qq.com")
            ),
            new MallSite(
                    PlatformType.KUAISHOU,
                    "快手小店",
                    "https://www.kwaixiaodian.com/",
                    "打开快手电商官方入口，或在快手 App 内进入小店搜索商品，复制商品分享链接再回来解析。",
                    List.of("kwaixiaodian.com", "kwaishop.com", "kuaishou.com")
            )
    );

    private OfficialMallCatalog() {
    }

    static List<MallSite> sites() {
        return SITES;
    }

    static MallSite require(PlatformType platform) {
        return SITES.stream()
                .filter(site -> site.platform() == platform)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported platform: " + platform));
    }

    /**
     * Public homepage shown as the source of a keyword-search lead. Provider API
     * records remain the real data source; these links are buyer entrances only.
     */
    static String storefrontHome(HotSearchPlatform platform) {
        return switch (platform) {
            case KUAISHOU -> require(PlatformType.KUAISHOU).homeUrl();
            case PINDUODUO -> PINDUODUO_STOREFRONT_HOME;
        };
    }

    static Optional<MallSite> findByHost(String rawHost) {
        if (rawHost == null || rawHost.isBlank()) {
            return Optional.empty();
        }
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        for (MallSite site : SITES) {
            for (String domain : site.officialDomains()) {
                if (host.equals(domain) || host.endsWith("." + domain)) {
                    return Optional.of(site);
                }
            }
        }
        return Optional.empty();
    }
}
