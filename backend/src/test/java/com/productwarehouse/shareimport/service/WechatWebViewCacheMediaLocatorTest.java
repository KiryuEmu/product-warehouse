package com.productwarehouse.shareimport.service;

import com.productwarehouse.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WechatWebViewCacheMediaLocatorTest {

    private static final String SELLER = "2122877456";
    private static final String OTHER_SELLER = "9999999999";

    @TempDir
    Path tempDir;

    @Test
    void extractsOriginalImageUrlsAndTokenFreeVideoUrlForTheCurrentSellerOnly() throws Exception {
        Path data = Files.createDirectories(tempDir.resolve("Cache").resolve("Cache_Data"));
        String a = "a".repeat(32);
        String b = "b".repeat(32);
        String c = "c".repeat(32);
        String d = "d".repeat(32);
        String e = "e".repeat(32);
        String raw = "junk\u0001https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + a + ".jpg?x-oss-process=image/format,webp\u0000"
                + "more https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + b + ".jpg?x-oss-process=image/format,webp "
                + "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_DETAIL_IMAGE-" + SELLER + "-" + c + ".jpg?x-oss-process=image/format,webp "
                + "https://v4-ec.ecukwai.com/mediacloud/kwaishop-product-manage-video/video/332e67ebf92bb2cc-f6e9788ce20f80bad0f7636bb34d01e7-mp4_720p.mp4?ss=vps:secretToken "
                + "https://v4-ec.ecukwai.com/mediacloud/kwaishop-product-manage-video/video/332e67ebf92bb2cc-f6e9788ce20f80bad0f7636bb34d01e7-mp4_720p.mp4?ss=vps "
                + "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + OTHER_SELLER + "-" + d + ".jpg?x-oss-process=image/format,webp "
                + "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/SKU_IMAGE-" + SELLER + "-" + e + ".jpg?x-oss-process=image/format,webp "
                + "https://evil.example.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + e + ".jpg";
        Files.writeString(data.resolve("data_1"), raw, StandardCharsets.ISO_8859_1);

        WechatWebViewCacheMediaLocator locator = locator(tempDir);
        WechatWebViewCacheMediaLocator.LocatedMedia located = locator.locate(SELLER, 3);

        assertThat(located.cacheFilesScanned()).isEqualTo(1);
        assertThat(located.mainImageUrls()).containsExactly(
                "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + a + ".jpg",
                "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + b + ".jpg");
        assertThat(located.detailImageUrls()).containsExactly(
                "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_DETAIL_IMAGE-" + SELLER + "-" + c + ".jpg");
        assertThat(located.videoUrls()).containsExactly(
                "https://v4-ec.ecukwai.com/mediacloud/kwaishop-product-manage-video/video/332e67ebf92bb2cc-f6e9788ce20f80bad0f7636bb34d01e7-mp4_720p.mp4?ss=vps");
        assertThat(located.warnings()).isEmpty();
    }

    @Test
    void acceptsTheParentProfilesDirectoryAsAnExplicitCacheRoot() throws Exception {
        Path data = Files.createDirectories(tempDir.resolve("webview_test").resolve("Cache").resolve("Cache_Data"));
        String a = "a".repeat(32);
        Files.writeString(data.resolve("data_2"),
                "x https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + a + ".jpg?x-oss-process=image/format,webp y",
                StandardCharsets.ISO_8859_1);

        WechatWebViewCacheMediaLocator.LocatedMedia located = locator(tempDir).locate(SELLER, 1);

        assertThat(located.mainImageUrls()).hasSize(1);
        assertThat(located.warnings()).isEmpty();
    }

    @Test
    void refusesMixedSameSellerCacheWhenMainSlotCountExceedsTheCurrentPage() throws Exception {
        Path data = Files.createDirectories(tempDir.resolve("Cache").resolve("Cache_Data"));
        String raw = "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + "a".repeat(32) + ".jpg "
                + "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + "b".repeat(32) + ".jpg "
                + "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-" + SELLER + "-" + "c".repeat(32) + ".jpg";
        Files.writeString(data.resolve("data_0"), raw, StandardCharsets.ISO_8859_1);

        WechatWebViewCacheMediaLocator.LocatedMedia located = locator(tempDir).locate(SELLER, 2);

        assertThat(located.hasAny()).isFalse();
        assertThat(located.warnings()).anyMatch(warning -> warning.contains("可能混有同店铺其它商品"));
    }

    @Test
    void rejectsUnsafeOrMissingSellerIdsAndMissingCache() {
        WechatWebViewCacheMediaLocator locator = locator(tempDir.resolve("does-not-exist"));
        assertThat(locator.locate("abc", 10).hasAny()).isFalse();
        assertThat(locator.locate("abc", 10).warnings()).anyMatch(warning -> warning.contains("店铺编号"));
        assertThat(locator.locate(SELLER, 10).warnings()).anyMatch(warning -> warning.contains("缓存目录"));
    }

    private static WechatWebViewCacheMediaLocator locator(Path root) {
        AppProperties properties = new AppProperties();
        properties.getWechatCapture().setWebviewCacheRoot(root.toString());
        return new WechatWebViewCacheMediaLocator(properties);
    }
}
