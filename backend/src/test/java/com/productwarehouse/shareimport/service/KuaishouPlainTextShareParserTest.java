package com.productwarehouse.shareimport.service;

import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import com.productwarehouse.shareimport.spi.ShareLinkResolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class KuaishouPlainTextShareParserTest {

    private final KuaishouPlainTextShareParser parser = new KuaishouPlainTextShareParser();

    @Test
    void recognizesKuaishouPlainTextProductShareWithoutAnyUrl() {
        String shared = "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 ￥7.58 好物推荐，已售300+，100%好评，手慢无。"
                + "\n长按复制此条消息，打开【快手】查看商品详情"
                + "\n夏夜微风示例口令";

        HotLinkProduct product = parser.parse(shared).orElseThrow();

        assertThat(product.platform().name()).isEqualTo("KUAISHOU");
        assertThat(product.platformLabel()).isEqualTo("快手小店");
        assertThat(product.provider()).isEqualTo("快手纯文字分享");
        assertThat(product.dataSource()).contains("本地解析", "未访问外部链接");
        assertThat(product.title()).isEqualTo("冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子");
        assertThat(product.listingTitle()).isEqualTo(product.title());
        assertThat(product.price()).isEqualByComparingTo("7.58");
        assertThat(product.description()).isEqualTo("好物推荐，已售300+，100%好评，手慢无。");
        assertThat(product.attributes())
                .containsEntry("分享来源", "快手纯文字分享")
                .containsEntry("销量提示", "已售300+")
                .containsEntry("好评率", "100%");
        assertThat(product.sourceUrl()).isEmpty();
        assertThat(product.externalId()).isEmpty();
        assertThat(product.shopName()).isNull();
        assertThat(product.mainImageUrl()).isNull();
        assertThat(product.detailImages()).isEmpty();
        assertThat(product.videoUrls()).isEmpty();
        assertThat(product.assets()).isEmpty();
        assertThat(product.goodsFolder()).isNull();
        assertThat(product.warnings()).anyMatch(text -> text.contains("不包含图片或视频"));
        assertThat(product.warnings()).anyMatch(text -> text.contains("不包含商品编号、SKU、库存"));
        // The trailing in-app code is not a public URL or a product field.
        assertThat(product.toString()).doesNotContain("夏夜微风示例口令");
    }

    @Test
    void recognizesSpacingAndCopyVariantsAndLeavesMissingPriceUnset() {
        String shared = "  秋冬新款保温杯 大容量便携水杯 \n 好物推荐，已售1.2万+，98.5%好评，手慢无。\n"
                + " 点击复制本条文字，打开【快手极速版】App，查看商品详情\n 示例口令XYZ  ";

        HotLinkProduct product = parser.parse(shared).orElseThrow();

        assertThat(product.title()).isEqualTo("秋冬新款保温杯 大容量便携水杯");
        assertThat(product.price()).isNull();
        assertThat(product.description()).startsWith("好物推荐");
        assertThat(product.attributes())
                .containsEntry("销量提示", "已售1.2万+")
                .containsEntry("好评率", "98.5%");
        assertThat(product.warnings()).anyMatch(text -> text.contains("未标明商品参考价"));
        assertThat(product.toString()).doesNotContain("示例口令XYZ");
    }

    @Test
    void parsesCommaSeparatedPriceAndOtherKuaishouCopyPrefixes() {
        HotLinkProduct product = parser.parse("手工真皮通勤单肩包 ￥1,299.00 好物推荐 已售 8千+ 件 99%好评\n"
                + "前往【快手小店】查看商品详情").orElseThrow();

        assertThat(product.title()).isEqualTo("手工真皮通勤单肩包");
        assertThat(product.price()).isEqualByComparingTo(new BigDecimal("1299.00"));
        assertThat(product.attributes())
                .containsEntry("销量提示", "已售8千+")
                .containsEntry("好评率", "99%");
    }

    @Test
    void ordinaryMentionsOfKuaishouDoNotBecomeProducts() {
        assertThat(parser.parse("朋友推荐快手主播同款帽子 ￥7.58 好物推荐，已售300+，100%好评")).isEmpty();
        assertThat(parser.parse("长按复制此条消息，打开【快手】查看商品详情")).isEmpty();
        assertThat(parser.parse("")).isEmpty();
        assertThat(parser.parse(null)).isEmpty();
    }

    @Test
    void serviceResolvesPureTextLocallyWithoutAnyUriResolverAndNeverReturnsTheCode() {
        ShareLinkResolver resolver = mock(ShareLinkResolver.class);
        ShareImportService service = new ShareImportService(List.of(resolver));

        ShareImportResponse response = service.resolve("女士毛线帽 ￥9.90 好物推荐，已售200+，99%好评。"
                + "长按复制此条消息，打开【快手】查看商品详情 私人示例口令9988");

        assertThat(response.status()).isEqualTo(ShareImportStatus.RESOLVED);
        assertThat(response.success()).isTrue();
        assertThat(response.platform()).isEqualTo("KUAISHOU");
        assertThat(response.nextAction()).isEqualTo("REVIEW_AND_SAVE");
        assertThat(response.product()).isNotNull();
        assertThat(response.message()).contains("未访问外部链接", "补充图片", "SKU");
        assertThat(response.toString()).doesNotContain("私人示例口令9988");
        verify(resolver, never()).supports(any());
        verify(resolver, never()).resolve(any());
    }
}
