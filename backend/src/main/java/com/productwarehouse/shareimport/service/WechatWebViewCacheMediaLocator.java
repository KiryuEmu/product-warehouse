package com.productwarehouse.shareimport.service;

import com.productwarehouse.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds the current Kuaishou product's media URLs in the local WeChat XWeb /
 * WebView disk cache. The cache keys are already-downloaded CDN URLs from the
 * user's currently opened page; this class only extracts URLs matching the
 * seller id taken from that page's address, and never returns cache tokens,
 * cookies, share links or other request metadata.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatWebViewCacheMediaLocator {

    private static final Pattern IMAGE_URL = Pattern.compile(
            "https://([a-z0-9-]+(?:\\.[a-z0-9-]+)*)/bs2/image-kwaishop-product/"
                    + "(ITEM_IMAGE|ITEM_DETAIL_IMAGE)-(\\d{6,24})-([0-9a-fA-F]{32})\\.(?:jpg|jpeg|png|webp)");
    private static final Pattern VIDEO_URL = Pattern.compile(
            "https://([a-z0-9-]+(?:\\.[a-z0-9-]+)*)/mediacloud/kwaishop-product-manage-video/video/"
                    + "([A-Za-z0-9_-]{6,120}\\.mp4)");
    private static final long MAX_BLOCK_BYTES = 64L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 192L * 1024 * 1024;

    private final AppProperties properties;

    public record LocatedMedia(List<String> mainImageUrls, List<String> detailImageUrls,
                              List<String> videoUrls, List<String> warnings, int cacheFilesScanned) {
        public boolean hasAny() {
            return !mainImageUrls.isEmpty() || !detailImageUrls.isEmpty() || !videoUrls.isEmpty();
        }
    }

    /**
     * @param sellerId numeric seller id from the current page URL's paramSellerId
     * @param expectedCarouselSlots page text's "1/N" N when available, used to
     *        reject a mixed cache produced by several products of the same seller
     */
    public LocatedMedia locate(String sellerId, Integer expectedCarouselSlots) {
        if (sellerId == null || !sellerId.matches("\\d{6,24}")) {
            return new LocatedMedia(List.of(), List.of(), List.of(),
                    List.of("未从当前页面地址取得店铺编号，未自动查找主图、详情图和视频。"), 0);
        }
        List<Path> dirs = resolveCacheDirs();
        if (dirs.isEmpty()) {
            return new LocatedMedia(List.of(), List.of(), List.of(),
                    List.of("未找到微信 WebView 缓存目录，未自动下载主图、详情图或视频。"), 0);
        }

        LinkedHashMap<String, String> main = new LinkedHashMap<>();
        LinkedHashMap<String, String> detail = new LinkedHashMap<>();
        LinkedHashMap<String, String> videos = new LinkedHashMap<>();
        int filesScanned = 0;
        int unreadable = 0;
        long totalBytes = 0;
        for (Path dir : dirs) {
            List<Path> blocks;
            try (Stream<Path> stream = Files.list(dir)) {
                blocks = stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().matches("data_\\d+"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
            } catch (IOException ex) {
                unreadable++;
                continue;
            }
            for (Path block : blocks) {
                try {
                    long size = Files.size(block);
                    if (size <= 0 || size > MAX_BLOCK_BYTES || totalBytes + size > MAX_TOTAL_BYTES) {
                        continue;
                    }
                    totalBytes += size;
                    String raw = new String(Files.readAllBytes(block), StandardCharsets.ISO_8859_1);
                    filesScanned++;
                    collectFrom(raw, sellerId, main, detail, videos);
                } catch (IOException ex) {
                    unreadable++;
                }
            }
        }

        List<String> warnings = new ArrayList<>();
        if (filesScanned == 0) {
            warnings.add("微信 WebView 缓存无法读取" + (unreadable > 0 ? "（有 " + unreadable + " 个缓存块暂时不可读）" : "")
                    + "，未自动下载主图、详情图或视频；请确认快手商品页已加载完整后重试。");
            return new LocatedMedia(List.of(), List.of(), List.of(), warnings, 0);
        }
        if (main.isEmpty() && detail.isEmpty() && videos.isEmpty()) {
            warnings.add("微信 WebView 缓存中没有找到当前店铺的商品图片或视频地址；请等待商品主图/详情图加载完成后再读取，或人工补充素材。");
            return new LocatedMedia(List.of(), List.of(), List.of(), warnings, filesScanned);
        }

        int expected = expectedCarouselSlots == null ? -1 : expectedCarouselSlots;
        if (expected > 0) {
            int mainSlots = main.size();
            int withVideo = main.size() + videos.size();
            boolean consistent = mainSlots == expected || withVideo == expected;
            boolean over = !consistent && (mainSlots > expected || withVideo > expected);
            if (over) {
                warnings.add("微信 WebView 缓存中该店铺的主图/视频数量（" + withVideo + "）超过当前页面轮播位（"
                        + expected + "），可能混有同店铺其它商品的缓存；为避免错配，本次未自动下载任何图片或视频。"
                        + "可关闭其它快手商品小程序、清理该页缓存后重试，或手工补充素材。");
                return new LocatedMedia(List.of(), List.of(), List.of(), warnings, filesScanned);
            }
            if (!consistent && mainSlots + videos.size() < expected) {
                warnings.add("页面显示 " + expected + " 个轮播位，微信缓存目前只找到 " + withVideo
                        + " 个主图/视频；可能部分素材尚未加载，已下载找到的部分。");
            }
        }
        return new LocatedMedia(List.copyOf(main.values()), List.copyOf(detail.values()),
                List.copyOf(videos.values()), List.copyOf(warnings), filesScanned);
    }

    private static void collectFrom(String raw, String sellerId,
                                    LinkedHashMap<String, String> main,
                                    LinkedHashMap<String, String> detail,
                                    LinkedHashMap<String, String> videos) {
        Matcher image = IMAGE_URL.matcher(raw);
        while (image.find()) {
            String host = image.group(1).toLowerCase(Locale.ROOT);
            if (!isAllowedMediaHost(host) || !sellerId.equals(image.group(3))) {
                continue;
            }
            String role = "ITEM_IMAGE".equals(image.group(2)) ? "main" : "detail";
            // Strip the x-oss webp transformation query to keep the original CDN object (.jpg/.png).
            String canonical = "https://" + host + "/bs2/image-kwaishop-product/"
                    + image.group(2) + "-" + image.group(3) + "-" + image.group(4).toLowerCase(Locale.ROOT)
                    + image.group(0).substring(image.group(0).lastIndexOf('.'));
            (role.equals("main") ? main : detail).putIfAbsent(canonical, canonical);
        }
        Matcher video = VIDEO_URL.matcher(raw);
        while (video.find()) {
            String host = video.group(1).toLowerCase(Locale.ROOT);
            if (!isAllowedMediaHost(host)) {
                continue;
            }
            String canonical = "https://" + host + "/mediacloud/kwaishop-product-manage-video/video/"
                    + video.group(2) + "?ss=vps";
            videos.putIfAbsent(canonical, canonical);
        }
    }

    private static boolean isAllowedMediaHost(String host) {
        return host.equals("becukwai.com") || host.endsWith(".becukwai.com")
                || host.equals("ecukwai.com") || host.endsWith(".ecukwai.com");
    }

    private List<Path> resolveCacheDirs() {
        List<Path> result = new ArrayList<>();
        String configured = properties.getWechatCapture().getWebviewCacheRoot();
        if (StringUtils.hasText(configured)) {
            Path root;
            try {
                root = Path.of(configured.trim()).toAbsolutePath().normalize();
            } catch (Exception ex) {
                return List.of();
            }
            addCacheDir(result, root);
            return result;
        }
        Path profiles = null;
        String appData = System.getenv("APPDATA");
        if (StringUtils.hasText(appData)) {
            profiles = Path.of(appData, "Tencent", "xwechat", "radium", "web", "profiles");
        }
        if (profiles == null || !Files.isDirectory(profiles)) {
            String userHome = System.getProperty("user.home", "");
            Path fallback = Path.of(userHome, "AppData", "Roaming", "Tencent", "xwechat", "radium", "web", "profiles");
            if (Files.isDirectory(fallback)) {
                profiles = fallback;
            }
        }
        if (profiles == null || !Files.isDirectory(profiles)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(profiles)) {
            List<Path> candidates = stream.filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith("webview_"))
                    .sorted(Comparator.comparingLong(WechatWebViewCacheMediaLocator::lastModifiedSafe).reversed())
                    .toList();
            for (Path candidate : candidates) {
                addCacheDir(result, candidate);
            }
        } catch (IOException ex) {
            // Return whatever was found; no cache path or raw metadata is logged.
        }
        return result;
    }

    private static void addCacheDir(List<Path> result, Path candidate) {
        if (candidate == null || !Files.isDirectory(candidate)) {
            return;
        }
        Path data = candidate.resolve("Cache").resolve("Cache_Data");
        if (Files.isDirectory(data)) {
            result.add(data);
            return;
        }
        try (Stream<Path> stream = Files.list(candidate)) {
            List<Path> children = stream.toList();
            // An explicit setting may point directly at .../Cache/Cache_Data.
            if (children.stream().anyMatch(path -> path.getFileName().toString().matches("data_\\d+"))) {
                result.add(candidate);
                return;
            }
            // Or at a parent that contains webview_* profile directories.
            for (Path child : children) {
                if (Files.isDirectory(child) && child.getFileName().toString().startsWith("webview_")) {
                    Path childData = child.resolve("Cache").resolve("Cache_Data");
                    if (Files.isDirectory(childData)) {
                        result.add(childData);
                    }
                }
            }
        } catch (IOException ex) {
            // Ignore unreadable candidate.
        }
    }

    private static long lastModifiedSafe(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException ex) {
            return 0L;
        }
    }
}
