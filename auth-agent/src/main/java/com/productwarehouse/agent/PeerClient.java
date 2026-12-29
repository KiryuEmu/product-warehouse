package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Collection;

/**
 * Small HTTPS/mTLS client used only for root/PW-LAN peer traffic. System proxy settings are never used,
 * so traffic is pinned to the configured LAN endpoint and trust root.
 */
final class PeerClient {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);

    private PeerClient() {}

    static <T> T enroll(String url, String rootCertPem, Object body, Class<T> responseType) {
        return exchange(url, null, Crypto.certFromPem(rootCertPem), null, "POST", body, responseType);
    }

    static <T> T postMtl(String url, X509Certificate nodeCert, X509Certificate rootCert, PrivateKey nodeKey,
                         Object body, Class<T> responseType, boolean unused) {
        return exchange(url, nodeCert, rootCert, nodeKey, "POST", body, responseType);
    }

    static <T> T getMtl(String url, X509Certificate nodeCert, X509Certificate rootCert, PrivateKey nodeKey,
                        Class<T> responseType, boolean unused) {
        return exchange(url, nodeCert, rootCert, nodeKey, "GET", null, responseType);
    }

    private static <T> T exchange(String url, X509Certificate nodeCert, X509Certificate rootCert, PrivateKey nodeKey,
                                  String method, Object body, Class<T> responseType) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw AgentException.badRequest("对端节点必须使用 https:// 地址");
            }
            HttpClient client = newClient(nodeCert, nodeKey, rootCert);
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "pw-auth-agent/" + Models.PROTOCOL_VERSION);
            if ("POST".equals(method)) {
                byte[] bytes = Crypto.JSON.writeValueAsBytes(body == null ? Crypto.JSON.createObjectNode() : body);
                builder.header("Content-Type", "application/json");
                builder.POST(HttpRequest.BodyPublishers.ofByteArray(bytes));
            } else {
                builder.GET();
            }
            HttpResponse<byte[]> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            byte[] payload = response.body() == null ? new byte[0] : response.body();
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String code = "PEER_HTTP_" + response.statusCode();
                String message = "对端返回 HTTP " + response.statusCode();
                try {
                    JsonNode error = Crypto.JSON.readTree(payload);
                    if (error.hasNonNull("code")) code = error.get("code").asText(code);
                    else if (error.hasNonNull("error")) code = error.get("error").asText(code);
                    if (error.hasNonNull("message")) message = error.get("message").asText(message);
                } catch (Exception ignored) { /* non-JSON error page */ }
                int status = switch (response.statusCode()) {
                    case 400 -> 400;
                    case 401 -> 401;
                    case 403 -> 403;
                    case 404 -> 404;
                    case 409 -> 409;
                    default -> 502;
                };
                throw new AgentException(status, code, message);
            }
            if (responseType == Void.class) return null;
            return Crypto.JSON.readValue(payload, responseType);
        } catch (AgentException ex) {
            throw ex;
        } catch (Exception ex) {
            String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            throw AgentException.upstream("对端节点通信失败: " + detail);
        }
    }

    private static HttpClient newClient(X509Certificate nodeCert, PrivateKey nodeKey, X509Certificate root) throws Exception {
        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        trustStore.load(null, null);
        trustStore.setCertificateEntry("pw-lan-root", root);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);

        javax.net.ssl.KeyManager[] keyManagers = null;
        if (nodeCert != null && nodeKey != null) {
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            keyStore.load(null, null);
            char[] password = "pw-lan-client".toCharArray();
            keyStore.setKeyEntry("node", nodeKey, password, new X509Certificate[]{nodeCert, root});
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(keyStore, password);
            keyManagers = kmf.getKeyManagers();
        }
        SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(keyManagers, tmf.getTrustManagers(), new SecureRandom());
        return HttpClient.newBuilder()
                .sslContext(context)
                .connectTimeout(CONNECT_TIMEOUT)
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }
}
