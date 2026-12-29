package com.productwarehouse.media.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotPortal;
import com.productwarehouse.media.dto.HotLinkRequest;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves a pasted official product link (or share text containing one) into
 * fields readable from the public product page. The resolver is deliberately
 * narrow: official domains only, every redirect re-validated, private network
 * destinations refused, and bounded time / document size.
 */
@Service
public class HotProductLinkService {

    private static final Pattern EMBEDDED_URL = Pattern.compile("https?://[^\\s<>\"'，。；、）]+",
            Pattern.CASE_INSENSITIVE);
    private static final String TRAILING = ".,;:!?)]}'\"";
    private static final int MAX_URL_LENGTH = 2000;
    private static final int MAX_INPUT_LENGTH = 4000;

    private final AppProperties properties;
    private final OfficialProductParser parser;
    private GoodsMediaService goodsMediaService;
    private PinduoduoProductSearchClient pinduoduoSearchClient;
    private final HttpClient httpClient;

    @Autowired
    public HotProductLinkService(AppProperties properties, OfficialProductParser parser,
                                 GoodsMediaService goodsMediaService,
                                 PinduoduoProductSearchClient pinduoduoSearchClient) {
        this(properties, parser);
        this.goodsMediaService = goodsMediaService;
        this.pinduoduoSearchClient = pinduoduoSearchClient;
    }

    public HotProductLinkService(AppProperties properties, OfficialProductParser parser,
                                 GoodsMediaService goodsMediaService) {
        this(properties, parser);
        this.goodsMediaService = goodsMediaService;
    }

