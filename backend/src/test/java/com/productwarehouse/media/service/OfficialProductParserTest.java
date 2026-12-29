package com.productwarehouse.media.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkProduct;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.net.InetAddress;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pure parser / URL-guard tests. These fixtures imitate the public page shapes
 * rather than contacting any marketplace, so the suite is deterministic.
 */
class OfficialProductParserTest {

    private final OfficialProductParser parser = new OfficialProductParser(new ObjectMapper());

    @Test
    void wechatEmbeddedDataMapsTitleShopAndPosterWithoutInventingPrice() {
        String html = """
                <!doctype html><html><head><title>微信小店</title></head><body>
                <script>window.data = {"resp":{"code":0,"msg":"success"},
                  "productInfo":{"title":"[0蔗糖添加] 纯碱烤馍 4斤装","copyWxappUrl":"#微信小店://测试食品店/bdK1AGwWMrWv9kx","appid":"wx123"},
                  "posterImageUrl":"https://mmec.wxqcloud.qq.com.cn/cdn/poster.png"};
                </script></body></html>
                """;
        HotLinkProduct product = parser.parse(PlatformType.WECHAT,
                URI.create("https://store.weixin.qq.com/shop/a/lmPamwa6VcZh8Tv"), html);

        assertThat(product.platform()).isEqualTo(PlatformType.WECHAT);
        assertThat(product.platformLabel()).isEqualTo("微信小店");
        assertThat(product.dataSource()).isEqualTo("OFFICIAL_LINK");
        assertThat(product.provider()).contains("官方");
        assertThat(product.title()).isEqualTo("[0蔗糖添加] 纯碱烤馍 4斤装");
        assertThat(product.listingTitle()).isEqualTo(product.title());
        assertThat(product.shopName()).isEqualTo("测试食品店");
        assertThat(product.mainImageUrl()).isEqualTo("https://mmec.wxqcloud.qq.com.cn/cdn/poster.png");
        assertThat(product.detailImages()).containsExactly(product.mainImageUrl());
        assertThat(product.price()).isNull();
        assertThat(product.attributes()).containsEntry("微信小店商品标识", "#微信小店://测试食品店/bdK1AGwWMrWv9kx");
        assertThat(product.warnings()).anyMatch(text -> text.contains("价格"));
        assertThat(product.resolvedAt()).isNotNull();
    }

    @Test
    void wechatEmbeddedGalleryCollectsDetailImagesCoversAndVideosButSkipsBrandIcons() {
        String html = """
                <html><body>
                <script>window.data = {
                  "resp":{"code":0,"msg":"success"},
                  "productInfo":{
                    "title":"官方详情页多图测试",
                    "copyWxappUrl":"#微信小店://测试优选店/abc123",
                    "avatarImageUrl":"https://mmecimage.cn/p/avatar.png",
                    "detailImages":[
                      {"url":"https://mmecimage.cn/p/detail-1.jpg"},
                      {"url":"//mmecimage.cn/p/detail-2.webp"},
                      {"url":"https://mmecimage.cn/p/detail-1.jpg"}
                    ],
                    "richTextImages":["https://mmecimage.cn/p/detail-3.png"],
                    "videoList":[{"url":"https://mmecimage.cn/p/promo.mp4",
                                  "coverUrl":"https://mmecimage.cn/p/video-cover.jpg"}],
                    "shopLogoUrl":"https://mmecimage.cn/p/logo.png"
                  },
                  "posterImageUrl":"https://mmecimage.cn/p/poster.png",
                  "shareImage":{"imageUrl":"https://mmecimage.cn/p/share-image.jpg"}
                };</script>
                <img src="https://mmecimage.cn/p/html-detail.png">
                <img src="/shop/static/logo.png">
                </body></html>
                """;
        HotLinkProduct product = parser.parse(PlatformType.WECHAT,
                URI.create("https://store.weixin.qq.com/shop/a/lmPamwa6VcZh8Tv"), html);

        assertThat(product.mainImageUrl()).isEqualTo("https://mmecimage.cn/p/poster.png");
        assertThat(product.detailImages()).containsExactly(
                "https://mmecimage.cn/p/poster.png",
                "https://mmecimage.cn/p/detail-1.jpg",
                "https://mmecimage.cn/p/detail-2.webp",
                "https://mmecimage.cn/p/detail-3.png",
                "https://mmecimage.cn/p/video-cover.jpg",
                "https://mmecimage.cn/p/share-image.jpg",
                "https://mmecimage.cn/p/html-detail.png");
        assertThat(product.detailImages()).noneMatch(url -> url.contains("avatar") || url.contains("logo"));
        assertThat(product.videoUrls()).containsExactly("https://mmecimage.cn/p/promo.mp4");
        assertThat(product.shopName()).isEqualTo("测试优选店");
        assertThat(product.price()).isNull();
        // No quantities are guessed from the public share payload.
        assertThat(product.attributes()).doesNotContainKeys("price", "stock", "sku");
    }

