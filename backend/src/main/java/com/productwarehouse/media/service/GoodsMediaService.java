package com.productwarehouse.media.service;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkAsset;
import com.productwarehouse.media.dto.HotLinkProduct;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads promotional material exposed by an official product page into
 * Goods/, serves it read-only to the product form. Ordinary web sources use
 * Goods/&lt;short name&gt;_&lt;link hash&gt;/; mini-program captures create an immutable
 * snapshot per call under Goods/&lt;capture date&gt;/&lt;full product name&gt;/. Only
 * public http(s) destinations are fetched;
 * responses are size-limited and identified by their binary signature, never
 * by the remote filename or declared Content-Type alone.
 */
@Slf4j
@Service
public class GoodsMediaService {

    public static final String URL_PREFIX = "/api/goods/files/";
    private static final Pattern GENERATED_FILE = Pattern.compile(
            "(main|detail|video)-\\d{1,3}\\.(?:jpg|png|webp|gif|bmp|mp4|webm|mov)");
    private static final int MAX_IMAGES = 50;
    private static final int MAX_VIDEOS = 5;

    private final AppProperties properties;
    private final HttpClient httpClient;
    /** Single-flight coordinator: one in-progress refresh per final directory. */
    private final ConcurrentHashMap<Path, CompletableFuture<HotLinkProduct>> inFlight = new ConcurrentHashMap<>();
    /** Directories whose single-flight leader is the current thread (guards re-entrant calls). */
    private final ThreadLocal<Set<Path>> ledDirectories = ThreadLocal.withInitial(HashSet::new);
    /** Bounds concurrent file transfers, globally and per original host. */
    private final DownloadGate downloadGate;

