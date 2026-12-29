package com.productwarehouse.media.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotSearchCollectRequest;
import com.productwarehouse.media.dto.HotSearchItem;
import com.productwarehouse.media.dto.HotSearchPlatform;
import com.productwarehouse.media.dto.HotSearchProviderStatus;
import com.productwarehouse.media.dto.HotSearchRequest;
import com.productwarehouse.media.dto.HotSearchResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns short-lived keyword-search sessions. Provider IDs are untrusted until
 * they are matched against an item recorded by this server for the same user
 * search session; clients cannot submit arbitrary URLs to the downloader.
 */
@Service
public class ProductKeywordSearchService {

    private final AppProperties properties;
    private final KuaishouProductSearchClient kuaishou;
    private final PinduoduoProductSearchClient pinduoduo;
    private final GoodsMediaService goodsMediaService;
    private final Map<String, SearchSession> sessions = new ConcurrentHashMap<>();

    public ProductKeywordSearchService(
            AppProperties properties,
            KuaishouProductSearchClient kuaishou,
            PinduoduoProductSearchClient pinduoduo,
            GoodsMediaService goodsMediaService) {
        this.properties = properties;
        this.kuaishou = kuaishou;
        this.pinduoduo = pinduoduo;
        this.goodsMediaService = goodsMediaService;
    }

    public HotSearchResponse search(HotSearchRequest request) {
        HotSearchPlatform platform = requirePlatform(request.platform());
        String keyword = request.keyword() == null ? "" : request.keyword().trim();
        if (keyword.isEmpty()) {
            throw BusinessException.badRequest("请输入搜索关键词");
        }
        AppProperties.HotSearch settings = properties.getHotSearch();
        int pageSize = request.pageSize() == null
                ? Math.max(1, settings.getDefaultPageSize()) : request.pageSize();
        if (pageSize < 1 || pageSize > Math.max(1, settings.getMaxPageSize())) {
            throw BusinessException.badRequest("每页数量应为 1 到 " + Math.max(1, settings.getMaxPageSize()) + " 之间的整数");
        }
        String searchId = trim(request.searchId());
        String pageToken = trim(request.pageToken());
        if (searchId.isEmpty() && pageToken.isEmpty()) {
            return newSearch(platform, keyword, pageSize);
        }
        if (searchId.isEmpty() || pageToken.isEmpty()) {
            throw BusinessException.badRequest("搜索会话参数不完整，请重新搜索");
        }

        SearchSession session = sessions.get(searchId);
        if (session == null) {
            throw sessionExpired();
        }
        synchronized (session) {
            if (isExpired(session)) {
                sessions.remove(searchId, session);
                throw sessionExpired();
            }
            if (session.platform != platform) {
                throw BusinessException.badRequest("搜索平台与本次搜索会话不一致，请重新搜索");
            }
            if (!session.keyword.equals(keyword)) {
                throw BusinessException.badRequest("搜索关键词已变化，请重新搜索");
            }
            if (!session.hasMore || session.nextPageToken == null || !session.nextPageToken.equals(pageToken)) {
                throw BusinessException.badRequest("分页标识已失效，请重新搜索");
            }
            HotSearchPage page = callProvider(platform, keyword, pageToken, pageSize);
            session.lastAccessedAt = Instant.now();
            int added = 0;
            int capacity = Math.max(1, settings.getMaxItemsPerSession());
            List<HotSearchItem> returned = new ArrayList<>();
            for (HotSearchItem item : page.items()) {
                HotSearchItem existing = session.items.get(item.externalId());
                if (existing != null) {
                    returned.add(existing);
                    continue;
                }
                if (session.items.size() >= capacity) {
                    continue;
                }
                session.items.put(item.externalId(), item);
                returned.add(item);
                added++;
            }
            if (page.total() != null) {
                session.total = page.total();
            }
            if (added == 0 && page.hasMore() && page.nextPageToken() != null
                    && !page.nextPageToken().equals(pageToken)) {
                // A cursor that returns only duplicate or filtered rows should not trap the UI in a loop.
                session.nextPageToken = page.nextPageToken();
                session.hasMore = true;
                return response(session, returned, List.of("本页未返回新的有效商品，可继续加载下一页。"));
            }
            List<String> warnings = new ArrayList<>();
            boolean more = page.hasMore() && page.nextPageToken() != null && !returned.isEmpty();
            if (more && session.items.size() >= capacity) {
                more = false;
                warnings.add("本次搜索会话最多保留 " + capacity + " 件商品，请缩小关键词范围或重新搜索。");
            }
            session.hasMore = more;
            session.nextPageToken = more ? page.nextPageToken() : null;
            return response(session, returned, warnings);
        }
    }

