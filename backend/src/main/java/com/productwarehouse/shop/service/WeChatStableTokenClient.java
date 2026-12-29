package com.productwarehouse.shop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.productwarehouse.config.AppProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Instant;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Official WeChat Shop "get stable access token" call
 * ({@code POST /cgi-bin/stable_token}).
 *
 * <p>The request body follows the published contract exactly: grant_type, appid, secret,
 * force_refresh. Secrets never appear in exceptions or logs. A WeChat business error is
 * commonly returned with HTTP 200, so {@code errcode} is checked even on 2xx responses.</p>
 */
@Component
public class WeChatStableTokenClient {

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public WeChatStableTokenClient(RestClient.Builder restClientBuilder, AppProperties properties,
                                   ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        int timeoutSeconds = Math.max(1, properties.getWechat().getTimeoutSeconds());
        // The WeChat gateway rejects a POST sent with Transfer-Encoding: chunked and no
        // Content-Length using an empty HTTP 412. SimpleClientHttpRequestFactory streams
        // JSON bodies chunked; the JDK HttpClient publishes the serialized byte[] with a
        // fixed Content-Length instead (enforced by the integration-test stub as well).
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        this.restClient = restClientBuilder.clone().requestFactory(requestFactory).build();
    }

    public TokenResult fetch(String appId, String appSecret, boolean forceRefresh) {
        String endpoint = properties.getWechat().getStableTokenUrl();
        Instant checkedAt = Instant.now();
        if (!StringUtils.hasText(endpoint)) {
            return TokenResult.failure("CONFIG_ERROR", "未配置微信稳定版接口地址", null, endpoint, checkedAt);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("grant_type", "client_credential");
        payload.put("appid", appId);
        payload.put("secret", appSecret);
        payload.put("force_refresh", forceRefresh);
        byte[] requestBody;
        try {
            requestBody = objectMapper.writeValueAsBytes(payload);
        } catch (JsonProcessingException e) {
            return TokenResult.failure("CONFIG_ERROR", "无法序列化微信接口请求", null, endpoint, checkedAt);
        }
        try {
            JsonNode root = restClient.post()
                    .uri(URI.create(endpoint.trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.USER_AGENT, "ProductWarehouse-WeChatStableToken/1.0")
                    .contentLength(requestBody.length)
                    .body(requestBody)
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.isObject()) {
                return TokenResult.failure("INVALID_RESPONSE", "微信接口返回空响应或非 JSON 对象",
                        null, endpoint, checkedAt);
            }
            JsonNode errcode = root.get("errcode");
            if (errcode != null && !errcode.isNull() && errcode.asInt(0) != 0) {
                int code = errcode.asInt();
                String errmsg = sanitize(text(root, "errmsg"), 200);
                return TokenResult.failure(String.valueOf(code),
                        errmsg.isEmpty() ? "微信接口返回业务错误" : errmsg,
                        solutionFor(code), endpoint, checkedAt);
            }
            String accessToken = text(root, "access_token");
            long expiresIn = parseExpiresIn(root.get("expires_in"));
            if (accessToken.isEmpty() || expiresIn <= 0) {
                return TokenResult.failure("INVALID_RESPONSE", "响应缺少 access_token 或 expires_in 无效",
                        null, endpoint, checkedAt);
            }
            // WeChat recommends reserving at least 512 characters of storage space.
            if (accessToken.length() > 8192) {
                return TokenResult.failure("INVALID_RESPONSE", "响应中的 access_token 超出安全长度",
                        null, endpoint, checkedAt);
            }
            return TokenResult.success(accessToken, expiresIn, endpoint, checkedAt);
        } catch (ResourceAccessException e) {
            return TokenResult.failure("NETWORK_ERROR", "无法连接微信接口，请检查网络或超时设置",
                    "确认服务器可访问 api.weixin.qq.com，或配置受信任的网关地址后重试", endpoint, checkedAt);
        } catch (RestClientResponseException e) {
            WeChatHttpError httpError = parseHttpError(e.getResponseBodyAsString());
            if (httpError != null) {
                return TokenResult.failure(String.valueOf(httpError.errcode()), httpError.errmsg(),
                        solutionFor(httpError.errcode()), endpoint, checkedAt);
            }
            if (e.getStatusCode().value() == 412) {
                return TokenResult.failure("HTTP_412", "微信接口返回 HTTP 412（请求被网关拒绝）",
                        "微信网关要求请求体带固定 Content-Length；请确认后端已升级、请求未被代理改写为 Transfer-Encoding: chunked",
                        endpoint, checkedAt);
            }
            return TokenResult.failure("HTTP_" + e.getStatusCode().value(),
                    "微信接口返回 HTTP " + e.getStatusCode().value(), null, endpoint, checkedAt);
        } catch (RestClientException | IllegalArgumentException e) {
            return TokenResult.failure("INVALID_RESPONSE", "微信接口响应格式异常或无法解析",
                    null, endpoint, checkedAt);
        }
    }

    private WeChatHttpError parseHttpError(String body) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            JsonNode code = node == null ? null : node.get("errcode");
            if (code == null || code.isNull()) {
                return null;
            }
            return new WeChatHttpError(code.asInt(), sanitize(text(node, "errmsg"), 200));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static long parseExpiresIn(JsonNode node) {
        if (node == null || node.isNull()) {
            return -1;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        try {
            return Long.parseLong(node.asText().trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText("").trim();
    }

    private static String sanitize(String input, int maxLength) {
        if (input == null) {
            return "";
        }
        String cleaned = input.replaceAll("[\\r\\n\\t]+", " ").trim();
        return cleaned.length() <= maxLength ? cleaned : cleaned.substring(0, maxLength);
    }

    private static String solutionFor(int code) {
        return switch (code) {
            case -1 -> "微信系统繁忙，请稍后重试";
            case 40002 -> "请确认 grant_type 为 client_credential";
            case 40013 -> "AppID 不合法，请核对微信小店后台的 AppID（区分大小写）";
            case 40125 -> "AppSecret 不正确，请核对微信小店后台的 AppSecret";
            case 40164 -> "当前服务器出口 IP 不在白名单，请到微信小店后台配置 IP 白名单";
            case 41002 -> "缺少 appid，请填写 AppID";
            case 41004 -> "缺少 secret，请填写 AppSecret";
            case 43002 -> "该接口仅支持 POST 调用";
            case 45009 -> "已达到微信接口每日调用上限，请次日再试或联系微信";
            case 45011 -> "调用过于频繁，请稍后重试";
            case 89503 -> "此次调用需要微信管理员确认，请耐心等候";
            case 89506 -> "当前 IP 调用请求被管理员拒绝，请 24 小时后重试并联系管理员";
            case 89507 -> "当前 IP 调用请求被管理员拒绝，请 1 小时后重试并联系管理员";
            default -> null;
        };
    }

    private record WeChatHttpError(int errcode, String errmsg) {
    }

    /**
     * Result of one stable_token call. {@code accessToken} is only non-null on success and
     * must never be serialized to a browser response or written to logs.
     */
    public record TokenResult(
            boolean success,
            String accessToken,
            Long expiresIn,
            String errCode,
            String errMsg,
            String solution,
            String endpoint,
            Instant checkedAt
    ) {
        static TokenResult success(String accessToken, long expiresIn, String endpoint, Instant checkedAt) {
            return new TokenResult(true, accessToken, expiresIn, null, null, null, endpoint, checkedAt);
        }

        static TokenResult failure(String errCode, String errMsg, String solution, String endpoint,
                                   Instant checkedAt) {
            return new TokenResult(false, null, null, errCode, errMsg, solution, endpoint, checkedAt);
        }
    }
}
