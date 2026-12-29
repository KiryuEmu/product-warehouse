package com.productwarehouse.media.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Function;

/**
 * Shared transport boundary for official keyword-search clients.
 *
 * <p>Only HTTP/JSON handling lives here; URL construction, signing, pagination
 * and platform field mappings stay with each provider. Requests never follow
 * redirects, responses are size-bounded, and failures never include the signed
 * request URL or configured credentials.</p>
 */
final class SearchApiHttp {

    private SearchApiHttp() {
    }

    static HttpClient newClient(AppProperties.HotSearch settings) {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(1, settings.getTimeoutSeconds())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /**
     * Sends a prepared request and returns the validated JSON object.
     *
     * @param name          provider display name used in actionable errors (e.g. 快手小店)
     * @param errorDetails  formats an optional platform error suffix from the response body
     */
    static JsonNode execute(HttpClient httpClient, AppProperties.HotSearch settings,
                            ObjectMapper objectMapper, HttpRequest request, String name,
                            Function<JsonNode, String> errorDetails) {
        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw gateway(name + "搜索被中断，请稍后重试");
        } catch (IOException ex) {
            throw gateway("无法连接" + name + "开放平台，请检查网络或稍后重试");
        }
        byte[] bytes;
        try (InputStream body = response.body()) {
            long limit = Math.max(1024, settings.getMaxResponseBytes());
            bytes = body.readNBytes((int) Math.min(limit + 1, Integer.MAX_VALUE - 8L));
            if (bytes.length > limit) {
                throw gateway(name + "返回的搜索数据过大，已停止读取");
            }
        } catch (IOException ex) {
            throw gateway("读取" + name + "搜索结果失败，请稍后重试");
        }

        JsonNode root = null;
        String bodyText = new String(bytes, StandardCharsets.UTF_8);
        if (!bodyText.isBlank()) {
            try {
                root = objectMapper.readTree(bodyText);
            } catch (JsonProcessingException ignored) {
                root = null;
            }
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw gateway(name + "开放平台请求失败（HTTP " + response.statusCode() + "）"
                    + errorDetails.apply(root));
        }
        if (root == null || !root.isObject()) {
            throw gateway(name + "返回了无法解析的搜索响应，请稍后重试");
        }
        return root;
    }

    private static BusinessException gateway(String message) {
        return new BusinessException(HttpStatus.BAD_GATEWAY, message);
    }
}