    public List<HotSearchItem> collect(HotSearchCollectRequest request) {
        HotSearchPlatform platform = requirePlatform(request.platform());
        String searchId = trim(request.searchId());
        SearchSession session = searchId.isEmpty() ? null : sessions.get(searchId);
        if (session == null) {
            throw sessionExpired();
        }
        synchronized (session) {
            if (isExpired(session)) {
                sessions.remove(searchId, session);
                throw sessionExpired();
            }
            if (session.platform != platform) {
                throw BusinessException.badRequest("平台与本次搜索会话不一致，请重新搜索");
            }
            Set<String> uniqueIds = new LinkedHashSet<>();
            for (String id : request.externalIds()) {
                String value = trim(id);
                if (value.isEmpty()) {
                    throw BusinessException.badRequest("商品标识不能为空");
                }
                uniqueIds.add(value);
            }
            int maxSelected = Math.max(1, Math.min(30, properties.getHotSearch().getMaxSelectedItems()));
            if (uniqueIds.isEmpty()) {
                throw BusinessException.badRequest("请至少选择一件商品");
            }
            if (uniqueIds.size() > maxSelected) {
                throw BusinessException.badRequest("一次最多采集 " + maxSelected + " 件商品");
            }
            // Validate the whole selection before downloading the first item.
            for (String externalId : uniqueIds) {
                if (!session.items.containsKey(externalId)) {
                    throw BusinessException.badRequest(
                            "所选商品已不在本次搜索结果中，请重新搜索后再采集：" + SearchJson.clip(externalId, 48));
                }
            }

            List<HotSearchItem> results = new ArrayList<>();
            boolean enabled = properties.getGoods().isDownloadEnabled();
            for (String externalId : uniqueIds) {
                HotSearchItem item = session.items.get(externalId);
                if (!item.assets().isEmpty()) {
                    results.add(item);
                    continue;
                }
                HotSearchItem updated;
                if (!enabled) {
                    updated = item.withDownloadWarning(
                            "当前服务已关闭素材下载，未生成 Goods 文件夹；已保留平台图片地址并可在表单中按需补充。");
                } else {
                    try {
                        HotLinkProduct candidate = asLinkCandidate(item);
                        HotLinkProduct downloaded = goodsMediaService.download(candidate);
                        updated = item.withGoods(
                                downloaded.goodsFolder(), downloaded.assets(), downloaded.downloadWarnings());
                    } catch (RuntimeException ex) {
                        String message = ex.getMessage() == null ? "未知错误" : SearchJson.clip(ex.getMessage(), 200);
                        updated = item.withDownloadWarning("素材保存失败：" + message);
                    }
                }
                session.items.put(externalId, updated);
                results.add(updated);
            }
            session.lastAccessedAt = Instant.now();
            return List.copyOf(results);
        }
    }

    private HotSearchResponse newSearch(HotSearchPlatform platform, String keyword, int pageSize) {
        purgeExpired();
        AppProperties.HotSearch settings = properties.getHotSearch();
        int maxSessions = Math.max(1, settings.getMaxSessions());
        while (sessions.size() >= maxSessions) {
            SearchSession oldest = sessions.values().stream()
                    .min(Comparator.comparingLong((SearchSession s) -> s.lastAccessedAt.toEpochMilli()))
                    .orElse(null);
            if (oldest == null || !sessions.remove(oldest.id, oldest)) {
                break;
            }
        }
        HotSearchPage page = callProvider(platform, keyword, null, pageSize);
        SearchSession session = new SearchSession(UUID.randomUUID().toString(), platform, keyword);
        int capacity = Math.max(1, settings.getMaxItemsPerSession());
        List<HotSearchItem> returned = new ArrayList<>();
        for (HotSearchItem item : page.items()) {
            if (!session.items.containsKey(item.externalId()) && session.items.size() < capacity) {
                session.items.put(item.externalId(), item);
                returned.add(item);
            }
        }
        session.total = page.total();
        List<String> warnings = new ArrayList<>();
        if (platform == HotSearchPlatform.PINDUODUO) {
            warnings.add("拼多多结果读取自其移动网页版首屏，不提供开放平台的佣金率、店铺名和额外图集；"
                    + "网页未返回的字段不会推断补齐，动态加载更多暂不可用。");
        }
        boolean more = page.hasMore() && page.nextPageToken() != null && !returned.isEmpty()
                && session.items.size() < capacity;
        if (page.hasMore() && session.items.size() >= capacity) {
            warnings.add("本次搜索会话最多保留 " + capacity + " 件商品，请缩小关键词范围后重新搜索。");
        }
        if (!returned.isEmpty() && page.items().isEmpty()) {
            // Defensive: providers should never report more when no valid row was returned.
            more = false;
        }
        session.hasMore = more;
        session.nextPageToken = more ? page.nextPageToken() : null;
        sessions.put(session.id, session);
        return response(session, returned, warnings);
    }

    private HotSearchPage callProvider(HotSearchPlatform platform, String keyword, String token, int pageSize) {
        return platform == HotSearchPlatform.KUAISHOU
                ? kuaishou.search(keyword, token, pageSize)
                : pinduoduo.search(keyword, token, pageSize);
    }

