package com.productwarehouse.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Strongly typed application settings (prefix {@code app}).
 * Every value can be overridden through environment variables in application.yml.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** Seed demo users / shops / products on first start only. Disable in production. */
    private boolean seedDemo = true;

    /**
     * Test-only legacy six-account fixture. Off by default so single-machine installs
     * start with only the protected admin account; application-test.yml enables it.
     */
    private boolean seedDemoTeam = false;

    private Security security = new Security();
    private Platform platform = new Platform();
    private Publish publish = new Publish();
    private Media media = new Media();
    private Ai ai = new Ai();
    private Hot hot = new Hot();
    private HotSearch hotSearch = new HotSearch();
    private Goods goods = new Goods();
    private WeChat wechat = new WeChat();
    private WechatCapture wechatCapture = new WechatCapture();
    private Network network = new Network();

    @Getter
    @Setter
    public static class Security {
        private String jwtSecret;
        private Duration tokenTtl = Duration.ofHours(8);
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    }

    @Getter
    @Setter
    public static class Platform {
        /** When false every adapter is treated as an unconnected official API. */
        private boolean mockEnabled = true;
    }

    @Getter
    @Setter
    public static class Publish {
        private boolean workerEnabled = true;
        private long pollIntervalMs = 2000;
        private long initialDelayMs = 5000;
        private int batchSize = 10;
        private int maxAttempts = 3;
        private long retryBackoffSeconds = 5;
        private int dailyLimitPerShop = 100;
    }

    @Getter
    @Setter
    public static class Media {
        /** Local directory for uploaded / AI-generated product media. */
        private String storageDir = "./data/uploads";
        private long maxImageBytes = 10L * 1024 * 1024;
        private long maxVideoBytes = 200L * 1024 * 1024;
    }

    @Getter
    @Setter
    public static class Ai {
        /**
         * When apiKey is blank the built-in DEMO provider is used (generated
         * SVG poster / bundled demo clip). Set apiKey to call an OpenAI-compatible
         * image generation endpoint for IMAGE requests.
         */
        private String apiKey = "";
        private String baseUrl = "https://api.openai.com/v1";
        private String imageModel = "gpt-image-1";
        private String imageSize = "1024x1024";
        private int timeoutSeconds = 90;
    }

    @Getter
    @Setter
    public static class Hot {
        /** Upper bound for reading one public official product page (link resolution). */
        private int timeoutSeconds = 8;
        /** Redirects are followed manually so every hop is re-checked against the allow-list. */
        private int maxRedirects = 3;
        /** Maximum official HTML document size accepted for parsing. */
        private int maxResponseBytes = 2 * 1024 * 1024;
        /**
         * Test-only escape hatch for a local fixture server. MUST stay false in
         * production: loopback, private and link-local destinations are refused.
         */
        private boolean allowPrivateHosts = false;
    }

    /**
     * Keyword lookup for product sourcing. Kuaishou uses its official open API;
     * Pinduoduo reads the public search page presented by its mobile storefront.
     * Any credentials or browser-session values stay in backend configuration.
     */
    @Getter
    @Setter
    public static class HotSearch {
        private int timeoutSeconds = 15;
        private long maxResponseBytes = 4L * 1024 * 1024;
        private int sessionTtlSeconds = 1800;
        private int maxSessions = 50;
        private int maxItemsPerSession = 200;
        private int maxSelectedItems = 30;
        private int defaultPageSize = 20;
        private int maxPageSize = 50;
        private Kuaishou kuaishou = new Kuaishou();
        private Pinduoduo pinduoduo = new Pinduoduo();
    }

    @Getter
    @Setter
    public static class Kuaishou {
        private String baseUrl = "https://openapi.kwaixiaodian.com";
        private String appKey = "";
        /** Signing key from the open-platform application, distinct from AppSecret. */
        private String signSecret = "";
        private String accessToken = "";
        private String signMethod = "MD5";
        /** Official plan type: 1 ordinary, 2 product-targeted, 4 store-targeted, 5 exclusive, etc. */
        private int planType = 1;
    }

    @Getter
    @Setter
    public static class Pinduoduo {
        /** Origin of the Pinduoduo mobile storefront whose search page is read. */
        private String baseUrl = "https://mobile.yangkeduo.com";
        /** Optional Cookie header for a browser session that has completed Pinduoduo login. */
        private String cookie = "";
        /** Browser identity used for the HTML request; overridable when the site is updated. */
        private String userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36";
    }

    /**
     * Local folder for promotional material downloaded from official product pages.
     * Defaults relative to the backend working directory (backend/ in the dev scripts).
     */
    @Getter
    @Setter
    public static class Goods {
        private String storageDir = "../Goods";
        /** Whether resolving a product link also downloads its public media into storageDir. */
        private boolean downloadEnabled = true;
        private int timeoutSeconds = 45;
        private int maxRedirects = 3;
        private long maxImageBytes = 30L * 1024 * 1024;
        private long maxVideoBytes = 300L * 1024 * 1024;
        /** Maximum files being transferred concurrently across all Goods downloads. */
        private int maxConcurrentDownloads = 4;
        /** Fair per-host cap inside the global download pool (hosts are derived from the original URL). */
        private int maxConcurrentPerHost = 2;
        /** Test-only escape hatch; never enable on an internet-facing deployment. */
        private boolean allowPrivateHosts = false;
    }

    /**
     * WeChat Shop stable access-token integration. Credentials are entered per shop
     * and encrypted at rest; no AppSecret is stored in application configuration.
     */
    @Getter
    @Setter
    public static class WeChat {
        /** Official API origin for product / image calls (override only for a trusted gateway or tests). */
        private String apiBaseUrl = "https://api.weixin.qq.com";
        /** Official getStableAccessToken endpoint (override only for a trusted gateway or test). */
        private String stableTokenUrl = "https://api.weixin.qq.com/cgi-bin/stable_token";
        private int timeoutSeconds = 10;
        /**
         * Master key used to derive the AES-256-GCM key protecting AppSecret and
         * access_token at rest. MUST be replaced with a strong random value in production.
         */
        private String credentialKey = "dev-only-change-me-wechat-credential-key-0123456789";
        /**
         * ASYNC commits the warehouse edit first, writes a durable outbox row and lets the
         * worker talk to WeChat. SYNC keeps the v0.12 request-side behaviour for callers
         * that explicitly need immediate remote confirmation (and contract tests).
         */
        private String syncMode = "ASYNC";
        private boolean syncWorkerEnabled = true;
        private long syncPollIntervalMs = 1000;
        private long syncInitialDelayMs = 1500;
        private int syncBatchSize = 5;
        private int syncMaxAttempts = 5;
        private long syncRetryBackoffSeconds = 10;
        private long syncLeaseSeconds = 900;
    }

    /**
     * Optional Windows desktop capture: reads the visible UI Automation text of
     * an already-open WeChat mini-program window on the same machine as this
     * backend. Disabled by default; it is not a LAN/remote-device capability.
     */
    @Getter
    @Setter
    public static class WechatCapture {
        private boolean enabled = false;
        private String powershellPath = "powershell.exe";
        /** Optional explicit helper path; blank lets the service look in the project/install dirs. */
        private String scriptPath = "";
        private String windowTitle = "快手短视频";
        private String processName = "WeChatAppEx";
        private int timeoutSeconds = 20;
        private int maxTextNodes = 5000;
        /** Optional explicit WeChat WebView Cache_Data parent; blank auto-detects xwechat profiles. */
        private String webviewCacheRoot = "";
    }

    /**
     * LAN mode (PW-LAN). Disabled by default: the classic single-node login and
     * demo accounts stay untouched. When enabled, accounts live in the local
     * auth-agent and this backend only keeps a local projection for JWT/DataScope.
     */
    @Getter
    @Setter
    public static class Network {
        private boolean enabled = false;
        private String agentUrl = "http://127.0.0.1:18444";
        private String agentToken = "";
        private int timeoutSeconds = 20;
        /** Minimum gap between passive directory syncs triggered by read/login endpoints. */
        private long refreshThrottleMs = 5000;
        private Duration tokenTtl = Duration.ofMinutes(30);
        /** Upper bound for a single cross-device product transfer (after building the manifest). */
        private long maxTransferBytes = 25L * 1024 * 1024;
        private String defaultPassword = "";
    }

}