    /** Parser-only constructor used by focused tests that do not download media. */
    public HotProductLinkService(AppProperties properties, OfficialProductParser parser) {
        this.properties = properties;
        this.parser = parser;
        this.goodsMediaService = null;
        this.pinduoduoSearchClient = null;
        int timeout = Math.max(1, properties.getHot().getTimeoutSeconds());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeout))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public List<HotPortal> portals() {
        return OfficialMallCatalog.sites().stream()
                .map(site -> new HotPortal(
                        site.platform(),
                        OfficialProductParser.platformLabel(site.platform()),
                        site.title(),
                        site.homeUrl(),
                        site.description()))
                .toList();
    }

    public HotLinkProduct resolveLink(HotLinkRequest request) {
        String rawInput = request == null ? null : request.url();
        if (rawInput == null || rawInput.isBlank()) {
            throw BusinessException.badRequest("请粘贴官方商品链接");
        }
        if (rawInput.length() > MAX_INPUT_LENGTH) {
            throw BusinessException.badRequest("粘贴内容不能超过 " + MAX_INPUT_LENGTH + " 个字符");
        }
        String extracted = extractUrl(rawInput);
        if (extracted == null) {
            throw BusinessException.badRequest("未找到网页链接。请粘贴官方商品页地址或包含链接的商品分享文案。");
        }
        if (extracted.length() > MAX_URL_LENGTH) {
            throw BusinessException.badRequest("商品链接过长，请粘贴商品详情页地址而不是整段页面内容。");
        }

        URI current;
        try {
            current = new URI(extracted);
        } catch (Exception ex) {
            throw BusinessException.badRequest("商品链接格式不正确，请重新复制官方商品页地址。");
        }
        if (pinduoduoSearchClient != null && PinduoduoProductSearchClient.isPinduoduoHost(current.getHost())) {
            HotLinkProduct product = pinduoduoSearchClient.resolveProductLink(extracted);
            if (properties.getGoods().isDownloadEnabled() && goodsMediaService != null) {
                return goodsMediaService.download(product);
            }
            return product;
        }
        OfficialMallCatalog.MallSite site = validateTarget(current, null);
        int redirects = 0;
        int maxRedirects = Math.max(0, properties.getHot().getMaxRedirects());

        while (true) {
            HttpResponse<InputStream> response;
            try {
                HttpRequest httpRequest = HttpRequest.newBuilder(current)
                        .GET()
                        .timeout(Duration.ofSeconds(Math.max(1, properties.getHot().getTimeoutSeconds())))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                                + "(KHTML, like Gecko) Chrome/131.0 Safari/537.36")
                        .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
                        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.5")
                        .build();
                response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
            } catch (HttpTimeoutException ex) {
                throw new BusinessException(HttpStatus.GATEWAY_TIMEOUT, "读取官方商城页面超时，请稍后重试。");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "读取官方商城页面被中断，请稍后重试。");
            } catch (IOException | IllegalArgumentException ex) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "无法访问官方商城页面，请检查网络或稍后重试。");
            }

            int status = response.statusCode();
            if (isRedirect(status)) {
                closeQuietly(response.body());
                Optional<String> location = response.headers().firstValue("Location");
                if (location.isEmpty() || location.get().isBlank()) {
                    throw new BusinessException(HttpStatus.BAD_GATEWAY, "官方商城页面返回了无法跟随的重定向。");
                }
                if (redirects >= maxRedirects) {
                    throw new BusinessException(HttpStatus.BAD_GATEWAY, "官方链接重定向次数过多，请粘贴最终商品详情页地址。");
                }
                URI next;
                try {
                    next = current.resolve(location.get().trim());
                } catch (Exception ex) {
                    throw new BusinessException(HttpStatus.BAD_GATEWAY, "官方商城返回了无效的重定向地址。");
                }
                OfficialMallCatalog.MallSite redirected = validateTarget(next, site.platform());
                current = next;
                site = redirected;
                redirects++;
                continue;
            }

            try (InputStream body = response.body()) {
                if (status < 200 || status >= 300) {
                    HttpStatus mapped = status == 404 || status == 410
                            ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.BAD_GATEWAY;
                    throw new BusinessException(mapped,
                            "官方商城页面无法访问（HTTP " + status + "）。请确认链接能在浏览器中直接打开该商品。");
                }
                Optional<String> contentTypeHeader = response.headers().firstValue("Content-Type");
                String contentType = contentTypeHeader.orElse("").toLowerCase(Locale.ROOT);
                if (!contentType.isBlank() && !contentType.contains("text/html")
                        && !contentType.contains("application/xhtml+xml")) {
                    throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "该链接返回的不是官方商品网页，无法解析。请复制商品详情页的网址。");
                }
                long maxBytes = Math.max(1, properties.getHot().getMaxResponseBytes());
                Optional<Long> declaredLength = response.headers().firstValue("Content-Length")
                        .flatMap(HotProductLinkService::parseLong);
                if (declaredLength.isPresent() && declaredLength.get() > maxBytes) {
                    throw pageTooLarge();
                }
                byte[] bytes = body.readNBytes((int) Math.min(Integer.MAX_VALUE - 8L, maxBytes + 1));
                if (bytes.length > maxBytes) {
                    throw pageTooLarge();
                }
                if (bytes.length == 0) {
                    throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "官方页面内容为空，无法读取商品信息。");
                }
                Charset charset = charsetOf(contentType);
                String html = new String(bytes, charset);
                HotLinkProduct product = parser.parse(site.platform(), current, html);
                if (properties.getGoods().isDownloadEnabled() && goodsMediaService != null) {
                    return goodsMediaService.download(product);
                }
                return product;
            } catch (IOException ex) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "读取官方商城页面内容失败，请稍后重试。");
            }
        }
    }

    /** Pulls the embedded product URL out of a pasted link or a longer share text. */
    /**
     * Extracts the first public web address from pasted text. Public so other
     * import modules can share the exact punctuation handling without copying.
     */
    public static String extractUrl(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) {
            return null;
        }
        Matcher matcher = EMBEDDED_URL.matcher(text);
        if (matcher.find()) {
            return stripTrailing(matcher.group());
        }
        // Accept a pasted scheme-less official address such as store.weixin.qq.com/shop/a/...
        String firstToken = text.split("\\s+")[0];
        try {
            URI candidate = new URI("https://" + firstToken);
            if (candidate.getHost() != null && (OfficialMallCatalog.findByHost(candidate.getHost()).isPresent()
                    || PinduoduoProductSearchClient.isPinduoduoHost(candidate.getHost()))) {
                return stripTrailing("https://" + firstToken);
            }
        } catch (Exception ignored) {
            // Fall through to the friendly error.
        }
        return null;
    }

    private static String stripTrailing(String value) {
        int end = value.length();
        while (end > 0 && TRAILING.indexOf(value.charAt(end - 1)) >= 0) {
            end--;
        }
        return value.substring(0, end);
    }

    /**
     * Validates scheme, authority, port, official domain and every resolved IP.
     * @param expectedPlatform null for the first hop; redirects must stay on the same platform
     */
    OfficialMallCatalog.MallSite validateTarget(URI uri, PlatformType expectedPlatform) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw BusinessException.badRequest("仅支持 http/https 官方商品链接。");
        }
        if (uri.getRawUserInfo() != null || uri.getRawAuthority() == null || uri.getHost() == null
                || uri.getHost().isBlank()) {
            throw BusinessException.badRequest("商品链接格式不正确，请重新复制官方商品页地址。");
        }
        boolean testMode = properties.getHot().isAllowPrivateHosts();
        int port = uri.getPort();
        if (!testMode && port != -1 && port != 80 && port != 443) {
            throw BusinessException.badRequest("仅支持标准端口的官方商品链接。");
        }
        if (uri.getRawAuthority().contains("@")) {
            throw BusinessException.badRequest("商品链接不能包含登录信息，请粘贴普通商品页地址。");
        }
        Optional<OfficialMallCatalog.MallSite> found = OfficialMallCatalog.findByHost(uri.getHost());
        if (found.isEmpty()) {
            throw BusinessException.badRequest("仅支持抖音商城、微信小店、快手小店、拼多多的官方商品网页链接，当前域名不在官方范围内。");
        }
        OfficialMallCatalog.MallSite site = found.get();
        if (expectedPlatform != null && site.platform() != expectedPlatform) {
            throw BusinessException.badRequest("官方链接重定向到了其他平台，已停止解析。");
        }
        if (!testMode) {
            try {
                InetAddress[] addresses = InetAddress.getAllByName(uri.getHost());
                if (addresses.length == 0) {
                    throw new IOException("No address");
                }
                for (InetAddress address : addresses) {
                    if (isInternalAddress(address)) {
                        throw BusinessException.badRequest("商品链接指向内网或保留地址，已拒绝访问。");
                    }
                }
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "无法解析官方商城域名，请检查网络或稍后重试。");
            }
        }
        return site;
    }

    /** Refuses loopback, private, link-local, CGNAT, multicast and reserved destinations. */
    static boolean isInternalAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        int first = raw[0] & 0xff;
        if (raw.length == 4) {
            int second = raw[1] & 0xff;
            int third = raw[2] & 0xff;
            return first == 0 || first == 10 || first == 127
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 169 && second == 254)
                    || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && second == 168)
                    || (first == 192 && second == 0 && (third == 0 || third == 2))
                    || (first == 198 && (second == 18 || second == 19 || second == 51))
                    || (first == 203 && second == 0 && third == 113)
                    || first >= 224;
        }
        if (raw.length == 16) {
            int second = raw[1] & 0xff;
            // fc00::/7 unique local, fe80::/10 link-local, ff00::/8 multicast.
            if ((first & 0xfe) == 0xfc || (first == 0xfe && (second & 0xc0) == 0x80) || first == 0xff) {
                return true;
            }
            // IPv4-mapped (::ffff:a.b.c.d) or IPv4-compatible addresses.
            boolean prefixZero = true;
            for (int i = 0; i < 10; i++) {
                if (raw[i] != 0) {
                    prefixZero = false;
                    break;
                }
            }
            if (prefixZero && (raw[10] & 0xff) == 0xff && (raw[11] & 0xff) == 0xff) {
                try {
                    return isInternalAddress(InetAddress.getByAddress(new byte[]{
                            raw[12], raw[13], raw[14], raw[15]}));
                } catch (Exception ignored) {
                    return true;
                }
            }
            return first == 0; // unspecified / IPv4-compatible range
        }
        return true;
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static BusinessException pageTooLarge() {
        return new BusinessException(HttpStatus.PAYLOAD_TOO_LARGE, "官方页面内容过大，无法解析。请粘贴具体商品详情页链接。");
    }

    private static Optional<Long> parseLong(String value) {
        try {
            return Optional.of(Long.parseLong(value.trim()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static Charset charsetOf(String contentType) {
        Matcher matcher = Pattern.compile("charset=([^;\\s]+)", Pattern.CASE_INSENSITIVE).matcher(contentType);
        if (matcher.find()) {
            try {
                return Charset.forName(matcher.group(1).replace("\"", ""));
            } catch (Exception ignored) {
                // fall through to UTF-8
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
