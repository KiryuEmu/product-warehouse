package com.productwarehouse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.GoodsMediaService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Downloads public promotional material from a local upstream into a separate
 * Goods directory, verifies its byte limits/signature checks and reads it back
 * through the public read-only URL used by the product form. No external site
 * is contacted.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GoodsMediaIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path GOODS_ROOT = Path.of(System.getProperty("java.io.tmpdir"),
            "pw-test-goods-" + UUID.randomUUID());
    private static final byte[] PNG = imageUnchecked("png");
    private static final byte[] JPG = imageUnchecked("jpg");
    private static final byte[] WEBP = webp();
    private static final byte[] MP4 = mp4();
    private static final byte[] OVERSIZE = oversizePng(1_048_577);
    private static final HttpServer SERVER;
    private static final int PORT;
    private static final String BASE;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PORT = SERVER.getAddress().getPort();
            BASE = "http://127.0.0.1:" + PORT;
            SERVER.createContext("/goods/", GoodsMediaIntegrationTest::handle);
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void goodsProperties(DynamicPropertyRegistry registry) {
        registry.add("app.goods.storage-dir", () -> GOODS_ROOT.toString());
        registry.add("app.goods.allow-private-hosts", () -> "true");
        registry.add("app.goods.max-image-bytes", () -> "1048576");
        registry.add("app.goods.timeout-seconds", () -> "2");
    }

    @AfterAll
    static void cleanup() throws IOException {
        SERVER.stop(0);
        if (Files.exists(GOODS_ROOT)) {
            try (Stream<Path> paths = Files.walk(GOODS_ROOT)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    @Autowired
    private GoodsMediaService goodsMediaService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void downloadsMediaIntoIsolatedGoodsFolderServesItAndReportsEverySkippedFile() throws Exception {
        String sourceUrl = "https://store.weixin.qq.com/shop/a/goods-test?" + UUID.randomUUID();
        String title = "春季 外套:A/B";
        HotLinkProduct candidate = product(sourceUrl, title, BASE + "/goods/main-redirect.png",
                List.of(BASE + "/goods/detail.jpg",
                        BASE + "/goods/detail.webp",
                        BASE + "/goods/detail.jpg",
                        BASE + "/goods/main-redirect.png",
                        BASE + "/goods/not-found.jpg",
                        BASE + "/goods/html-not-image",
                        BASE + "/goods/oversize.png"),
                List.of(BASE + "/goods/clip.mp4",
                        BASE + "/goods/clip.mp4",
                        BASE + "/goods/wrong-kind.mp4"));
        HotLinkProduct resolved = goodsMediaService.download(candidate);

        // The folder is a human-readable title plus a stable link hash, wholly under Goods/.
        assertThat(resolved.goodsFolder()).startsWith("春季 外套 A B_").doesNotContain("/", "\\", ":", "*", "?");
        Path folder = goodsMediaService.root().resolve(resolved.goodsFolder()).normalize();
        assertThat(folder.startsWith(goodsMediaService.root())).isTrue();
        assertThat(Files.isDirectory(folder)).isTrue();
        assertThat(resolved.assets()).extracting(HotLinkAsset::kind, HotLinkAsset::role, HotLinkAsset::fileName)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("IMAGE", "MAIN", "main-01.png"),
                        org.assertj.core.groups.Tuple.tuple("IMAGE", "DETAIL", "detail-01.jpg"),
                        org.assertj.core.groups.Tuple.tuple("IMAGE", "DETAIL", "detail-02.webp"),
                        org.assertj.core.groups.Tuple.tuple("VIDEO", "VIDEO", "video-01.mp4"));
        assertThat(Arrays.stream(Files.list(folder).toArray()).map(Object::toString))
                .allMatch(name -> !name.endsWith(".part"));
        List<String> names = listNames(folder);
        assertThat(names).containsExactlyInAnyOrder("main-01.png", "detail-01.jpg", "detail-02.webp", "video-01.mp4");
        assertThat(resolved.downloadWarnings()).containsExactly(
                "素材未下载（DETAIL）：远端返回 HTTP 404",
                "素材未下载（DETAIL）：远端返回的不是图片或视频",
                "素材未下载（DETAIL）：文件超过 1MB 限制",
                "素材未下载（VIDEO）：远端内容类型与预期素材不一致");
        // A failed item never erases the original public metadata or successful assets.
        assertThat(resolved.title()).isEqualTo(title);
        assertThat(resolved.description()).isEqualTo(candidate.description());
        assertThat(resolved.attributes()).containsEntry("颜色", "红色");

        // The original upstream bytes are preserved; redirects keep provenance.
        HotLinkAsset main = resolved.assets().get(0);
        assertThat(Files.readAllBytes(folder.resolve(main.fileName()))).isEqualTo(PNG);
        assertThat(main.sourceUrl()).isEqualTo(BASE + "/goods/main-redirect.png");
        assertThat(main.url()).isEqualTo("/api/goods/files/" + encodePathSegment(resolved.goodsFolder()) + "/main-01.png");
        assertThat(main.relativePath()).isEqualTo(resolved.goodsFolder() + "/main-01.png");
        assertThat(Files.size(folder.resolve("detail-01.jpg"))).isEqualTo(JPG.length);
        assertThat(Files.size(folder.resolve("detail-02.webp"))).isEqualTo(WEBP.length);
        assertThat(Files.size(folder.resolve("video-01.mp4"))).isEqualTo(MP4.length);
        assertThat(goodsMediaService.resolveLocalFile(main.url())).contains(folder.resolve("main-01.png"));
        assertThat(goodsMediaService.resolveLocalFile("/api/goods/files/../outside.png")).isEmpty();
        assertThat(goodsMediaService.resolveLocalFile("/api/goods/files/a/b/c.png")).isEmpty();
        assertThat(goodsMediaService.resolveLocalFile("/api/goods/files/" + resolved.goodsFolder() + "/missing.png")).isEmpty();
        assertThat(goodsMediaService.resolveLocalFile("/api/goods/files/" + resolved.goodsFolder() + "/main-01.png?x=1")).isEmpty();

        // The form loads this authenticated-local URL directly through the public static resource.
        MvcResult served = mockMvc.perform(get(URI.create(main.url()))).andReturn();
        assertThat(served.getResponse().getStatus()).isEqualTo(200);
        assertThat(served.getResponse().getContentType()).startsWith("image/png");
        assertThat(served.getResponse().getContentAsByteArray()).isEqualTo(PNG);
        MvcResult servedVideo = mockMvc.perform(get(URI.create(resolved.assets().get(3).url()))).andReturn();
        assertThat(servedVideo.getResponse().getStatus()).isEqualTo(200);
        assertThat(servedVideo.getResponse().getContentAsByteArray()).isEqualTo(MP4);

        // A re-resolution of the same public source replaces the generated set, not leaves stale files.
        HotLinkProduct refreshed = goodsMediaService.download(product(sourceUrl, title,
                BASE + "/goods/main.png", List.of(), List.of()));
        assertThat(refreshed.goodsFolder()).isEqualTo(resolved.goodsFolder());
        assertThat(refreshed.assets()).hasSize(1);
        assertThat(listNames(folder)).containsExactly("main-01.png");
        assertThat(Files.readAllBytes(folder.resolve("main-01.png"))).isEqualTo(PNG);

        // Files belonging to a different link have their own folder, even with the same title.
        HotLinkProduct other = goodsMediaService.download(product(
                "https://store.weixin.qq.com/shop/a/other?" + UUID.randomUUID(), title,
                BASE + "/goods/detail.jpg", List.of(), List.of()));
        assertThat(other.goodsFolder()).isNotEqualTo(resolved.goodsFolder());
        assertThat(Files.readAllBytes(goodsMediaService.root().resolve(other.goodsFolder()).resolve("main-01.jpg")))
                .isEqualTo(JPG);
    }

    @Test
    void noAvailableMaterialReportsAnActionableWarningInsteadOfAnEmptySuccess() throws Exception {
        HotLinkProduct candidate = product(
                "https://store.weixin.qq.com/shop/a/no-media?" + UUID.randomUUID(), "没有可下载素材",
                BASE + "/goods/html-not-image", List.of(BASE + "/goods/not-found.jpg"), List.of());
        HotLinkProduct resolved = goodsMediaService.download(candidate);
        assertThat(resolved.assets()).isEmpty();
        assertThat(resolved.downloadWarnings()).containsExactly(
                "素材未下载（MAIN）：远端返回的不是图片或视频",
                "素材未下载（DETAIL）：远端返回 HTTP 404",
                "该页面未公开可下载的主图、详情图或视频；请确认链接是可在浏览器直接打开的商品详情页。");
        assertThat(listNames(goodsMediaService.root().resolve(resolved.goodsFolder()))).isEmpty();
    }

    @Test
    void productionGuardRejectsPrivateAndUnexpectedPortDestinationsBeforeReading() throws Exception {
        Path guardedRoot = Path.of(System.getProperty("java.io.tmpdir"), "pw-test-goods-guard-" + UUID.randomUUID());
        try {
            AppProperties production = new AppProperties();
            production.getGoods().setStorageDir(guardedRoot.toString());
            production.getGoods().setTimeoutSeconds(1);
            // allowPrivateHosts is false by default, so a loopback media server is never fetched.
            GoodsMediaService strict = new GoodsMediaService(production);
            HotLinkProduct candidate = product("https://store.weixin.qq.com/shop/a/guarded", "内网素材保护",
                    BASE + "/goods/main.png", List.of(), List.of());
            HotLinkProduct resolved = strict.download(candidate);
            assertThat(resolved.assets()).isEmpty();
            assertThat(resolved.downloadWarnings()).anyMatch(text -> text.contains("端口") || text.contains("内网"));
            assertThat(Files.walk(guardedRoot.resolve(resolved.goodsFolder())))
                    .allMatch(path -> Files.isDirectory(path));
        } finally {
            if (Files.exists(guardedRoot)) {
                try (Stream<Path> paths = Files.walk(guardedRoot)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private static HotLinkProduct product(String sourceUrl, String title, String mainImageUrl,
                                          List<String> details, List<String> videos) {
        return new HotLinkProduct(PlatformType.WECHAT, "微信小店", "官方商城公开商品页", "OFFICIAL_LINK",
                sourceUrl, "wx-item-1", title, title, "测试店铺", "测试品牌", "女装", "公开描述", null,
                mainImageUrl, details, videos, Map.of("颜色", "红色"), List.of("页面公开字段提示"), Instant.now(),
                null, List.of(), List.of());
    }

    private static List<String> listNames(Path folder) throws IOException {
        try (Stream<Path> names = Files.list(folder)) {
            return names.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    private static String encodePathSegment(String value) {
        return org.springframework.web.util.UriUtils.encodePathSegment(value, StandardCharsets.UTF_8);
    }

    private static byte[] image(String format) throws IOException {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(220, 35, 55));
        graphics.fillRect(0, 0, 2, 2);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, output)).isTrue();
        return output.toByteArray();
    }

    private static byte[] imageUnchecked(String format) {
        try {
            return image(format);
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static byte[] webp() {
        byte[] bytes = new byte[32];
        byte[] riff = "RIFF".getBytes(StandardCharsets.US_ASCII);
        byte[] webp = "WEBP".getBytes(StandardCharsets.US_ASCII);
        byte[] vp8 = "VP8 ".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(riff, 0, bytes, 0, 4);
        bytes[4] = 24;
        System.arraycopy(webp, 0, bytes, 8, 4);
        System.arraycopy(vp8, 0, bytes, 12, 4);
        return bytes;
    }

    private static byte[] mp4() {
        byte[] bytes = new byte[32];
        bytes[3] = 24;
        byte[] ftyp = "ftypisom".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(ftyp, 0, bytes, 4, 8);
        return bytes;
    }

    private static byte[] oversizePng(int length) {
        byte[] bytes = new byte[length];
        System.arraycopy(PNG, 0, bytes, 0, PNG.length);
        return bytes;
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            switch (path) {
                case "/goods/main-redirect.png" -> {
                    exchange.getResponseHeaders().set("Location", "/goods/main.png");
                    exchange.sendResponseHeaders(302, -1);
                }
                case "/goods/main.png" -> send(exchange, 200, PNG, "image/png");
                case "/goods/detail.jpg" -> send(exchange, 200, JPG, "image/jpeg");
                case "/goods/detail.webp" -> send(exchange, 200, WEBP, "image/webp");
                case "/goods/clip.mp4", "/goods/wrong-kind.mp4" -> {
                    // wrong-kind.mp4 deliberately advertises a video filename but returns PNG bytes.
                    boolean wrongKind = path.endsWith("wrong-kind.mp4");
                    send(exchange, 200, wrongKind ? PNG : MP4, "video/mp4");
                }
                case "/goods/html-not-image" -> send(exchange, 200,
                        "<html><body>not a product image</body></html>".getBytes(StandardCharsets.UTF_8), "text/html");
                case "/goods/oversize.png" -> send(exchange, 200, OVERSIZE, "image/png");
                case "/goods/not-found.jpg" -> send(exchange, 404,
                        "missing".getBytes(StandardCharsets.UTF_8), "text/plain");
                default -> send(exchange, 404, "not found".getBytes(StandardCharsets.UTF_8), "text/plain");
            }
        } finally {
            exchange.close();
        }
    }

    private static void send(HttpExchange exchange, int status, byte[] body, String contentType) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