    @Test
    void wechatInvalidOrDelistedPageReportsOfficialMessage() {
        String html = """
                <html><body><script>window.data = {"resp":{"code":100001,"msg":"invalid"},
                  "error":{"title":"商品已下架"},"productInfo":{}};</script></body></html>
                """;
        assertThatThrownBy(() -> parser.parse(PlatformType.WECHAT,
                URI.create("https://store.weixin.qq.com/shop/a/efGQrwNIhN7pHst"), html))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(ex.getMessage()).contains("商品已下架");
                });
    }

    @Test
    void jsonLdProductExposesPriceBrandAndImagesForGenericOfficialPage() {
        String html = """
                <html><head><title>某商品</title>
                <script type="application/ld+json">
                {"@context":"https://schema.org","@type":"Product","name":"官方公开页测试商品",
                 "description":"<b>好用</b> 的测试描述",
                 "image":["https://img.example/main.jpg","https://img.example/detail.jpg"],
                 "brand":{"@type":"Brand","name":"测试品牌"},
                 "offers":{"@type":"Offer","price":"99.50","priceCurrency":"CNY"}}
                </script></head><body></body></html>
                """;
        HotLinkProduct product = parser.parse(PlatformType.DOUYIN,
                URI.create("https://haohuo.jinritemai.com/views/product/detail?id=123456"), html);

        assertThat(product.title()).isEqualTo("官方公开页测试商品");
        assertThat(product.description()).isEqualTo("好用 的测试描述");
        assertThat(product.brand()).isEqualTo("测试品牌");
        assertThat(product.price()).isEqualByComparingTo("99.50");
        assertThat(product.mainImageUrl()).isEqualTo("https://img.example/main.jpg");
        assertThat(product.detailImages()).containsExactly(
                "https://img.example/main.jpg", "https://img.example/detail.jpg");
        assertThat(product.attributes()).containsEntry("币种", "CNY").containsEntry("品牌", "测试品牌");
        assertThat(product.warnings()).noneMatch(text -> text.contains("未公开展示价格"));
        assertThat(product.warnings()).anyMatch(text -> text.contains("人工核对"));
    }

    @Test
    void openGraphMetaIsReadAndProtocolRelativeImageIsResolved() {
        String html = """
                <html><head>
                <meta content="快手官方公开页测试商品" property="og:title">
                <meta property="og:image" content="//img.example/og-main.jpg">
                <meta property="product:price:amount" content="39.90">
                <meta name="description" content="来自公开网页的描述">
                </head><body></body></html>
                """;
        HotLinkProduct product = parser.parse(PlatformType.KUAISHOU,
                URI.create("https://www.kwaixiaodian.com/product/abc"), html);

        assertThat(product.title()).isEqualTo("快手官方公开页测试商品");
        assertThat(product.mainImageUrl()).isEqualTo("https://img.example/og-main.jpg");
        assertThat(product.price()).isEqualByComparingTo("39.90");
        assertThat(product.description()).isEqualTo("来自公开网页的描述");
    }

    @Test
    void scriptOnlyShellAndGenericTitleAreRejectedInsteadOfGuessed() {
        String shell = "<html><head><title>抖音</title></head><body><div id='root'></div></body></html>";
        assertThatThrownBy(() -> parser.parse(PlatformType.DOUYIN, URI.create("https://www.douyin.com/mall"), shell))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(ex.getMessage()).contains("未能从该抖音商城页面读取到商品信息");
                });

        String generic = "<html><head><title>微信小店</title><meta property='og:site_name' content='微信小店'>"
                + "</head><body></body></html>";
        assertThatThrownBy(() -> parser.parse(PlatformType.WECHAT, URI.create("https://store.weixin.qq.com/shop"), generic))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    void malformedJsonLdFallsBackToOpenGraphAndServerInternalImagesAreNotFilteredInParser() {
        String html = """
                <html><head><title>{bad json}</title>
                <script type="application/ld+json">{broken</script>
                <meta property="og:title" content="可读取的公开商品">
                <meta property="og:image" content="javascript:alert(1)">
                </head></html>
                """;
        HotLinkProduct product = parser.parse(PlatformType.DOUYIN, URI.create("https://www.douyin.com/x"), html);
        assertThat(product.title()).isEqualTo("可读取的公开商品");
        assertThat(product.mainImageUrl()).isNull();
    }

    @Test
    void officialDomainsMatchOnlyOnDotBoundary() {
        assertThat(OfficialMallCatalog.findByHost("store.weixin.qq.com")).isPresent();
        assertThat(OfficialMallCatalog.findByHost("www.douyin.com")).isPresent();
        assertThat(OfficialMallCatalog.findByHost("haohuo.jinritemai.com")).isPresent();
        assertThat(OfficialMallCatalog.findByHost("kwaishop.com")).isPresent();
        assertThat(OfficialMallCatalog.findByHost("evil-douyin.com")).isEmpty();
        assertThat(OfficialMallCatalog.findByHost("store.weixin.qq.com.evil.example")).isEmpty();
        assertThat(OfficialMallCatalog.findByHost("douyin.com.evil.example")).isEmpty();
    }

    @Test
    void shareTextExtractionKeepsOnlyFirstHttpLinkAndStripsPunctuation() {
        assertThat(HotProductLinkService.extractUrl("复制打开 https://store.weixin.qq.com/shop/a/abc123，查看好物"))
                .isEqualTo("https://store.weixin.qq.com/shop/a/abc123");
        assertThat(HotProductLinkService.extractUrl("store.weixin.qq.com/shop/a/abc123"))
                .isEqualTo("https://store.weixin.qq.com/shop/a/abc123");
        assertThat(HotProductLinkService.extractUrl("没有网页地址的关键词")).isNull();
        assertThat(HotProductLinkService.extractUrl("file:///etc/passwd")).isNull();
    }

    @Test
    void targetGuardRejectsNonOfficialAndDangerousShapes() {
        AppProperties testProps = new AppProperties();
        testProps.getHot().setAllowPrivateHosts(true);
        HotProductLinkService service = new HotProductLinkService(testProps, parser);

        assertThat(service.validateTarget(URI.create("https://store.weixin.qq.com/shop/a/x"), null).platform())
                .isEqualTo(PlatformType.WECHAT);
        assertThat(service.validateTarget(URI.create("https://www.douyin.com/"), null).platform())
                .isEqualTo(PlatformType.DOUYIN);
        assertThat(service.validateTarget(URI.create("https://www.kwaixiaodian.com/"), null).platform())
                .isEqualTo(PlatformType.KUAISHOU);
        assertThatThrownBy(() -> service.validateTarget(URI.create("https://example.com/product/1"), null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("官方");
        assertThatThrownBy(() -> service.validateTarget(URI.create("https://douyin.com.evil.example/x"), null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("官方");
        assertThatThrownBy(() -> service.validateTarget(URI.create("ftp://store.weixin.qq.com/shop/a/x"), null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("http");
        assertThatThrownBy(() -> service.validateTarget(URI.create("https://user:pass@store.weixin.qq.com/shop/a/x"), null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.validateTarget(URI.create("https://store.weixin.qq.com/shop/a/x"), PlatformType.DOUYIN))
                .isInstanceOf(BusinessException.class).hasMessageContaining("其他平台");

        AppProperties productionProps = new AppProperties();
        HotProductLinkService strictService = new HotProductLinkService(productionProps, parser);
        assertThatThrownBy(() -> strictService.validateTarget(URI.create("https://store.weixin.qq.com:8443/shop/a/x"), null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("端口");
    }

    @Test
    void internalAddressClassifierCoversLoopbackPrivateLinkLocalCgnatAndUla() throws Exception {
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("127.0.0.1"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("10.1.2.3"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("172.16.0.1"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("192.168.1.10"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("169.254.169.254"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("100.64.0.1"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("::1"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("fd00::1"))).isTrue();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("93.184.216.34"))).isFalse();
        assertThat(HotProductLinkService.isInternalAddress(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")))
                .isFalse();
    }
}
