package com.productwarehouse.shareimport.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Windows-desktop-only capture of an already-open Kuaishou mini-program window
 * inside WeChat. The helper only reads UI Automation text from this machine; it
 * does not open links, send input, read chat databases or access the clipboard.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatKuaishouWindowCaptureService {

    private static final String PLATFORM = "KUAISHOU";
    private static final String HELPER_RELATIVE = "tools/wechat-kuaishou-reader/read-kuaishou-window.ps1";

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final KuaishouWindowCaptureParser captureParser;
    private final WechatKuaishouWindowMediaService windowMediaService;

    public ShareImportResponse captureKuaishou() {
        AppProperties.WechatCapture capture = properties.getWechatCapture();
        if (!capture.isEnabled()) {
            return disabled("本机微信小程序窗口读取未启用。请仅在后端所在的 Windows 电脑上，"
                    + "将服务端环境变量 APP_WECHAT_CAPTURE_ENABLED 设为 true 并重启后端；"
                    + "也可继续使用粘贴文案或手工录入。");
        }
        if (!isWindows()) {
            return disabled("微信小程序窗口读取只支持运行后端的 Windows 桌面，不能在 Linux/Docker/远程服务器上读取本机微信窗口。");
        }
        Path helper = resolveHelper(capture.getScriptPath());
        if (helper == null) {
            return disabled("没有找到微信小程序窗口读取助手（" + HELPER_RELATIVE + "）。请确认项目/安装目录完整，"
                    + "或配置 APP_WECHAT_CAPTURE_SCRIPT；也可继续使用粘贴文案或手工录入。");
        }

        Path output = null;
        Path processLog = null;
        try {
            output = Files.createTempFile("pw-ks-window-", ".json");
            processLog = Files.createTempFile("pw-ks-window-", ".log");
            List<String> command = buildCommand(capture, helper, output);
            long startedAt = System.nanoTime();
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(processLog.toFile())
                    .start();
            process.getOutputStream().close();
            boolean finished = process.waitFor(Math.max(1, capture.getTimeoutSeconds()), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                log.warn("WeChat Kuaishou window reader timed out after {}s", capture.getTimeoutSeconds());
                return issue(ShareImportStatus.CAPTURE_FAILED,
                        "读取微信小程序窗口超时，请稍后重试；请确认微信已打开快手商品详情后再读取。", true, "RETRY_LATER");
            }
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            if (process.exitValue() != 0 || Files.size(output) == 0) {
                log.warn("WeChat Kuaishou window reader exited {} after {}ms: {}", process.exitValue(), elapsedMs,
                        clippedLog(processLog));
                return issue(ShareImportStatus.CAPTURE_FAILED,
                        "读取本机微信小程序窗口失败，请确认微信已登录并保持前端/后端在同一台 Windows 电脑上后重试。",
                        true, "RETRY_LATER");
            }

            JsonNode root;
            try {
                root = objectMapper.readTree(Files.readAllBytes(output));
            } catch (IOException ex) {
                log.warn("WeChat Kuaishou window reader returned invalid JSON after {}ms: {}", elapsedMs,
                        ex.getClass().getSimpleName());
                return issue(ShareImportStatus.CAPTURE_FAILED, "微信小程序窗口读取结果格式异常，请稍后重试。",
                        true, "RETRY_LATER");
            }
            if (root == null || !root.path("ok").asBoolean(false)) {
                String code = root == null ? "" : root.path("code").asText("");
                if ("WINDOW_NOT_FOUND".equals(code)) {
                    return issue(ShareImportStatus.CAPTURE_WINDOW_NOT_FOUND,
                            "没有找到已打开的「快手短视频」微信小程序窗口。请先在微信「文件传输助手」点击快手商品卡片，"
                                    + "等待商品详情页加载完成并保持窗口打开，再回到这里点击读取。",
                            true, "OPEN_KUAISHOU_MINI_PROGRAM");
                }
                log.warn("WeChat Kuaishou window reader returned code={} after {}ms", code, elapsedMs);
                return issue(ShareImportStatus.CAPTURE_FAILED,
                        "读取本机微信小程序窗口失败，请稍后重试；若持续失败，请确认微信已登录并已打开快手商品详情。",
                        true, "RETRY_LATER");
            }

            List<String> texts = new ArrayList<>();
            JsonNode textNodes = root.path("texts");
            if (textNodes.isArray()) {
                for (JsonNode node : textNodes) {
                    if (node.isTextual() && texts.size() < Math.max(1, capture.getMaxTextNodes())) {
                        texts.add(node.asText());
                    }
                }
            }
            log.info("WeChat Kuaishou window reader captured {} text nodes in {}ms (window={})",
                    texts.size(), elapsedMs, root.path("windowTitle").asText(""));
            String pageProductId = root.path("pageProductId").asText("");
            String pageSellerId = root.path("pageSellerId").asText("");
            Optional<HotLinkProduct> product = captureParser.parse(texts, pageProductId, pageSellerId);
            if (product.isEmpty()) {
                return issue(ShareImportStatus.CAPTURE_PAGE_NOT_RECOGNIZED,
                        "已找到快手短视频小程序窗口，但当前页面不是可识别的商品详情页（未找到商品标题与购买区域）。"
                                + "请回到商品详情页后重试，或继续粘贴分享文案/手工录入。",
                        true, "OPEN_PRODUCT_DETAIL_IN_WECHAT");
            }
            HotLinkProduct enriched = windowMediaService.attach(product.get(), pageProductId, pageSellerId);
            return ShareImportResponse.resolved(PLATFORM, resolvedMessage(enriched), enriched);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("WeChat Kuaishou window reader was interrupted");
            return issue(ShareImportStatus.CAPTURE_FAILED, "读取微信小程序窗口被中断，请稍后重试。", true, "RETRY_LATER");
        } catch (IOException | RuntimeException ex) {
            // Do not log captured text or raw process output; exception type is enough for diagnosis.
            log.warn("WeChat Kuaishou window reader failed: {}", ex.getClass().getSimpleName());
            return issue(ShareImportStatus.CAPTURE_FAILED,
                    "读取本机微信小程序窗口失败，请确认微信已登录并保持窗口打开后重试。", true, "RETRY_LATER");
        } finally {
            deleteQuietly(output);
            deleteQuietly(processLog);
        }
    }

    private static String resolvedMessage(HotLinkProduct product) {
        List<com.productwarehouse.media.dto.HotLinkAsset> assets = product.assets() == null ? List.of() : product.assets();
        long images = assets.stream().filter(asset -> "IMAGE".equals(asset.kind())).count();
        long videos = assets.stream().filter(asset -> "VIDEO".equals(asset.kind())).count();
        if (images + videos == 0) {
            return KuaishouWindowCaptureParser.READ_MESSAGE;
        }
        return "已从微信内快手小程序窗口读取商品信息并保存 " + images + " 张图片、" + videos
                + " 个视频到 Goods/" + (product.goodsFolder() == null ? "" : product.goodsFolder())
                + "；请在表单核对并补充 SKU、库存等缺失字段后保存。";
    }

    private List<String> buildCommand(AppProperties.WechatCapture capture, Path helper, Path output) {
        List<String> command = new ArrayList<>();
        command.add(StringUtils.hasText(capture.getPowershellPath()) ? capture.getPowershellPath() : "powershell.exe");
        command.addAll(List.of("-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-File", helper.toString(), "-OutputPath", output.toString()));
        if (StringUtils.hasText(capture.getWindowTitle())) {
            command.add("-WindowTitle");
            command.add(capture.getWindowTitle());
        }
        if (StringUtils.hasText(capture.getProcessName())) {
            command.add("-ProcessName");
            command.add(capture.getProcessName());
        }
        command.add("-MaxTextNodes");
        command.add(String.valueOf(Math.max(1, capture.getMaxTextNodes())));
        return command;
    }

    private Path resolveHelper(String configuredPath) {
        Path cwd = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        List<Path> candidates = new ArrayList<>();
        if (StringUtils.hasText(configuredPath)) {
            Path configured = Path.of(configuredPath.trim());
            candidates.add(configured.isAbsolute() ? configured.normalize() : cwd.resolve(configured).normalize());
        }
        candidates.add(cwd.resolve(HELPER_RELATIVE).normalize());
        candidates.add(cwd.resolve("..").resolve(HELPER_RELATIVE).normalize());
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static ShareImportResponse disabled(String message) {
        return issue(ShareImportStatus.CAPTURE_DISABLED, message, false, "USE_PASTE_OR_MANUAL_INPUT");
    }

    private static ShareImportResponse issue(ShareImportStatus status, String message, boolean retryable, String nextAction) {
        return ShareImportResponse.issue(status, PLATFORM, message, retryable, nextAction);
    }

    private static String clippedLog(Path processLog) {
        try {
            long size = Files.size(processLog);
            if (size == 0) {
                return "(no process output)";
            }
            int limit = (int) Math.min(size, 800L);
            byte[] bytes = new byte[limit];
            try (var input = Files.newInputStream(processLog)) {
                int read = input.readNBytes(bytes, 0, limit);
                if (read < limit) {
                    bytes = java.util.Arrays.copyOf(bytes, read);
                }
            }
            return new String(bytes, StandardCharsets.UTF_8).replaceAll("\\s+", " ").strip();
        } catch (IOException ex) {
            return "(process output unavailable)";
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Temporary helper file; failure to delete is not user-facing.
        }
    }
}
