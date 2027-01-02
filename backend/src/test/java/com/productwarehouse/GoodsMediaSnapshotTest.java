package com.productwarehouse;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.GoodsMediaService;
import com.productwarehouse.media.service.GoodsMediaService.MediaRequest;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A mini-program item has no public source URL. Its role-aware captures therefore use a dated,
 * human-readable snapshot directory; a second capture must keep the first snapshot intact.
 */
class GoodsMediaSnapshotTest {

    private static final byte[] FIRST_PNG = png(0x11);
    private static final byte[] SECOND_PNG = png(0x22);
    private final List<HttpServer> servers = new ArrayList<>();
    private final List<Path> roots = new ArrayList<>();

    @AfterEach
    void cleanup() throws IOException {
        servers.forEach(server -> server.stop(0));
        for (Path root : roots) {
            if (Files.exists(root)) {
                try (var paths = Files.walk(root)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    @Test
    void repeatCaptureKeepsEarlierSnapshotUnderDatedFullProductTitle() throws Exception {
        String title = "冬季时尚老人加绒加厚保暖女士针织毛线帽中老年帽子 ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        assertThat(title.codePointCount(0, title.length())).isGreaterThan(28);
        HttpServer server = server(exchange -> {
            send(exchange, exchange.getRequestURI().getPath().contains("second") ? SECOND_PNG : FIRST_PNG);
        });
        GoodsMediaService service = service();
        String date = LocalDate.now().toString();
        MediaRequest firstMain = new MediaRequest("IMAGE", "MAIN", url(server, "/first-main.png"));
        MediaRequest firstDetail = new MediaRequest("IMAGE", "DETAIL", url(server, "/first-detail.png"));

        HotLinkProduct first = service.downloadWithRoles(miniProduct(title, server), List.of(firstMain, firstDetail));
        assertThat(first.goodsFolder()).isEqualTo(date + "/" + title);
        assertThat(first.assets()).extracting(HotLinkAsset::relativePath)
                .containsExactly(first.goodsFolder() + "/main-01.png", first.goodsFolder() + "/detail-01.png");
        Path firstFolder = service.root().resolve(first.goodsFolder());
        assertThat(Files.readAllBytes(firstFolder.resolve("main-01.png"))).isEqualTo(FIRST_PNG);
        assertThat(Files.readAllBytes(firstFolder.resolve("detail-01.png"))).isEqualTo(FIRST_PNG);
        assertThat(Files.list(firstFolder.getParent()).toList()).containsExactly(firstFolder);

        HotLinkProduct second = service.downloadWithRoles(miniProduct(title, server),
                List.of(new MediaRequest("IMAGE", "MAIN", url(server, "/second-main.png"))));
        HotLinkProduct third = service.downloadWithRoles(miniProduct(title, server),
                List.of(new MediaRequest("IMAGE", "MAIN", url(server, "/second-main.png"))));
        assertThat(second.goodsFolder()).isEqualTo(date + "/" + title + " (2)");
        assertThat(third.goodsFolder()).isEqualTo(date + "/" + title + " (3)");
        // The later captures each have their own files and never clean/overwrite the earlier batch.
        assertThat(Files.readAllBytes(firstFolder.resolve("main-01.png"))).isEqualTo(FIRST_PNG);
        assertThat(Files.readAllBytes(firstFolder.resolve("detail-01.png"))).isEqualTo(FIRST_PNG);
        assertThat(Files.readAllBytes(service.root().resolve(second.goodsFolder()).resolve("main-01.png")))
                .isEqualTo(SECOND_PNG);
        assertThat(Files.readAllBytes(service.root().resolve(third.goodsFolder()).resolve("main-01.png")))
                .isEqualTo(SECOND_PNG);
    }

    @Test
    void concurrentCapturesOfSameProductGetDistinctDirectories() throws Exception {
        HttpServer server = server(exchange -> send(exchange, FIRST_PNG));
        GoodsMediaService service = service();
        String title = "同日并发抓取同一商品——每次独立批次";
        HotLinkProduct candidate = miniProduct(title, server);
        List<MediaRequest> media = List.of(new MediaRequest("IMAGE", "MAIN", url(server, "/same.png")));
        int count = 8;
        ExecutorService callers = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<HotLinkProduct>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                futures.add(callers.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return service.downloadWithRoles(candidate, media);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<String> folders = new ArrayList<>();
            for (Future<HotLinkProduct> future : futures) {
                HotLinkProduct result = future.get(20, TimeUnit.SECONDS);
                assertThat(result.assets()).hasSize(1);
                folders.add(result.goodsFolder());
            }
            assertThat(folders).doesNotHaveDuplicates().hasSize(count);
            String date = LocalDate.now().toString();
            assertThat(folders).allMatch(folder -> folder.startsWith(date + "/" + title));
            assertThat(folders).contains(date + "/" + title);
            Path dateFolder = service.root().resolve(date);
            try (var children = Files.list(dateFolder)) {
                assertThat(children.count()).isEqualTo(count);
            }
            for (String folder : folders) {
                assertThat(service.resolveLocalFile(service.urlOf(folder, "main-01.png"))).isPresent();
                assertThat(Files.readAllBytes(service.root().resolve(folder).resolve("main-01.png")))
                        .isEqualTo(FIRST_PNG);
            }
        } finally {
            start.countDown();
            callers.shutdownNow();
        }
    }

    @Test
    void fullTitleIsHumanReadableAndSanitizedForWindows() throws Exception {
        HttpServer server = server(exchange -> send(exchange, FIRST_PNG));
        GoodsMediaService service = service();
        String title = "  蓝帆 冬季/加绒:加厚*帽子?<保暖>|系列.  ";
        MediaRequest media = new MediaRequest("IMAGE", "MAIN", url(server, "/one.png"));
        HotLinkProduct normal = service.downloadWithRoles(miniProduct(title, server), List.of(media));
        assertThat(normal.goodsFolder()).isEqualTo(LocalDate.now() + "/蓝帆 冬季 加绒 加厚 帽子 保暖 系列");

        HotLinkProduct reserved = service.downloadWithRoles(miniProduct("CON", server), List.of(media));
        assertThat(reserved.goodsFolder()).isEqualTo(LocalDate.now() + "/_CON");

        String longTitle = "长".repeat(280);
        HotLinkProduct longName = service.downloadWithRoles(miniProduct(longTitle, server), List.of(media));
        String leaf = longName.goodsFolder().substring(longName.goodsFolder().indexOf('/') + 1);
        assertThat(leaf.length()).isLessThanOrEqualTo(255);
        assertThat(leaf).isEqualTo("长".repeat(255));

        // A repeated long title still reserves the suffix and stays within one NTFS component.
        HotLinkProduct duplicate = service.downloadWithRoles(miniProduct(longTitle, server), List.of(media));
        String duplicateLeaf = duplicate.goodsFolder().substring(duplicate.goodsFolder().indexOf('/') + 1);
        assertThat(duplicateLeaf).isEqualTo("长".repeat(251) + " (2)");
        assertThat(duplicateLeaf.length()).isLessThanOrEqualTo(255);
    }

    @Test
    void nestedPublicUrlsResolveReadOnlyInsideGoodsAndRejectEscapes() throws Exception {
        HttpServer server = server(exchange -> send(exchange, FIRST_PNG));
        GoodsMediaService service = service();
        String title = "嵌套路径 商品?";
        HotLinkProduct captured = service.downloadWithRoles(miniProduct(title, server),
                List.of(new MediaRequest("IMAGE", "MAIN", url(server, "/one.png"))));
        HotLinkAsset asset = captured.assets().getFirst();
        Path local = service.root().resolve(captured.goodsFolder()).resolve(asset.fileName());
        assertThat(asset.url()).startsWith(GoodsMediaService.URL_PREFIX)
                .contains("202").contains("%E5").doesNotContain(" ");
        assertThat(service.resolveLocalFile(asset.url())).contains(local);
        // Encoded and legacy plain folder URLs both map to the snapshot file.
        assertThat(service.resolveLocalFile(GoodsMediaService.URL_PREFIX + captured.goodsFolder() + "/" + asset.fileName()))
                .contains(local);
        // Old one-level folders still resolve (ordinary hot-link / public download flows).
        Path legacy = Files.createDirectories(service.root().resolve("legacy"));
        Files.writeString(legacy.resolve("main-01.png"), "legacy", StandardCharsets.UTF_8);
        assertThat(service.resolveLocalFile(GoodsMediaService.URL_PREFIX + "legacy/main-01.png")).contains(legacy.resolve("main-01.png"));

        for (String bad : List.of(
                GoodsMediaService.URL_PREFIX + "../outside.png",
                GoodsMediaService.URL_PREFIX + "%2e%2e/outside.png",
                GoodsMediaService.URL_PREFIX + "date/%2e%2e/outside.png",
                GoodsMediaService.URL_PREFIX + "date/folder/..%5coutside.png",
                GoodsMediaService.URL_PREFIX + "a/b/c/d.png",
                GoodsMediaService.URL_PREFIX + "date%2Fescaped/main-01.png",
                GoodsMediaService.URL_PREFIX + "date/..%2Fescaped/main-01.png")) {
            assertThat(service.resolveLocalFile(bad)).as(bad).isEmpty();
        }
    }

    @Test
    void unmodifiedOrdinaryDownloadStillRefreshesItsHashFolder() throws Exception {
        HttpServer server = server(exchange -> send(exchange, exchange.getRequestURI().getPath().contains("new") ? SECOND_PNG : FIRST_PNG));
        GoodsMediaService service = service();
        String title = "普通公开链接商品";
        HotLinkProduct first = service.download(ordinaryProduct(title, server, "/old.png"));
        assertThat(first.goodsFolder()).doesNotContain("/").contains(title);
        HotLinkProduct refreshed = service.download(ordinaryProduct(title, server, "/new.png"));
        assertThat(refreshed.goodsFolder()).isEqualTo(first.goodsFolder());
        assertThat(Files.readAllBytes(service.root().resolve(refreshed.goodsFolder()).resolve("main-01.png")))
                .isEqualTo(SECOND_PNG);
    }

    private HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", handler);
        server.start();
        servers.add(server);
        return server;
    }

    private GoodsMediaService service() {
        Path root = Path.of(System.getProperty("java.io.tmpdir"), "pw-test-goods-snapshot-" + UUID.randomUUID());
        roots.add(root);
        AppProperties properties = new AppProperties();
        properties.getGoods().setStorageDir(root.toString());
        properties.getGoods().setAllowPrivateHosts(true);
        properties.getGoods().setTimeoutSeconds(10);
        properties.getGoods().setMaxImageBytes(1024 * 1024);
        return new GoodsMediaService(properties);
    }

    private static String url(HttpServer server, String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private static HotLinkProduct miniProduct(String title, HttpServer server) {
        return new HotLinkProduct(PlatformType.KUAISHOU, "快手小店", "微信小程序窗口", "WECHAT_WINDOW",
                "", "item-" + UUID.randomUUID(), title, title, "测试店铺", "测试品牌", "服饰",
                "小程序商品描述", null, url(server, "/fallback.png"), List.of(), List.of(), Map.of(), List.of(),
                Instant.now(), null, List.of(), List.of());
    }

    private static HotLinkProduct ordinaryProduct(String title, HttpServer server, String imagePath) {
        return new HotLinkProduct(PlatformType.WECHAT, "微信小店", "测试来源", "OFFICIAL_LINK",
                url(server, "/source"), "item-" + UUID.randomUUID(), title, title, "测试店铺", "测试品牌", "女装",
                "公开描述", null, url(server, imagePath), List.of(), List.of(), Map.of(), List.of(),
                Instant.now(), null, List.of(), List.of());
    }

    private static void send(HttpExchange exchange, byte[] body) throws IOException {
        try {
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        } finally {
            exchange.close();
        }
    }

    private static byte[] png(int marker) {
        byte[] bytes = new byte[64];
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(signature, 0, bytes, 0, signature.length);
        bytes[16] = (byte) marker;
        return bytes;
    }
}
