package com.productwarehouse.platform.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.platform.spi.PlatformApiException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Minimal WeChat Shop product API transport. Every request is sent as a fixed-length byte
 * array over HTTP/1.1 (the WeChat gateway rejects chunked POST bodies). Business errors
 * are returned in {@link ApiResponse}; transport / non-JSON responses raise PlatformApiException.
 */
@Component
public class WeChatProductApiClient {

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public WeChatProductApiClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        int timeoutSeconds = Math.max(1, properties.getWechat().getTimeoutSeconds());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public ApiResponse postJson(String accessToken, String path, Map<String, Object> payload) {
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(payload);
        } catch (IOException ex) {
            throw new PlatformApiException("无法序列化微信小店请求", ex);
        }
        return send(accessToken, path, "application/json", bytes);
    }

    public ApiResponse uploadImage(String accessToken, byte[] image, String fileName, int width, int height) {
        if (image == null || image.length == 0) {
            throw new PlatformApiException("微信商品图片为空，无法上传");
        }
        if (width <= 0 || height <= 0) {
            throw new PlatformApiException("无法识别微信商品图片尺寸：" + fileName);
        }
        String boundary = "----PWWeChat" + UUID.randomUUID().toString().replace("-", "");
        String extension = extensionOf(fileName);
        // WeChat only accepts bmp / jpg / jpeg / png / webp for product images.
        if (!StringUtils.hasText(extension) || !(extension.equals("jpg") || extension.equals("jpeg")
                || extension.equals("png") || extension.equals("bmp") || extension.equals("webp"))) {
            throw new PlatformApiException("微信小店仅接受 JPG / PNG / BMP / WEBP 图片：" + fileName);
        }
        String contentType = extension.equals("jpg") || extension.equals("jpeg") ? "image/jpeg"
                : "image/" + extension;
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"media\"; filename=\"image." + extension + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(image);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new PlatformApiException("无法构造微信图片上传请求", ex);
        }
        String path = "/shop/ec/basics/img/upload?upload_type=0&resp_type=1&height=" + height + "&width=" + width;
        return send(accessToken, path, "multipart/form-data; boundary=" + boundary, out.toByteArray());
    }

    /**
     * WeChat's product-video upload is a resumable-by-key, chunked protocol:
     * initupload -> uploadpart (the service sends 1 MiB of file data per request so the
     * multipart envelope stays within WeChat's 2 MB request limit) -> finishupload -> getplayinfo.
     * This method submits a single multipart {@code media} chunk.
     */
    public ApiResponse uploadVideoPart(String accessToken, String uploadKey, int partNumber, byte[] chunk) {
        if (chunk == null || chunk.length == 0) {
            throw new PlatformApiException("微信视频分块为空，无法上传");
        }
        if (!StringUtils.hasText(uploadKey)) {
            throw new PlatformApiException("微信视频上传缺少 video_upload_key");
        }
        if (partNumber < 1 || partNumber > 10000) {
            throw new PlatformApiException("微信视频分块编号超出范围：1-10000");
        }
        String boundary = "----PWWeChatVideo" + UUID.randomUUID().toString().replace("-", "");
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"media\"; filename=\"part-"
                + String.format("%04d", partNumber) + ".bin\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream(chunk.length + 512);
        try {
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(chunk);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new PlatformApiException("无法构造微信视频分块上传请求", ex);
        }
        String path = "/shop/ec/basics/video/uploadpart?video_upload_key="
                + URLEncoder.encode(uploadKey, StandardCharsets.UTF_8) + "&partnum=" + partNumber;
        return send(accessToken, path, "multipart/form-data; boundary=" + boundary, out.toByteArray());
    }

    /** GET with URL-encoded query parameters. access_token is appended by {@link #sendGet}. */
    public ApiResponse get(String accessToken, String path, Map<String, String> query) {
        String queryString = query == null ? "" : query.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(String.valueOf(entry.getValue()), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String fullPath = path + (queryString.isEmpty() ? "" : (path.contains("?") ? "&" : "?") + queryString);
        return sendGet(accessToken, fullPath);
    }

    private ApiResponse send(String accessToken, String path, String contentType, byte[] body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUri(accessToken, path)))
                .timeout(Duration.ofSeconds(timeoutSeconds()))
                .header("Content-Type", contentType)
                .header("Accept", "application/json")
                .header("User-Agent", "ProductWarehouse-WeChatProduct/1.0")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return exchange(request);
    }

    private ApiResponse sendGet(String accessToken, String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(apiUri(accessToken, path)))
                .timeout(Duration.ofSeconds(timeoutSeconds()))
                .header("Accept", "application/json")
                .header("User-Agent", "ProductWarehouse-WeChatProduct/1.0")
                .GET()
                .build();
        return exchange(request);
    }

    private String apiUri(String accessToken, String path) {
        if (!StringUtils.hasText(accessToken)) {
            throw new PlatformApiException("微信 access_token 为空，无法调用商品接口");
        }
        String base = StringUtils.hasText(properties.getWechat().getApiBaseUrl())
                ? properties.getWechat().getApiBaseUrl().trim() : "https://api.weixin.qq.com";
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String separator = path.contains("?") ? "&" : "?";
        return base + path + separator + "access_token="
                + URLEncoder.encode(accessToken, StandardCharsets.UTF_8);
    }

    private int timeoutSeconds() {
        return Math.max(1, properties.getWechat().getTimeoutSeconds());
    }

    private ApiResponse exchange(HttpRequest request) {
        HttpResponse<byte[]> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new PlatformApiException("微信小店接口调用被中断", ex);
        } catch (IOException ex) {
            throw new PlatformApiException("无法连接微信小店接口，请检查网络或超时设置", ex);
        }
        JsonNode root = null;
        if (response.body() != null && response.body().length > 0) {
            try {
                root = objectMapper.readTree(response.body());
            } catch (IOException ignored) {
                // handled below as a non-JSON response
            }
        }
        int httpStatus = response.statusCode();
        if (root == null || !root.isObject()) {
            throw new PlatformApiException("微信小店接口返回非 JSON 响应（HTTP " + httpStatus + "）");
        }
        JsonNode errcode = root.get("errcode");
        int code = errcode == null || errcode.isNull() ? (httpStatus >= 200 && httpStatus < 300 ? 0 : httpStatus)
                : errcode.asInt(httpStatus >= 200 && httpStatus < 300 ? 0 : httpStatus);
        String errmsg = root.hasNonNull("errmsg") ? root.get("errmsg").asText("") : "";
        boolean success = code == 0 && httpStatus >= 200 && httpStatus < 300;
        return new ApiResponse(success, code, errmsg, root);
    }

    private static String extensionOf(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase();
    }

    public record ApiResponse(boolean success, int errCode, String errMsg, JsonNode body) {
    }
}