    public GoodsMediaService(AppProperties properties) {
        this.properties = properties;
        int timeout = Math.max(1, properties.getGoods().getTimeoutSeconds());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeout))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        this.downloadGate = new DownloadGate(properties.getGoods().getMaxConcurrentDownloads(),
                properties.getGoods().getMaxConcurrentPerHost());
    }

    @PostConstruct
    void initialize() {
        try {
            Files.createDirectories(root());
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建商品素材目录 Goods: " + root(), ex);
        }
    }

    public Path root() {
        return Paths.get(properties.getGoods().getStorageDir()).toAbsolutePath().normalize();
    }

    /** Maps a URL returned by this service back to a real file under Goods/. */
    public Optional<Path> resolveLocalFile(String publicUrl) {
        if (publicUrl == null || !publicUrl.startsWith(URL_PREFIX)) {
            return Optional.empty();
        }
        String remainder = publicUrl.substring(URL_PREFIX.length());
        if (remainder.contains("?") || remainder.contains("#")) {
            return Optional.empty();
        }
        String[] parts = remainder.split("/", -1);
        // Ordinary links keep one folder below Goods; dated watch snapshots use
        // two (capture date + full product name). Never accept arbitrary depth.
        if (parts.length < 2 || parts.length > 3) {
            return Optional.empty();
        }
        try {
            Path base = root();
            Path file = base;
            for (String rawPart : parts) {
                String segment = UriUtils.decode(rawPart, StandardCharsets.UTF_8);
                if (segment.isBlank() || ".".equals(segment) || "..".equals(segment)
                        || segment.contains("/") || segment.contains("\\") || segment.indexOf('\0') >= 0) {
                    return Optional.empty();
                }
                file = file.resolve(segment).normalize();
            }
            if (!file.startsWith(base) || !Files.isRegularFile(file)) {
                return Optional.empty();
            }
            return Optional.of(file);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public String urlOf(String folder, String fileName) {
        StringBuilder url = new StringBuilder(URL_PREFIX);
        for (String segment : folder.split("/", -1)) {
            url.append(UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8)).append('/');
        }
        return url.append(UriUtils.encodePathSegment(fileName, StandardCharsets.UTF_8)).toString();
    }

    /**
     * Downloads main image, detail images and videos. A failed file never hides
     * other successful downloads; every skipped file is named in downloadWarnings.
     * Concurrent calls for the same product folder are coalesced into one refresh
     * and share its result; calls for different folders run concurrently within the
     * configured global and per-host file transfer limits. Transfers run on the
     * calling threads (no executor is owned) and no database connection is touched.
     */
    public HotLinkProduct download(HotLinkProduct product) {
        return downloadInternal(product, null);
    }

    /**
     * Role-aware variant for sources that expose more than one main gallery
     * image (for example a mini-program product carousel). Every call creates a
     * brand-new immutable snapshot under Goods/&lt;capture date&gt;/&lt;full product
     * name&gt;/; a repeated capture gets a new "(2)", "(3)"... sibling, so old
     * files are never deleted or overwritten. A mini-program page has no public
     * sourceUrl; using the ordinary link-hash folder would make every capture of
     * the same short title collide. The ordinary download(product) contract and
     * its folder layout remain unchanged.
     */
    public HotLinkProduct downloadWithRoles(HotLinkProduct product, List<MediaRequest> requestedMedia) {
        if (requestedMedia == null || requestedMedia.isEmpty()) {
            return product;
        }
        for (MediaRequest item : requestedMedia) {
            if (item == null || item.url() == null || item.url().isBlank()
                    || !(("IMAGE".equals(item.kind()) && ("MAIN".equals(item.role()) || "DETAIL".equals(item.role())))
                    || ("VIDEO".equals(item.kind()) && "VIDEO".equals(item.role())))) {
                throw new IllegalArgumentException("素材请求的 kind/role 不合法");
            }
        }
        return downloadSnapshot(product, List.copyOf(requestedMedia));
    }

    private HotLinkProduct downloadSnapshot(HotLinkProduct product, List<MediaRequest> requestedMedia) {
        Path directory = allocateSnapshotDirectory(product);
        String folder = root().relativize(directory).toString().replace('\\', '/');
        return downloadInto(product, folder, directory, requestedMedia);
    }

    /**
     * Atomically reserves a fresh snapshot directory. Files.createDirectory is
     * the collision arbiter, so two simultaneous captures of the same product
     * can never share or overwrite each other's folder.
     */
    private Path allocateSnapshotDirectory(HotLinkProduct product) {
        Path base = root();
        String date = LocalDate.now().toString();
        Path dateDirectory = base.resolve(date).normalize();
        if (!dateDirectory.startsWith(base)) {
            throw new IllegalStateException("素材抓取日期目录不合法");
        }
        try {
            Files.createDirectories(dateDirectory);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建素材抓取日期目录 " + date, ex);
        }
        String productName = fullProductName(product);
        for (int sequence = 1; sequence <= 9999; sequence++) {
            String suffix = sequence == 1 ? "" : " (" + sequence + ")";
            String name = fitDirectoryName(productName, suffix);
            Path directory = dateDirectory.resolve(name).normalize();
            if (!directory.startsWith(dateDirectory) || directory.getParent() == null
                    || !dateDirectory.equals(directory.getParent())) {
                throw new IllegalStateException("商品素材批次目录不合法");
            }
            try {
                Files.createDirectory(directory);
                return directory;
            } catch (FileAlreadyExistsException exists) {
                // Same-day repeat or concurrent capture: keep the previous snapshot
                // untouched and try the next human-readable sibling name.
            } catch (IOException ex) {
                throw new IllegalStateException("无法新建商品素材批次目录 " + date + "/" + name, ex);
            }
        }
        throw new IllegalStateException("无法新建商品素材批次目录：同日重名次数过多");
    }

    /** Uses the complete product title (not the legacy 28-code-point short name). */
    private static String fullProductName(HotLinkProduct product) {
        String title = product.title() == null ? "" : product.title();
        String name = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}\\p{Z}]", " ")
                .replaceAll("\\s+", " ").strip();
        while (name.endsWith(".") || name.endsWith(" ")) {
            name = name.substring(0, name.length() - 1);
        }
        if (name.isBlank()) {
            name = product.platformLabel() == null || product.platformLabel().isBlank()
                    ? "商品素材" : product.platformLabel();
        }
        if (name.matches("(?i)^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?$")) {
            name = "_" + name;
        }
        return name;
    }

    private static String fitDirectoryName(String fullName, String suffix) {
        int maxUnits = 255 - suffix.length();
        String stem;
        if (fullName.length() <= maxUnits) {
            stem = fullName;
        } else {
            int end = Math.max(0, maxUnits);
            if (end > 0 && Character.isHighSurrogate(fullName.charAt(end - 1))
                    && Character.isLowSurrogate(fullName.charAt(end))) {
                end--;
            }
            stem = fullName.substring(0, end);
            while (stem.endsWith(".") || stem.endsWith(" ")) {
                stem = stem.substring(0, stem.length() - 1);
            }
        }
        return stem + suffix;
    }

    private HotLinkProduct downloadInternal(HotLinkProduct product, List<MediaRequest> requestedMedia) {
        String folder = folderName(product);
        Path base = root();
        Path directory = base.resolve(folder).normalize();
        if (!directory.startsWith(base)) {
            throw new IllegalStateException("素材目录不合法");
        }
        if (ledDirectories.get().contains(directory)) {
            // Re-entrant call from the thread already refreshing this folder: run inline
            // instead of waiting on our own in-flight future.
            return downloadInto(product, folder, directory, requestedMedia);
        }
        CompletableFuture<HotLinkProduct> mine = new CompletableFuture<>();
        CompletableFuture<HotLinkProduct> leader = inFlight.putIfAbsent(directory, mine);
        if (leader != null) {
            return awaitShared(leader);
        }
        ledDirectories.get().add(directory);
        try {
            HotLinkProduct result = downloadInto(product, folder, directory, requestedMedia);
            mine.complete(result);
            return result;
        } catch (RuntimeException | Error ex) {
            mine.completeExceptionally(ex);
            throw ex;
        } finally {
            Set<Path> led = ledDirectories.get();
            led.remove(directory);
            if (led.isEmpty()) {
                ledDirectories.remove();
            }
            // Followers already hold `mine`; later callers start a fresh refresh.
            inFlight.remove(directory, mine);
        }
    }

    private static HotLinkProduct awaitShared(CompletableFuture<HotLinkProduct> shared) {
        try {
            return shared.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("素材下载被中断", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("素材下载失败", cause);
        }
    }

    /** Refreshes one folder. Only the single-flight leader for the directory runs this method. */
    private HotLinkProduct downloadInto(HotLinkProduct product, String folder, Path directory,
                                        List<MediaRequest> requestedMedia) {
        try {
            Files.createDirectories(directory);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建素材目录 " + folder, ex);
        }
        try (var entries = Files.list(directory)) {
            for (Path old : entries.toList()) {
                if (GENERATED_FILE.matcher(old.getFileName().toString()).matches()) {
                    Files.deleteIfExists(old);
                }
            }
        } catch (IOException ex) {
            log.warn("Unable to clean previous generated media in {}", directory, ex);
        }

        List<Pending> pending = requestedMedia == null
                ? pendingMedia(product)
                : requestedMedia.stream().map(item -> new Pending(item.kind(), item.role(), item.url())).toList();
        List<HotLinkAsset> assets = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int mainNo = 0;
        int detailNo = 0;
        int videoNo = 0;
        for (Pending item : pending) {
            String baseName;
            if ("MAIN".equals(item.role())) {
                baseName = "main-" + String.format("%02d", ++mainNo);
            } else if ("VIDEO".equals(item.role())) {
                baseName = "video-" + String.format("%02d", ++videoNo);
            } else {
                baseName = "detail-" + String.format("%02d", ++detailNo);
            }
            try {
                Download download = downloadOne(item.url(), item.kind(), directory, baseName);
                assets.add(new HotLinkAsset(item.kind(), item.role(), download.fileName(),
                        folder + "/" + download.fileName(), urlOf(folder, download.fileName()),
                        item.url(), download.size()));
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                log.info("Skip downloadable material {} ({}): {}", item.url(), item.role(), message);
                warnings.add("素材未下载（" + item.role() + "）：" + message);
            }
        }
        if (assets.isEmpty()) {
            warnings.add("该页面未公开可下载的主图、详情图或视频；请确认链接是可在浏览器直接打开的商品详情页。");
        }
        return new HotLinkProduct(product.platform(), product.platformLabel(), product.provider(),
                product.dataSource(), product.sourceUrl(), product.externalId(), product.title(),
                product.listingTitle(), product.shopName(), product.brand(), product.categoryName(),
                product.description(), product.price(), product.mainImageUrl(), product.detailImages(),
                product.videoUrls(), product.attributes(), product.warnings(), product.resolvedAt(),
                folder, List.copyOf(assets), List.copyOf(warnings));
    }

    private static List<Pending> pendingMedia(HotLinkProduct product) {
        LinkedHashSet<String> images = new LinkedHashSet<>();
        List<Pending> pending = new ArrayList<>();
        if (product.mainImageUrl() != null && !product.mainImageUrl().isBlank()) {
            images.add(product.mainImageUrl());
            pending.add(new Pending("IMAGE", "MAIN", product.mainImageUrl()));
        }
        for (String url : product.detailImages()) {
            if (url == null || url.isBlank() || !images.add(url)) {
                continue;
            }
            if (images.size() > MAX_IMAGES) {
                break;
            }
            pending.add(new Pending("IMAGE", "DETAIL", url));
        }
        LinkedHashSet<String> videos = new LinkedHashSet<>();
        for (String url : product.videoUrls()) {
            if (url == null || url.isBlank() || !videos.add(url)) {
                continue;
            }
            if (videos.size() > MAX_VIDEOS) {
                break;
            }
            pending.add(new Pending("VIDEO", "VIDEO", url));
        }
        return pending;
    }

    private static String folderName(HotLinkProduct product) {
        String title = product.title() == null ? "" : product.title();
        String base = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ")
                .replaceAll("\\s+", " ").trim();
        while (base.endsWith(".") || base.endsWith(" ")) {
            base = base.substring(0, base.length() - 1);
        }
        int[] codePoints = base.codePoints().limit(28).toArray();
        base = new String(codePoints, 0, codePoints.length).trim();
        if (base.isBlank()) {
            base = product.platformLabel() == null || product.platformLabel().isBlank()
                    ? "商品素材" : product.platformLabel();
        }
        String identity = product.sourceUrl() == null ? "" : product.sourceUrl();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8));
            return base + "_" + HexFormat.of().formatHex(digest).substring(0, 10);
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成素材目录名称", ex);
        }
    }

    private Download downloadOne(String rawUrl, String expectedKind, Path directory, String baseName)
            throws IOException, InterruptedException {
        URI original = validatedMediaUri(URI.create(rawUrl));
        // Admission is charged to the validated original host; redirect targets are still
        // validated hop by hop in transfer(), but share this host's limit.
        String host = original.getHost().toLowerCase(Locale.ROOT);
        downloadGate.acquire(host);
        try {
            return transfer(original, expectedKind, directory, baseName);
        } finally {
            downloadGate.release(host);
        }
    }

    private Download transfer(URI start, String expectedKind, Path directory, String baseName)
            throws IOException, InterruptedException {
        URI current = start;
        int redirects = 0;
        HttpResponse<InputStream> response;
        while (true) {
            HttpRequest request = HttpRequest.newBuilder(current)
                    .timeout(Duration.ofSeconds(Math.max(1, properties.getGoods().getTimeoutSeconds())))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/131.0 Safari/537.36")
                    .header("Accept", "image/*,video/*,*/*;q=0.8")
                    .GET().build();
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                break;
            }
            closeQuietly(response.body());
            int max = Math.max(0, properties.getGoods().getMaxRedirects());
            if (redirects >= max) {
                throw new IOException("重定向次数过多");
            }
            Optional<String> location = response.headers().firstValue("Location");
            if (location.isEmpty() || location.get().isBlank()) {
                throw new IOException("重定向缺少目标地址");
            }
            current = validatedMediaUri(current.resolve(location.get().trim()));
            redirects++;
        }
        try (InputStream body = response.body()) {
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("远端返回 HTTP " + response.statusCode());
            }
            String contentType = response.headers().firstValue("Content-Type").orElse("")
                    .toLowerCase(Locale.ROOT);
            if (contentType.startsWith("text/") || contentType.contains("html") || contentType.contains("json")) {
                throw new IOException("远端返回的不是图片或视频");
            }
            long maxBytes = "VIDEO".equals(expectedKind)
                    ? properties.getGoods().getMaxVideoBytes() : properties.getGoods().getMaxImageBytes();
            maxBytes = Math.max(1, maxBytes);
            Optional<Long> declared = response.headers().firstValue("Content-Length")
                    .flatMap(GoodsMediaService::parseLong);
            if (declared.isPresent() && declared.get() > maxBytes) {
                throw new IOException("文件超过 " + (maxBytes / 1024 / 1024) + "MB 限制");
            }
            byte[] head = body.readNBytes(16);
            Identified identified = identify(head);
            if (identified == null) {
                throw new IOException("文件格式不受支持（仅下载 JPG/PNG/WEBP/GIF/BMP 图片及 MP4/WEBM/MOV 视频）");
            }
            if (!expectedKind.equals(identified.kind())) {
                throw new IOException("远端内容类型与预期素材不一致");
            }
            String fileName = baseName + "." + identified.extension();
            Path part = directory.resolve("." + baseName + "-" + UUID.randomUUID() + ".part");
            Path target = directory.resolve(fileName).normalize();
            if (!target.startsWith(directory) || target.getParent() == null) {
                throw new IOException("素材文件名不合法");
            }
            long total = 0;
            try (OutputStream out = Files.newOutputStream(part)) {
                out.write(head);
                total += head.length;
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = body.read(buffer)) >= 0) {
                    total += read;
                    if (total > maxBytes) {
                        throw new IOException("文件超过 " + (maxBytes / 1024 / 1024) + "MB 限制");
                    }
                    out.write(buffer, 0, read);
                }
            } catch (Exception ex) {
                Files.deleteIfExists(part);
                throw ex;
            }
            if (total <= 0) {
                Files.deleteIfExists(part);
                throw new IOException("远端文件为空");
            }
            try {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ex) {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return new Download(fileName, total);
        }
    }

    private URI validatedMediaUri(URI uri) throws IOException {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IOException("仅支持 http/https 素材地址");
        }
        if (uri.getHost() == null || uri.getHost().isBlank() || uri.getRawUserInfo() != null
                || uri.getRawAuthority() == null || uri.getRawAuthority().contains("@")) {
            throw new IOException("素材地址格式不合法");
        }
        boolean testMode = properties.getGoods().isAllowPrivateHosts();
        int port = uri.getPort();
        if (!testMode && port != -1 && port != 80 && port != 443) {
            throw new IOException("素材地址端口不在允许范围内");
        }
        if (!testMode) {
            try {
                InetAddress[] addresses = InetAddress.getAllByName(uri.getHost());
                if (addresses.length == 0) {
                    throw new IOException("域名没有地址记录");
                }
                for (InetAddress address : addresses) {
                    if (HotProductLinkService.isInternalAddress(address)) {
                        throw new IOException("素材地址指向内网或保留地址");
                    }
                }
            } catch (IOException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IOException("无法解析素材域名");
            }
        }
        return uri;
    }

    /** Identifies a file from its bytes. The first 16 bytes are sufficient for these formats. */
    static Identified identify(byte[] head) {
        if (head == null || head.length < 4) {
            return null;
        }
        if ((head[0] & 0xff) == 0x89 && head[1] == 0x50 && head[2] == 0x4e && head[3] == 0x47) {
            return new Identified("IMAGE", "png");
        }
        if ((head[0] & 0xff) == 0xff && (head[1] & 0xff) == 0xd8 && (head[2] & 0xff) == 0xff) {
            return new Identified("IMAGE", "jpg");
        }
        if (head[0] == 'G' && head[1] == 'I' && head[2] == 'F' && head[3] == '8') {
            return new Identified("IMAGE", "gif");
        }
        if (head.length >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return new Identified("IMAGE", "webp");
        }
        if (head[0] == 'B' && head[1] == 'M') {
            return new Identified("IMAGE", "bmp");
        }
        if (head.length >= 12 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            boolean quicktime = head[8] == 'q' && head[9] == 't';
            return new Identified("VIDEO", quicktime ? "mov" : "mp4");
        }
        if ((head[0] & 0xff) == 0x1a && (head[1] & 0xff) == 0x45
                && (head[2] & 0xff) == 0xdf && (head[3] & 0xff) == 0xa3) {
            return new Identified("VIDEO", "webm");
        }
        return null;
    }

    private static Optional<Long> parseLong(String value) {
        try {
            return Optional.of(Long.parseLong(value.trim()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // best effort
        }
    }

    record Identified(String kind, String extension) {
    }

    /** Caller-supplied role for a role-aware download (multiple MAIN images). */
    public record MediaRequest(String kind, String role, String url) {
    }

    private record Pending(String kind, String role, String url) {
    }

    private record Download(String fileName, long size) {
    }

    /**
     * Admission control for file transfers: at most maxConcurrentDownloads transfers are in
     * flight overall and at most maxConcurrentPerHost for any one original host. A host that has
     * reached its own cap therefore cannot occupy the global slots reserved for other hosts.
     * Waiters hold no permit, and no lock is held while a transfer performs I/O.
     */
    private static final class DownloadGate {
        private final int maxConcurrentDownloads;
        private final int maxConcurrentPerHost;
        private final Map<String, Integer> activeByHost = new HashMap<>();
        private int active;

        DownloadGate(int maxConcurrentDownloads, int maxConcurrentPerHost) {
            this.maxConcurrentDownloads = Math.max(1, maxConcurrentDownloads);
            this.maxConcurrentPerHost = Math.max(1, maxConcurrentPerHost);
        }

        synchronized void acquire(String host) throws InterruptedException {
            while (active >= maxConcurrentDownloads
                    || activeByHost.getOrDefault(host, 0) >= maxConcurrentPerHost) {
                wait();
            }
            active++;
            activeByHost.merge(host, 1, Integer::sum);
        }

        synchronized void release(String host) {
            active--;
            activeByHost.computeIfPresent(host, (key, count) -> count == 1 ? null : count - 1);
            notifyAll();
        }
    }
}
