package com.productwarehouse.media.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.AiGenerateRequest;
import com.productwarehouse.media.dto.AiGenerateResponse;
import com.productwarehouse.media.model.MediaKind;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 素材生成入口。
 *
 * <p>默认零配置使用内置 DEMO：图片为服务端生成的 SVG 海报，视频为模板内置演示片。
 * 配置 {@code APP_AI_API_KEY} 后，图片请求会调用 OpenAI 兼容的
 * {@code POST {baseUrl}/images/generations} 接口并把返回的 base64 图片保存到媒体库。
 * 真实视频生成模型各家协议不同，模板只保留了同一服务接口作为扩展点。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiMediaService {

    private static final String[][] PALETTES = {
            {"#1e1b4b", "#4338ca", "#a78bfa", "#f9a8d4"},
            {"#0f172a", "#0369a1", "#38bdf8", "#99f6e4"},
            {"#3b0764", "#a21caf", "#f0abfc", "#fdba74"},
            {"#052e16", "#15803d", "#86efac", "#fef08a"}
    };

    private final AppProperties properties;
    private final MediaStorageService mediaStorageService;
    private final ObjectMapper objectMapper;

    public AiGenerateResponse generate(AiGenerateRequest request) {
        String prompt = request.prompt().trim();
        String style = request.style() == null ? "" : request.style().trim();
        String ratio = normalizeRatio(request.aspectRatio());
        if (request.kind() == MediaKind.VIDEO) {
            return new AiGenerateResponse("/api/media/demo/video", "demo-promo.webm", MediaKind.VIDEO,
                    "DEMO", prompt, ratio,
                    "已生成演示视频（内置演示模式）：当前返回模板自带的演示短片，真实视频生成服务为预留扩展。");
        }
        if (isRealProviderConfigured()) {
            try {
                return generateWithOpenAiCompatible(prompt, style, ratio);
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("AI image provider call failed: {}", ex.getMessage());
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "AI 图片生成服务调用失败，请检查模型配置或稍后重试");
            }
        }
        byte[] svg = renderPoster(prompt, style, ratio);
        String fileName = mediaStorageService.storeGenerated("svg", svg);
        return new AiGenerateResponse(mediaStorageService.urlOf(fileName), fileName, MediaKind.IMAGE,
                "DEMO", prompt, ratio,
                "已生成 AI 演示海报（内置演示模式）；配置 APP_AI_API_KEY 后将调用 OpenAI 兼容图片模型生成真实图片。");
    }

    private boolean isRealProviderConfigured() {
        String key = properties.getAi().getApiKey();
        return key != null && !key.isBlank();
    }

    private AiGenerateResponse generateWithOpenAiCompatible(String prompt, String style, String ratio) {
        AppProperties.Ai ai = properties.getAi();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(Math.max(10, ai.getTimeoutSeconds())).toMillis());
        RestClient client = RestClient.builder().baseUrl(ai.getBaseUrl()).requestFactory(factory).build();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", ai.getImageModel());
        body.put("prompt", style.isBlank() ? prompt : prompt + "。风格：" + style);
        body.put("n", 1);
        body.put("size", ai.getImageSize());
        JsonNode response = client.post()
                .uri("/images/generations")
                .header("Authorization", "Bearer " + ai.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
        String encoded = response == null ? null : response.path("data").path(0).path("b64_json").asText(null);
        if (encoded == null || encoded.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "AI 图片生成服务未返回 b64_json 图片数据");
        }
        byte[] imageBytes = Base64.getDecoder().decode(encoded);
        String fileName = mediaStorageService.storeGenerated("png", imageBytes);
        return new AiGenerateResponse(mediaStorageService.urlOf(fileName), fileName, MediaKind.IMAGE,
                "OPENAI_COMPATIBLE", prompt, ratio, "已由 " + ai.getImageModel() + " 生成并保存到媒体库");
    }

    private byte[] renderPoster(String prompt, String style, String ratio) {
        int width;
        int height;
        if ("3:4".equals(ratio)) {
            width = 900;
            height = 1200;
        } else if ("16:9".equals(ratio)) {
            width = 1200;
            height = 675;
        } else {
            width = 1200;
            height = 1200;
        }
        String[] palette = PALETTES[Math.abs((prompt + style).hashCode()) % PALETTES.length];
        List<String> lines = wrap(prompt, 16, 4);
        int lineHeight = 64;
        int startY = height / 2 - (lines.size() * lineHeight) / 2 + 20;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            text.append("<text x=\"").append(width / 2).append("\" y=\"").append(startY + i * lineHeight)
                    .append("\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC',sans-serif\" font-size=\"44\" font-weight=\"600\" fill=\"#ffffff\">")
                    .append(xml(lines.get(i))).append("</text>");
        }
        String styleLine = style.isBlank() ? "" :
                "<text x=\"" + (width / 2) + "\" y=\"" + (startY + lines.size() * lineHeight + 44)
                        + "\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC',sans-serif\" font-size=\"26\" fill=\"#ffffff\" fill-opacity=\"0.75\">风格 · "
                        + xml(style.length() > 24 ? style.substring(0, 24) : style) + "</text>";
        int scale = Math.min(width, height);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + width + "\" height=\"" + height
                + "\" viewBox=\"0 0 " + width + " " + height + "\">"
                + "<defs><linearGradient id=\"bg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\">"
                + "<stop offset=\"0%\" stop-color=\"" + palette[0] + "\"/>"
                + "<stop offset=\"55%\" stop-color=\"" + palette[1] + "\"/>"
                + "<stop offset=\"100%\" stop-color=\"" + palette[2] + "\"/>"
                + "</linearGradient>"
                + "<radialGradient id=\"g1\" cx=\"25%\" cy=\"20%\" r=\"75%\">"
                + "<stop offset=\"0%\" stop-color=\"" + palette[3] + "\" stop-opacity=\"0.55\"/>"
                + "<stop offset=\"100%\" stop-color=\"" + palette[3] + "\" stop-opacity=\"0\"/>"
                + "</radialGradient></defs>"
                + "<rect width=\"" + width + "\" height=\"" + height + "\" fill=\"url(#bg)\"/>"
                + "<rect width=\"" + width + "\" height=\"" + height + "\" fill=\"url(#g1)\"/>"
                + "<circle cx=\"" + (width - 150) + "\" cy=\"140\" r=\"" + (scale * 0.23) + "\" fill=\"#ffffff\" fill-opacity=\"0.09\"/>"
                + "<circle cx=\"" + (width * 0.82) + "\" cy=\"" + (height - 120) + "\" r=\"" + (scale * 0.27) + "\" fill=\"" + palette[3] + "\" fill-opacity=\"0.16\"/>"
                + "<circle cx=\"120\" cy=\"" + (height - 150) + "\" r=\"" + (scale * 0.18) + "\" fill=\"none\" stroke=\"#ffffff\" stroke-opacity=\"0.16\" stroke-width=\"2\"/>"
                + "<text x=\"" + (width / 2) + "\" y=\"88\" text-anchor=\"middle\" font-family=\"Arial,sans-serif\" font-size=\"24\" letter-spacing=\"8\" fill=\"#ffffff\" fill-opacity=\"0.85\">AI VISUAL STUDIO</text>"
                + "<rect x=\"" + (width / 2 - 82) + "\" y=\"128\" width=\"164\" height=\"42\" rx=\"21\" fill=\"#ffffff\" fill-opacity=\"0.14\"/>"
                + "<text x=\"" + (width / 2) + "\" y=\"156\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC',sans-serif\" font-size=\"22\" fill=\"#ffffff\" fill-opacity=\"0.9\">AI 演示生成</text>"
                + text + styleLine
                + "<text x=\"" + (width / 2) + "\" y=\"" + (height - 64) + "\" text-anchor=\"middle\" font-family=\"'Microsoft YaHei','PingFang SC',sans-serif\" font-size=\"22\" letter-spacing=\"2\" fill=\"#ffffff\" fill-opacity=\"0.62\">模板内置演示海报 · 非真实 AI 模型输出</text>"
                + "</svg>";
        return svg.getBytes(StandardCharsets.UTF_8);
    }

    private static String normalizeRatio(String ratio) {
        if (ratio == null || ratio.isBlank()) {
            return "1:1";
        }
        String cleaned = ratio.trim();
        return switch (cleaned) {
            case "1:1", "3:4", "16:9" -> cleaned;
            default -> throw BusinessException.badRequest("画面比例仅支持 1:1、3:4 或 16:9");
        };
    }

    private static List<String> wrap(String text, int lineLength, int maxLines) {
        List<String> lines = new ArrayList<>();
        int[] codePoints = text.replaceAll("\\s+", " ").codePoints().toArray();
        int offset = 0;
        while (offset < codePoints.length && lines.size() < maxLines) {
            int end = Math.min(codePoints.length, offset + lineLength);
            String line = new String(codePoints, offset, end - offset);
            if (lines.size() == maxLines - 1 && end < codePoints.length) {
                line = line.substring(0, Math.max(0, line.length() - 1)) + "…";
            }
            lines.add(line);
            offset = end;
        }
        if (lines.isEmpty()) {
            lines.add("精选好物");
        }
        return lines;
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
