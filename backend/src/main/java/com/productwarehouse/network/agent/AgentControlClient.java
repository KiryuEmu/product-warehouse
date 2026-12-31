package com.productwarehouse.network.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Loopback-only IPC client for pw-auth-agent. It never exposes the agent token
 * to the browser and never talks to a peer directly: all mTLS traffic is owned
 * by the agent process.
 */
@Slf4j
@Component
public class AgentControlClient {

    private final AppProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final String baseUrl;

    public AgentControlClient(AppProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        String raw = properties.getNetwork().getAgentUrl();
        this.baseUrl = raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(5, Math.max(1, properties.getNetwork().getTimeoutSeconds()))))
                .build();
    }

    public JsonNode status() {
        return get("/control/status");
    }

    public JsonNode nodes() {
        return get("/control/nodes");
    }

    public JsonNode accounts() {
        return get("/control/accounts");
    }

    public JsonNode directory() {
        return get("/control/directory");
    }

    public JsonNode initNetwork(Map<String, Object> request) {
        return post("/control/network/init", request);
    }

    public JsonNode joinNetwork(Map<String, Object> request) {
        return post("/control/network/join", request);
    }

    public JsonNode discovery() {
        return get("/control/discovery");
    }

    public JsonNode setDiscoveryEnabled(boolean enabled) {
        return post("/control/discovery/config", Map.of("enabled", enabled));
    }

    public JsonNode scanDiscovery() {
        return post("/control/discovery/scan", Map.of());
    }

    public JsonNode joinDiscovered(Map<String, Object> request) {
        return post("/control/discovery/join", request);
    }

    public JsonNode associateDiscovered(String nodeId) {
        return post("/control/discovery/associate", Map.of("nodeId", nodeId));
    }

    public JsonNode associations() {
        return get("/control/associations");
    }

    public JsonNode createInvite(int ttlSeconds) {
        return post("/control/network/invites", Map.of("ttlSeconds", ttlSeconds));
    }

    public JsonNode sync() {
        return post("/control/network/sync", Map.of());
    }

    public JsonNode login(String login, String password) {
        return post("/control/login", Map.of("login", login, "password", password));
    }

    public JsonNode createAccount(String actorUid, String username, String displayName, String password) {
        return post("/control/accounts/create", Map.of(
                "actorUid", actorUid, "username", username,
                "displayName", displayName, "password", password));
    }

    public JsonNode updateAccountStatus(String uid, String actorUid, String status) {
        return post("/control/accounts/" + uid + "/status",
                Map.of("actorUid", actorUid, "status", status));
    }

    public JsonNode sendTransfer(Map<String, Object> request) {
        return post("/control/transfers/send", request);
    }

    public JsonNode inbox() {
        return get("/control/inbox");
    }

    public JsonNode ackInbox(String transferId) {
        return post("/control/inbox/" + transferId + "/ack", Map.of());
    }

    private JsonNode get(String path) {
        return call("GET", path, null);
    }

    private JsonNode post(String path, Object body) {
        return call("POST", path, body);
    }

    private JsonNode call(String method, String path, Object body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(Math.max(1, properties.getNetwork().getTimeoutSeconds())))
                    .header("Accept", "application/json");
            String token = properties.getNetwork().getAgentToken();
            if (token != null && !token.isBlank()) {
                builder.header("Authorization", "Bearer " + token.trim());
            }
            if ("POST".equals(method)) {
                String json = body == null ? "{}" : mapper.writeValueAsString(body);
                builder.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            } else {
                builder.GET();
            }
            HttpResponse<String> response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode json = response.body() == null || response.body().isBlank()
                    ? mapper.nullNode() : mapper.readTree(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String message = json.path("message").asText("");
                if (message.isBlank()) {
                    message = "认证助手接口调用失败（HTTP " + response.statusCode() + "）";
                }
                HttpStatus status = response.statusCode() == 401 ? HttpStatus.UNAUTHORIZED
                        : response.statusCode() == 403 ? HttpStatus.FORBIDDEN
                        : response.statusCode() == 404 ? HttpStatus.NOT_FOUND
                        : response.statusCode() == 409 ? HttpStatus.CONFLICT
                        : response.statusCode() >= 500 ? HttpStatus.BAD_GATEWAY : HttpStatus.BAD_REQUEST;
                throw new BusinessException(status, message);
            }
            return json;
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "认证助手请求被中断");
        } catch (Exception ex) {
            log.warn("Calling local auth agent failed: {} {}", method, path, ex);
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                    "无法连接本机认证助手，请确认 pw-auth-agent 已启动");
        }
    }
}
