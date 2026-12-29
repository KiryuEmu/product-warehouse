package com.productwarehouse.platform.wechat.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contracts for live WeChat Shop account data. Everything here is read from the
 * merchant's own account with its stable access token; it is not a bundled category table.
 */
public final class WeChatCatalogDtos {

    private WeChatCatalogDtos() {
    }

    public record ShopOption(Long id, String name, String platformShopId, String status,
                             boolean active, boolean configured) {
    }

    public record CategoryOption(String id, String name, String parentId, Integer level,
                                 String path, boolean leaf) {
    }

    public record Option(String id, String name, String detail) {
    }

    public record CatalogResponse(Long shopId, String shopName, boolean configured,
                                  List<CategoryOption> categories, List<Option> freightTemplates,
                                  List<Option> addresses, List<String> afterSalesContents,
                                  List<String> warnings, Instant fetchedAt) {
    }

    /**
     * A normalized condition. field: key/value/title; operator: contains/not_contains/regex.
     * An attribute is required when any group in {@code requiredWhen} is true, and each
     * group is true when all its conditions match (the official OR-of-AND rule).
     */
    public record Condition(String field, String operator, List<String> keywords) {
    }

    public record AttributeRule(String name, String type, String rawType, String hint,
                                boolean appendAllowed, List<String> options, boolean required,
                                List<List<Condition>> requiredWhen) {
    }

    public record ExtraServiceRule(String name, String type, List<String> options) {
    }

    public record CategoryRuleRequest(String categoryId, String brandId) {
    }

    public record CategoryRuleResponse(Long shopId, String categoryId, String categoryName,
                                       List<AttributeRule> productAttributes,
                                       List<AttributeRule> saleAttributes,
                                       List<ExtraServiceRule> extraServices,
                                       List<String> warnings) {
    }
}
