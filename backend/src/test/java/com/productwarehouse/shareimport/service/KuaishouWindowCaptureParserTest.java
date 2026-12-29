package com.productwarehouse.shareimport.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.media.dto.HotLinkProduct;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KuaishouWindowCaptureParserTest {

    private final KuaishouWindowCaptureParser parser = new KuaishouWindowCaptureParser();

    @Test
    void readsTheLiveKuaishouProductWindowTextCapturedFromWeChat() throws Exception {
        HotLinkProduct product = parser.parse(liveTexts(), "27285310105456", "2122877456").orElseThrow();

        assertThat(product.platform().name()).isEqualTo("KUAISHOU");
        assertThat(product.platformLabel()).isEqualTo("快手小店");
        assertThat(product.provider()).isEqualTo("微信小程序窗口读取");
        assertThat(product.dataSource()).contains("微信小程序窗口读取", "UI Automation");
        assertThat(product.title()).isEqualTo("冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子");
        assertThat(product.listingTitle()).isEqualTo(product.title());
        assertThat(product.shopName()).isEqualTo("锤子龘犇");
        assertThat(product.price()).isEqualByComparingTo("7.58");
        assertThat(product.description()).contains("加绒加厚柔软包裹", "冬季锁温神器");
        assertThat(product.categoryName()).isNull();
        assertThat(product.brand()).isNull();
        assertThat(product.externalId()).isEqualTo("27285310105456");
        assertThat(product.sourceUrl()).isEmpty();
        assertThat(product.mainImageUrl()).isNull();
        assertThat(product.detailImages()).isEmpty();
        assertThat(product.videoUrls()).isEmpty();
        assertThat(product.goodsFolder()).isNull();
        assertThat(product.assets()).isEmpty();

        assertThat(product.attributes())
                .containsEntry("分享来源", "微信小程序窗口读取（快手短视频）")
                .containsEntry("价格类型", "券后价")
                .containsEntry("已优惠", "2元")
                .containsEntry("已售", "已售332件")
                .containsEntry("近30天好评率", "100%")
                .containsEntry("浏览热度", "2.7万+人逛过")
                .containsEntry("店铺销量", "50万+")
                .containsEntry("可选款式", "4款可选")
                .containsEntry("运费", "包邮")
                .containsEntry("发货地", "浙江省金华市发出")
                .containsEntry("发货时效", "预计36小时内发货 12月29日送达")
                .containsEntry("货期状态", "现货")
                .containsEntry("店铺体验", "优秀")
                .containsEntry("店铺", "锤子龘犇")
                .containsEntry("页面图片数", 10);
        assertThat(product.attributes()).containsEntry("平台店铺ID", "2122877456");
        assertThat(product.attributes().get("服务保障").toString())
                .contains("破损包退", "7天无理由退货", "晚发立赔", "资质保障");
        assertThat(product.attributes().get("卖点").toString()).contains("加绒加厚柔软包裹", "冬季锁温神器");
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> parameters = (java.util.Map<String, Object>) product.attributes().get("商品参数");
        assertThat(parameters)
                .containsEntry("主材质", "醋酯纤维")
                .containsEntry("帽顶款式", "圆顶")
                .containsEntry("帽檐款式", "短檐")
                .containsEntry("适用人群", "通用")
                .containsEntry("款式细节", "磨边");

        assertThat(product.warnings())
                .anyMatch(w -> w.contains("未调用快手官方接口"))
                .anyMatch(w -> w.contains("券后价"))
                .anyMatch(w -> w.contains("4款可选"))
                .anyMatch(w -> w.contains("未根据款数自动生成多条 SKU"))
                .anyMatch(w -> w.contains("已从当前页面地址解析出商品编号"))
                .anyMatch(w -> w.contains("不自动发布"));
    }

    @Test
    void returnsEmptyForUnrelatedOrNonProductMiniProgramText() {
        assertThat(parser.parse(List.of("快手", "首页", "直播", "我的", "关注"))).isEmpty();
        // A heading + price alone is not enough: a product title and buy area are required.
        assertThat(parser.parse(List.of("商品详情", "¥", "7.58", "立即购买", "现货"))).isEmpty();
    }

    @Test
    void parsesThousandsSeparatedPriceAndCommaCurrencyVariants() {
        List<String> tokens = List.of("商品详情", "券后", "￥", "1,299", ".", "00", "起",
                "冬季加绒加厚保暖女士针织毛线帽妈妈中老年帽子", "已售1.2万件", "现货", "立即购买");

        HotLinkProduct product = parser.parse(tokens).orElseThrow();

        assertThat(product.price()).isEqualByComparingTo(new BigDecimal("1299.00"));
        assertThat(product.attributes()).containsEntry("已售", "已售1.2万件");
    }

    @Test
    void keepsPriceEmptyAndExplainsItWhenTheWindowShowsNoPrice() {
        List<String> tokens = List.of("商品详情", "冬季加绒加厚保暖女士针织毛线帽妈妈中老年帽子",
                "已售300件", "现货", "包邮", "进店", "立即购买");

        HotLinkProduct product = parser.parse(tokens).orElseThrow();

        assertThat(product.price()).isNull();
        assertThat(product.warnings()).anyMatch(w -> w.contains("未识别到参考价"));
        assertThat(product.attributes()).doesNotContainKey("价格类型");
    }

    @Test
    void doesNotCopyReviewTextAsAProductTitle() {
        List<String> tokens = List.of("商品详情", "￥", "9.90",
                "这是商品标题加绒保暖帽子", "商品评价（8）",
                "这是一段远长于商品标题的买家评价内容而且不应该被当成标题", "立即购买");

        HotLinkProduct product = parser.parse(tokens).orElseThrow();

        assertThat(product.title()).isEqualTo("这是商品标题加绒保暖帽子");
    }

    private static List<String> liveTexts() throws Exception {
        try (InputStream input = new ClassPathResource("shareimport/kuaishou-window-live.json").getInputStream()) {
            JsonNode root = new ObjectMapper().readTree(input);
            List<String> texts = new ArrayList<>();
            for (JsonNode node : root.path("texts")) {
                if (node.isTextual()) {
                    texts.add(node.asText());
                }
            }
            return texts;
        }
    }
}
