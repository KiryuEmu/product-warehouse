package com.productwarehouse;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.service.GoodsMediaService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deterministic concurrency checks for {@link GoodsMediaService} against a local stub HTTP
 * server. Handlers hold their responses open on latches, so the tests observe real overlap
 * (or its absence) instead of relying on download speed.
 */
class GoodsMediaDownloadConcurrencyTest {

    private final List<HttpServer> servers = new ArrayList<>();
    private final List<ExecutorService> executors = new ArrayList<>();
    private final List<Path> roots = new ArrayList<>();

    @AfterEach
    void cleanup() throws IOException {
        executors.forEach(ExecutorService::shutdownNow);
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
    void downloadsDifferentFoldersConcurrently() throws Exception {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        CountDownLatch bothInFlight = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try {
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                bothInFlight.countDown();
                release.await(10, TimeUnit.SECONDS);
                send(exchange, PNG, "image/png");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                exchange.close();
            } finally {
                active.decrementAndGet();
            }
        });
        GoodsMediaService service = service(2, 2);
        ExecutorService callers = callerPool();
        try {
            Future<HotLinkProduct> first = callers.submit(() -> service.download(product(
                    "https://store.weixin.qq.com/shop/a/" + UUID.randomUUID(), "并发甲",
                    base(server, "127.0.0.1") + "/a.png", List.of())));
            Future<HotLinkProduct> second = callers.submit(() -> service.download(product(
                    "https://store.weixin.qq.com/shop/a/" + UUID.randomUUID(), "并发乙",
                    base(server, "127.0.0.1") + "/b.png", List.of())));
            assertThat(bothInFlight.await(5, TimeUnit.SECONDS))
                    .as("two different product folders must reach the server at the same time").isTrue();
            release.countDown();
            HotLinkProduct firstResult = first.get(15, TimeUnit.SECONDS);
            HotLinkProduct secondResult = second.get(15, TimeUnit.SECONDS);
            assertThat(firstResult.goodsFolder()).isNotEqualTo(secondResult.goodsFolder());
            assertThat(firstResult.assets()).hasSize(1);
            assertThat(secondResult.assets()).hasSize(1);
            assertThat(peak.get()).isEqualTo(2);
            assertThat(active.get()).isZero();
            assertThat(Files.readAllBytes(service.root().resolve(firstResult.goodsFolder()).resolve("main-01.png")))
                    .isEqualTo(PNG);
            assertThat(Files.readAllBytes(service.root().resolve(secondResult.goodsFolder()).resolve("main-01.png")))
                    .isEqualTo(PNG);
        } finally {
            release.countDown();
        }
    }

    @Test
    void neverExceedsMaxConcurrentDownloads() throws Exception {
        int limit = 3;
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        AtomicInteger arrivals = new AtomicInteger();
        CountDownLatch limitReached = new CountDownLatch(limit);
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try {
                arrivals.incrementAndGet();
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                limitReached.countDown();
                release.await(10, TimeUnit.SECONDS);
                send(exchange, PNG, "image/png");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                exchange.close();
            } finally {
                active.decrementAndGet();
            }
        });
        // The per-host cap does not bind here: every request targets the same host and the
        // per-host cap equals the global cap, so only maxConcurrentDownloads can limit overlap.
        GoodsMediaService service = service(limit, limit);
        ExecutorService callers = callerPool();
        List<Future<HotLinkProduct>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 6; i++) {
                String path = "/global-" + i + ".png";
                results.add(callers.submit(() -> service.download(product(
                        "https://store.weixin.qq.com/shop/a/" + UUID.randomUUID(), "全局限流",
                        base(server, "127.0.0.1") + path, List.of()))));
            }
            assertThat(limitReached.await(5, TimeUnit.SECONDS))
                    .as("all %d global download permits must be usable at once", limit).isTrue();
            // Hold the first batch inside the server: if more than `limit` transfers were
            // admitted they would show up as extra active handlers during this window.
            Thread.sleep(300);
            assertThat(peak.get()).as("no more than maxConcurrentDownloads files may be in flight")
                    .isEqualTo(limit);
            assertThat(active.get()).isEqualTo(limit);
            assertThat(arrivals.get()).isEqualTo(limit);
            release.countDown();
            for (Future<HotLinkProduct> result : results) {
                assertThat(result.get(20, TimeUnit.SECONDS).assets()).hasSize(1);
            }
            assertThat(peak.get()).isEqualTo(limit);
            assertThat(arrivals.get()).isEqualTo(6);
            assertThat(active.get()).isZero();
        } finally {
            release.countDown();
        }
    }

    @Test
    void capsPerHostAndLetsOtherHostsUseTheRemainingGlobalSlots() throws Exception {
        AtomicInteger activeA = new AtomicInteger();
        AtomicInteger activeB = new AtomicInteger();
        AtomicInteger peakA = new AtomicInteger();
        AtomicInteger peakB = new AtomicInteger();
        CountDownLatch twoFromA = new CountDownLatch(2);
        CountDownLatch oneFromB = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        CountDownLatch releaseB = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            boolean hostA = exchange.getRequestURI().getPath().startsWith("/host-a/");
            AtomicInteger active = hostA ? activeA : activeB;
            AtomicInteger peak = hostA ? peakA : peakB;
            CountDownLatch release = hostA ? releaseA : releaseB;
            try {
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                (hostA ? twoFromA : oneFromB).countDown();
                release.await(10, TimeUnit.SECONDS);
                send(exchange, PNG, "image/png");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                exchange.close();
            } finally {
                active.decrementAndGet();
            }
        });
        // Global pool of 3 with at most 2 files per original host. Four folders on host A and
        // two folders on host B compete; A may only hold 2 slots, so B must still make progress.
        GoodsMediaService service = service(3, 2);
        ExecutorService callers = callerPool();
        List<Future<HotLinkProduct>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 4; i++) {
                String path = "/host-a/a-" + i + ".png";
                results.add(callers.submit(() -> service.download(product(
                        "https://store.weixin.qq.com/shop/a/a-" + UUID.randomUUID(), "甲站素材",
                        base(server, "127.0.0.1") + path, List.of()))));
            }
            assertThat(twoFromA.await(5, TimeUnit.SECONDS))
                    .as("host A must be able to use its full per-host allowance").isTrue();
            Thread.sleep(300);
            assertThat(peakA.get()).as("one host may hold at most maxConcurrentPerHost transfers")
                    .isEqualTo(2);
            assertThat(activeA.get()).isEqualTo(2);
            for (int i = 0; i < 2; i++) {
                String path = "/host-b/b-" + i + ".png";
                results.add(callers.submit(() -> service.download(product(
                        "https://store.weixin.qq.com/shop/b/b-" + UUID.randomUUID(), "乙站素材",
                        base(server, "localhost") + path, List.of()))));
            }
            assertThat(oneFromB.await(5, TimeUnit.SECONDS))
                    .as("another host must still get a global slot while host A is at its cap").isTrue();
            assertThat(activeA.get()).isEqualTo(2);
            assertThat(peakA.get()).isEqualTo(2);
            assertThat(activeB.get()).isEqualTo(1);
            releaseA.countDown();
            releaseB.countDown();
            for (Future<HotLinkProduct> result : results) {
                assertThat(result.get(20, TimeUnit.SECONDS).assets()).hasSize(1);
            }
            assertThat(peakA.get()).isEqualTo(2);
            assertThat(peakA.get() + peakB.get()).isGreaterThanOrEqualTo(3);
            assertThat(activeA.get() + activeB.get()).isZero();
        } finally {
            releaseA.countDown();
            releaseB.countDown();
        }
    }

    @Test
    void concurrentRefreshesOfTheSameFolderShareOneSingleFlight() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        AtomicInteger mainRequests = new AtomicInteger();
        CountDownLatch mainInFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            requests.incrementAndGet();
            String path = exchange.getRequestURI().getPath();
            try {
                if ("/same/main.png".equals(path)) {
                    mainRequests.incrementAndGet();
                    mainInFlight.countDown();
                    release.await(10, TimeUnit.SECONDS);
                    send(exchange, PNG, "image/png");
                } else if ("/same/detail.jpg".equals(path)) {
                    send(exchange, JPG, "image/jpeg");
                } else {
                    exchange.sendResponseHeaders(404, -1);
                    exchange.close();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                exchange.close();
            }
        });
        GoodsMediaService service = service(2, 2);
        String sourceUrl = "https://store.weixin.qq.com/shop/a/same-" + UUID.randomUUID();
        HotLinkProduct candidate = product(sourceUrl, "同目录单飞",
                base(server, "127.0.0.1") + "/same/main.png",
                List.of(base(server, "127.0.0.1") + "/same/detail.jpg"));
        ExecutorService callers = callerPool();
        CountDownLatch secondEntered = new CountDownLatch(1);
        try {
            Future<HotLinkProduct> first = callers.submit(() -> service.download(candidate));
            assertThat(mainInFlight.await(5, TimeUnit.SECONDS)).isTrue();
            Future<HotLinkProduct> second = callers.submit(() -> {
                secondEntered.countDown();
                return service.download(candidate);
            });
            assertThat(secondEntered.await(5, TimeUnit.SECONDS)).isTrue();
            // The first refresh is still blocked inside the server. The second caller must wait
            // for it (no extra request, no deletion of the partially written folder).
            Thread.sleep(300);
            assertThat(requests.get()).as("the waiting caller must not start its own refresh")
                    .isEqualTo(1);
            assertThat(second.isDone()).isFalse();
            release.countDown();
            HotLinkProduct firstResult = first.get(15, TimeUnit.SECONDS);
            HotLinkProduct secondResult = second.get(15, TimeUnit.SECONDS);
            assertThat(secondResult).isSameAs(firstResult);
            assertThat(requests.get()).as("exactly one main and one detail transfer may reach the server")
                    .isEqualTo(2);
            assertThat(mainRequests.get()).isEqualTo(1);
            assertThat(secondResult.assets()).extracting(HotLinkAsset::fileName)
                    .containsExactly("main-01.png", "detail-01.jpg");
            Path folder = service.root().resolve(firstResult.goodsFolder());
            assertThat(listNames(folder)).containsExactly("detail-01.jpg", "main-01.png");
            assertThat(Files.readAllBytes(folder.resolve("main-01.png"))).isEqualTo(PNG);
            assertThat(Files.readAllBytes(folder.resolve("detail-01.jpg"))).isEqualTo(JPG);

            // Once the single flight finishes, a later refresh runs again and cleans stale files.
            HotLinkProduct refreshed = service.download(product(sourceUrl, "同目录单飞",
                    base(server, "127.0.0.1") + "/same/detail.jpg", List.of()));
            assertThat(refreshed.goodsFolder()).isEqualTo(firstResult.goodsFolder());
            assertThat(refreshed.assets()).hasSize(1);
            assertThat(listNames(folder)).containsExactly("main-01.jpg");
            assertThat(mainRequests.get()).isEqualTo(1);
        } finally {
            release.countDown();
        }
    }

    private static final byte[] PNG = pngBytes();
    private static final byte[] JPG = jpgBytes();

    private HttpServer server(HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", handler);
        ExecutorService pool = Executors.newCachedThreadPool(daemonThreads("goods-stub-server"));
        executors.add(pool);
        server.setExecutor(pool);
        server.start();
        servers.add(server);
        return server;
    }

    private ExecutorService callerPool() {
        ExecutorService pool = Executors.newCachedThreadPool(daemonThreads("goods-download-caller"));
        executors.add(pool);
        return pool;
    }

    private static java.util.concurrent.ThreadFactory daemonThreads(String prefix) {
        AtomicInteger number = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private static String base(HttpServer server, String host) {
        return "http://" + host + ":" + server.getAddress().getPort();
    }

    private GoodsMediaService service(int maxConcurrentDownloads, int maxConcurrentPerHost) {
        Path root = Path.of(System.getProperty("java.io.tmpdir"),
                "pw-test-goods-concurrency-" + UUID.randomUUID());
        roots.add(root);
        AppProperties properties = new AppProperties();
        properties.getGoods().setStorageDir(root.toString());
        properties.getGoods().setAllowPrivateHosts(true);
        properties.getGoods().setTimeoutSeconds(10);
        properties.getGoods().setMaxImageBytes(1024 * 1024);
        properties.getGoods().setMaxConcurrentDownloads(maxConcurrentDownloads);
        properties.getGoods().setMaxConcurrentPerHost(maxConcurrentPerHost);
        return new GoodsMediaService(properties);
    }

    private static HotLinkProduct product(String sourceUrl, String title, String mainImageUrl,
                                          List<String> detailImages) {
        return new HotLinkProduct(PlatformType.WECHAT, "微信小店", "测试来源", "OFFICIAL_LINK",
                sourceUrl, "item-" + UUID.randomUUID(), title, title, "测试店铺", "测试品牌", "女装",
                "公开描述", null, mainImageUrl, detailImages, List.of(), Map.of(), List.of(),
                Instant.now(), null, List.of(), List.of());
    }

    private static List<String> listNames(Path folder) throws IOException {
        try (var names = Files.list(folder)) {
            return names.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    private static void send(HttpExchange exchange, byte[] body, String contentType) throws IOException {
        try {
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        } finally {
            exchange.close();
        }
    }

    private static byte[] pngBytes() {
        byte[] bytes = new byte[64];
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(signature, 0, bytes, 0, signature.length);
        return bytes;
    }

    private static byte[] jpgBytes() {
        byte[] bytes = new byte[64];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }
}