    private HotSearchResponse response(SearchSession session, List<HotSearchItem> items, List<String> warnings) {
        return new HotSearchResponse(
                session.id, session.platform.name(), session.keyword, List.copyOf(items),
                session.hasMore ? session.nextPageToken : null, session.hasMore,
                session.total, List.copyOf(warnings), Instant.now());
    }

    private HotLinkProduct asLinkCandidate(HotSearchItem item) {
        // Pinduoduo is a media-only search source and has no publishing platform yet.
        PlatformType publishPlatform = "KUAISHOU".equals(item.platform()) ? PlatformType.KUAISHOU : null;
        return new HotLinkProduct(
                publishPlatform, item.platformLabel(), item.provider(), item.dataSource(), goodsFolderIdentity(item),
                item.externalId(), item.title(), item.listingTitle(), item.shopName(), item.brand(),
                item.categoryName(), item.description(), item.price(), item.mainImageUrl(),
                item.detailImages(), item.videoUrls(), item.attributes(), item.warnings(), item.resolvedAt(),
                null, List.of(), List.of());
    }

    /**
     * The displayed source is now the storefront homepage, which is shared by all
     * leads. Keep the previous per-product identity exclusively for the Goods
     * folder hash so distinct products never collide and previously collected
     * leads retain their folders. This identity is never returned to clients.
     */
    private static String goodsFolderIdentity(HotSearchItem item) {
        String id = URLEncoder.encode(item.externalId(), StandardCharsets.UTF_8);
        return "KUAISHOU".equals(item.platform())
                ? "https://www.kwaixiaodian.com/zone/goods/detail?goodsId=" + id
                : "https://mobile.yangkeduo.com/goods.html?goods_id=" + id;
    }

    /**
     * Credential-free readiness for the configured search sources. This performs no
     * network call and never returns a credential, session cookie, signature or authorization value.
     */
    public List<HotSearchProviderStatus> providerStatuses() {
        AppProperties.Kuaishou kuaishouConfig = properties.getHotSearch().getKuaishou();
        List<String> missingKuaishou = new ArrayList<>();
        if (isBlank(kuaishouConfig.getAppKey())) missingKuaishou.add("APP_KUAISHOU_APP_KEY");
        if (isBlank(kuaishouConfig.getSignSecret())) missingKuaishou.add("APP_KUAISHOU_SIGN_SECRET");
        if (isBlank(kuaishouConfig.getAccessToken())) missingKuaishou.add("APP_KUAISHOU_ACCESS_TOKEN");
        AppProperties.Pinduoduo pinduoduoConfig = properties.getHotSearch().getPinduoduo();
        List<String> missingPinduoduo = new ArrayList<>();
        if (isBlank(pinduoduoConfig.getCookie())) missingPinduoduo.add("APP_PINDUODUO_H5_COOKIE");
        HotSearchPlatform ks = HotSearchPlatform.KUAISHOU;
        HotSearchPlatform pdd = HotSearchPlatform.PINDUODUO;
        return List.of(
                new HotSearchProviderStatus(ks.name(), ks.label(), "快手小店开放平台",
                        missingKuaishou.isEmpty(), true, List.copyOf(missingKuaishou), kuaishouConfig.getBaseUrl(),
                        OfficialMallCatalog.storefrontHome(ks)),
                new HotSearchProviderStatus(pdd.name(), pdd.label(), "拼多多移动网页版",
                        missingPinduoduo.isEmpty(), false, List.copyOf(missingPinduoduo), pinduoduoConfig.getBaseUrl(),
                        OfficialMallCatalog.storefrontHome(pdd)));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private boolean isExpired(SearchSession session) {
        long ttl = Math.max(60, properties.getHotSearch().getSessionTtlSeconds());
        return Instant.now().isAfter(session.lastAccessedAt.plusSeconds(ttl));
    }

    private void purgeExpired() {
        sessions.entrySet().removeIf(entry -> isExpired(entry.getValue()));
    }

    private static HotSearchPlatform requirePlatform(String raw) {
        HotSearchPlatform platform = HotSearchPlatform.parse(raw);
        if (platform == null) {
            throw BusinessException.badRequest("仅支持快手小店（KUAISHOU）或拼多多（PINDUODUO）关键词查找");
        }
        return platform;
    }

    private static BusinessException sessionExpired() {
        return new BusinessException(HttpStatus.GONE, "搜索会话已过期或不存在，请重新搜索");
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class SearchSession {
        private final String id;
        private final HotSearchPlatform platform;
        private final String keyword;
        private final Instant createdAt = Instant.now();
        private Instant lastAccessedAt = createdAt;
        private final Map<String, HotSearchItem> items = new LinkedHashMap<>();
        private String nextPageToken;
        private boolean hasMore;
        private Long total;

        private SearchSession(String id, HotSearchPlatform platform, String keyword) {
            this.id = id;
            this.platform = platform;
            this.keyword = keyword;
        }
    }
}
