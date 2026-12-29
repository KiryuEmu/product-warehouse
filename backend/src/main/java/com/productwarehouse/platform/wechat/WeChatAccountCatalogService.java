package com.productwarehouse.platform.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.AttributeRule;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CatalogResponse;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CategoryOption;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CategoryRuleRequest;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.CategoryRuleResponse;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.Condition;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.ExtraServiceRule;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.Option;
import com.productwarehouse.platform.wechat.dto.WeChatCatalogDtos.ShopOption;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.entity.ShopWeChatCredential;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the categories, publishing rules, freight templates, addresses and after-sales
 * copy from the merchant's own WeChat Shop account. Results are live snapshots; no
 * account-specific catalogue is copied into a local lookup table.
 */
@Service
@RequiredArgsConstructor
public class WeChatAccountCatalogService {

    private static final String CATEGORY_ALL = "/shop/ec/category/all";
    private static final String CATEGORY_RULE = "/shop/ec/category/getcategoryproductrule";
    private static final String FREIGHT_LIST = "/channels/ec/merchant/getfreighttemplatelist";
    private static final String FREIGHT_DETAIL = "/channels/ec/merchant/getfreighttemplatedetail";
    private static final String ADDRESS_LIST = "/channels/ec/merchant/address/list";
    private static final String ADDRESS_DETAIL = "/channels/ec/merchant/address/get";
    private static final String PRODUCT_LIST = "/channels/ec/product/list/get";
    private static final String PRODUCT_GET = "/channels/ec/product/get";
    private static final Set<Integer> TOKEN_ERRORS = Set.of(40001, 40014, 42001);
    private static final int AFTER_SALE_PRODUCT_PAGES = 2;
    private static final int AFTER_SALE_PAGE_SIZE = 30;

    private final ShopRepository shopRepository;
    private final ShopWeChatCredentialRepository credentialRepository;
    private final WeChatProductSyncService productSyncService;
    private final WeChatAccessTokenProvider tokenProvider;
    private final WeChatProductApiClient apiClient;
    private final DataScopeService dataScopeService;

    public List<ShopOption> listShops(UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Set<Long> configured = new LinkedHashSet<>();
        for (ShopWeChatCredential credential : credentialRepository.findAll()) {
            configured.add(credential.getShopId());
        }
        List<ShopOption> result = new ArrayList<>();
        for (Shop shop : shopRepository.findByPlatform(PlatformType.WECHAT)) {
            if (!scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())) {
                continue;
            }
            result.add(new ShopOption(shop.getId(), shop.getName(), shop.getPlatformShopId(),
                    shop.getStatus().name(), shop.getStatus() == ShopStatus.ACTIVE, configured.contains(shop.getId())));
        }
        return result;
    }

    public CatalogResponse catalog(Long shopId, UserPrincipal user) {
        Shop shop = requireConfiguredShop(shopId, user);
        List<String> warnings = new ArrayList<>();
        List<CategoryOption> categories = categoryOptions(shopId, warnings);
        List<Option> freight = new ArrayList<>();
        List<Option> addresses = new ArrayList<>();
        List<String> afterSales = new ArrayList<>();
        try {
            freight = freightTemplates(shopId, warnings);
        } catch (PlatformApiException ex) {
            warnings.add("运费模板读取失败：" + ex.getMessage());
        }
        try {
            addresses = addresses(shopId, warnings);
        } catch (PlatformApiException ex) {
            warnings.add("店铺地址读取失败：" + ex.getMessage());
        }
        try {
            afterSales = afterSalesContents(shopId, warnings);
        } catch (PlatformApiException ex) {
            warnings.add("账号已有售后内容读取失败：" + ex.getMessage());
        }
        return new CatalogResponse(shop.getId(), shop.getName(), true, categories, freight, addresses,
                afterSales, warnings, Instant.now());
    }

    public CategoryRuleResponse rule(Long shopId, CategoryRuleRequest request, UserPrincipal user) {
        Shop shop = requireConfiguredShop(shopId, user);
        if (request == null || !StringUtils.hasText(request.categoryId())) {
            throw BusinessException.badRequest("请选择叶类目后再读取填写要求");
        }
        String categoryId = request.categoryId().trim();
        if (!categoryId.matches("\\d+")) {
            throw BusinessException.badRequest("微信小店类目 ID 必须为数字");
        }
        LinkedHashMap<String, Object> payload = new LinkedHashMap<>();
        try {
            payload.put("cat_id", Long.parseLong(categoryId));
        } catch (NumberFormatException ex) {
            throw BusinessException.badRequest("微信小店类目 ID 超出范围");
        }
        payload.put("release_mode", 0);
        if (request.brandId() != null && request.brandId().trim().matches("\\d+")) {
            try {
                payload.put("brand_id", Long.parseLong(request.brandId().trim()));
            } catch (NumberFormatException ignored) {
                // The rule can still be read without brand-specific filtering.
            }
        }
        List<String> warnings = new ArrayList<>();
        JsonNode body = call(shopId, CATEGORY_RULE, payload, "读取类目填写规则");
        JsonNode info = object(body, "info");
        String name = text(info, "name");
        if (!StringUtils.hasText(name)) {
            name = text(body, "cat_name");
        }
        List<AttributeRule> productAttrs = attributeRules(body.path("product_attr_list"), warnings);
        List<AttributeRule> saleAttrs = attributeRules(body.path("sale_attr_list"), warnings);
        List<ExtraServiceRule> extras = extraServiceRules(body.path("extra_service_list"), warnings);
        if (body.has("new_attr_list") && body.path("new_attr_list").size() > 0) {
            warnings.add("官方返回了灰度属性 new_attr_list；当前仍使用 attrs（attr_key/attr_value）提交规则列表中的商品参数。");
        }
        return new CategoryRuleResponse(shop.getId(), categoryId, name, productAttrs, saleAttrs, extras, warnings);
    }

    private Shop requireConfiguredShop(Long shopId, UserPrincipal user) {
        Shop shop = shopRepository.findById(shopId)
                .orElseThrow(() -> BusinessException.notFound("店铺不存在或无权访问"));
        DataScope scope = dataScopeService.resolve(user);
        if (shop.getPlatform() != PlatformType.WECHAT || !scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())) {
            throw BusinessException.notFound("微信小店不存在或无权访问");
        }
        if (!productSyncService.hasCredential(shopId)) {
            throw BusinessException.badRequest("该微信小店尚未保存稳定版凭据，请先在店铺管理中配置凭据");
        }
        return shop;
    }

    private List<CategoryOption> categoryOptions(Long shopId, List<String> warnings) {
        JsonNode body = call(shopId, CATEGORY_ALL, Map.of(), "读取类目");
        // Prefer cats_v2 (current tree) and fall back to the legacy three-level tree.
        JsonNode groups = body.path("cats_v2");
        if (!groups.isArray() || groups.isEmpty()) {
            groups = body.path("cats");
        }
        LinkedHashMap<String, CategoryOption> byId = new LinkedHashMap<>();
        boolean currentTree = body.path("cats_v2").isArray() && !body.path("cats_v2").isEmpty();
        for (JsonNode group : groups) {
            JsonNode entries = group.path("cat_and_qua");
            if (!entries.isArray()) {
                continue;
            }
            Map<String, JsonNode> groupCats = new LinkedHashMap<>();
            for (JsonNode entry : entries) {
                JsonNode cat = entry.path("cat");
                String id = text(cat, "cat_id");
                if (StringUtils.hasText(id)) {
                    groupCats.putIfAbsent(id, cat);
                }
            }
            for (Map.Entry<String, JsonNode> entry : groupCats.entrySet()) {
                JsonNode cat = entry.getValue();
                String id = entry.getKey();
                String name = text(cat, "name");
                String parentId = text(cat, "f_cat_id");
                int level = cat.path("level").asInt(0);
                String path = buildPath(id, groupCats);
                boolean leaf = cat.has("leaf") ? cat.path("leaf").asBoolean(true)
                        : groupCats.values().stream().noneMatch(other -> id.equals(text(other, "f_cat_id")));
                CategoryOption option = new CategoryOption(id, name, parentId, level, path, leaf);
                CategoryOption existing = byId.get(id);
                // The same category can appear inside several qualification groups.
                if (existing == null || (option.path().length() > existing.path().length())) {
                    byId.put(id, option);
                }
            }
        }
        if (byId.isEmpty()) {
            warnings.add("账号有凭据，但微信返回的类目树为空，请确认该账号具备商品类目权限");
        }
        if (!currentTree && !byId.isEmpty()) {
            warnings.add("账号仅返回旧版三级类目树 cats；请保持三级类目结构。");
        }
        return new ArrayList<>(byId.values());
    }

    private static String buildPath(String id, Map<String, JsonNode> cats) {
        List<String> names = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String cursor = id;
        while (StringUtils.hasText(cursor) && seen.add(cursor)) {
            JsonNode cat = cats.get(cursor);
            if (cat == null) {
                break;
            }
            String name = text(cat, "name");
            if (StringUtils.hasText(name)) {
                names.add(0, name);
            }
            cursor = text(cat, "f_cat_id");
        }
        return String.join(" / ", names);
    }

    private List<Option> freightTemplates(Long shopId, List<String> warnings) {
        List<Option> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        JsonNode list = call(shopId, FREIGHT_LIST, Map.of("offset", 0, "limit", 100), "读取运费模板列表")
                .path("template_id_list");
        if (list.isArray()) {
            if (list.size() >= 100) {
                warnings.add("运费模板仅读取前 100 个，更多模板请在微信后台整理。");
            }
            for (JsonNode idNode : list) {
                String id = idNode.asText("").trim();
                if (!StringUtils.hasText(id) || !seen.add(id)) {
                    continue;
                }
                try {
                    JsonNode detail = call(shopId, FREIGHT_DETAIL, Map.of("template_id", id), "读取运费模板详情")
                            .path("freight_template");
                    String name = text(detail, "name");
                    result.add(new Option(id, StringUtils.hasText(name) ? name : "运费模板 " + id, ""));
                } catch (PlatformApiException ex) {
                    warnings.add("运费模板 " + id + " 详情读取失败：" + ex.getMessage());
                }
            }
        }
        return result;
    }

    private List<Option> addresses(Long shopId, List<String> warnings) {
        List<Option> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        JsonNode list = call(shopId, ADDRESS_LIST, Map.of("offset", 0, "limit", 100), "读取店铺地址列表")
                .path("address_id_list");
        if (list.isArray()) {
            if (list.size() >= 100) {
                warnings.add("店铺地址仅读取前 100 个，更多地址请在微信后台整理。");
            }
            for (JsonNode idNode : list) {
                String id = idNode.asText("").trim();
                if (!StringUtils.hasText(id) || !seen.add(id)) {
                    continue;
                }
                try {
                    JsonNode detail = call(shopId, ADDRESS_DETAIL, Map.of("address_id", id), "读取店铺地址详情")
                            .path("address_detail");
                    JsonNode contact = detail.path("address_info");
                    String contactName = text(contact, "user_name");
                    String region = String.join("", text(contact, "province_name"), text(contact, "city_name"),
                            text(contact, "county_name"), text(contact, "detail_info"));
                    String phone = text(contact, "tel_number");
                    String label = text(detail, "name");
                    if (!StringUtils.hasText(label)) {
                        label = StringUtils.hasText(contactName) ? contactName : "店铺地址 " + id;
                    }
                    StringBuilder description = new StringBuilder();
                    if (StringUtils.hasText(contactName)) {
                        description.append(contactName);
                    }
                    if (StringUtils.hasText(phone)) {
                        if (description.length() > 0) description.append(" · ");
                        description.append(phone);
                    }
                    if (StringUtils.hasText(region)) {
                        if (description.length() > 0) description.append(" · ");
                        description.append(region);
                    }
                    result.add(new Option(id, label, description.toString()));
                } catch (PlatformApiException ex) {
                    warnings.add("店铺地址 " + id + " 详情读取失败：" + ex.getMessage());
                }
            }
        }
        return result;
    }

    private List<String> afterSalesContents(Long shopId, List<String> warnings) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        String nextKey = "";
        int fetched = 0;
        boolean truncated = false;
        for (int page = 0; page < AFTER_SALE_PRODUCT_PAGES; page++) {
            LinkedHashMap<String, Object> listPayload = new LinkedHashMap<>();
            listPayload.put("page_size", AFTER_SALE_PAGE_SIZE);
            if (StringUtils.hasText(nextKey)) {
                listPayload.put("next_key", nextKey);
            }
            JsonNode list;
            try {
                list = call(shopId, PRODUCT_LIST, listPayload, "读取账号已有商品列表");
            } catch (PlatformApiException ex) {
                if (result.isEmpty()) {
                    throw ex;
                }
                warnings.add("账号商品列表后续分页读取失败：" + ex.getMessage());
                break;
            }
            JsonNode ids = list.path("product_ids");
            if (ids.isArray()) {
                for (JsonNode idNode : ids) {
                    String productId = idNode.asText("").trim();
                    if (!StringUtils.hasText(productId)) continue;
                    try {
                        JsonNode product = call(shopId, PRODUCT_GET,
                                Map.of("product_id", productId, "data_type", 2), "读取账号已有商品详情")
                                .path("product");
                        String desc = text(product, "aftersale_desc").trim();
                        if (StringUtils.hasText(desc)) {
                            result.add(desc);
                        }
                        fetched++;
                    } catch (PlatformApiException ex) {
                        warnings.add("商品 " + productId + " 的售后内容读取失败：" + ex.getMessage());
                    }
                }
            }
            nextKey = text(list, "next_key");
            if (!StringUtils.hasText(nextKey)) {
                break;
            }
            if (page == AFTER_SALE_PRODUCT_PAGES - 1) {
                truncated = true;
            }
        }
        if (truncated) {
            warnings.add("账号售后内容仅汇总最近 " + fetched + " 个已读取商品；更多历史内容可手工输入。");
        }
        return new ArrayList<>(result);
    }

    private List<AttributeRule> attributeRules(JsonNode list, List<String> warnings) {
        List<AttributeRule> result = new ArrayList<>();
        if (!list.isArray()) {
            return result;
        }
        for (JsonNode attr : list) {
            String name = text(attr, "name");
            if (!StringUtils.hasText(name)) {
                continue;
            }
            String rawType = text(attr, "type_v2");
            String type = normalizedType(rawType);
            List<String> options = splitOptions(attr.get("value"));
            boolean appendAllowed = attr.path("append_allowed").asBoolean(false);
            JsonNode requiredRule = object(attr, "required_rule");
            int ruleType = requiredRule.path("rule_type").asInt(2);
            boolean required = ruleType == 1;
            List<List<Condition>> requiredWhen = new ArrayList<>();
            if (ruleType == 3) {
                JsonNode ors = requiredRule.path("or_combinators");
                if (ors.isArray()) {
                    for (JsonNode or : ors) {
                        List<Condition> andConditions = new ArrayList<>();
                        JsonNode ands = or.path("and_combinators");
                        if (ands.isArray()) {
                            for (JsonNode and : ands) {
                                JsonNode conditions = and.path("text_conditions");
                                if (conditions.isArray()) {
                                    for (JsonNode c : conditions) {
                                        List<String> keywords = new ArrayList<>();
                                        JsonNode kw = c.path("keywords");
                                        if (kw.isArray()) {
                                            for (JsonNode k : kw) {
                                                String value = k.asText("").trim();
                                                if (StringUtils.hasText(value)) keywords.add(value);
                                            }
                                        } else if (StringUtils.hasText(kw.asText(""))) {
                                            keywords.add(kw.asText("").trim());
                                        }
                                        andConditions.add(new Condition(
                                                conditionField(c.path("check_field").asInt(0)),
                                                conditionOperator(c.path("oper_type").asInt(0)), keywords));
                                    }
                                }
                            }
                        }
                        if (!andConditions.isEmpty()) {
                            requiredWhen.add(andConditions);
                        }
                    }
                }
                if (requiredWhen.isEmpty()) {
                    warnings.add("属性「" + name + "」为条件必填，但官方未返回可解析的条件，已按选填展示。");
                }
            }
            result.add(new AttributeRule(name, type, rawType,
                    text(attr, "hint"), appendAllowed, options, required, requiredWhen));
        }
        return result;
    }

    private List<ExtraServiceRule> extraServiceRules(JsonNode list, List<String> warnings) {
        List<ExtraServiceRule> result = new ArrayList<>();
        if (!list.isArray()) return result;
        for (JsonNode extra : list) {
            String name = text(extra, "extra_service_name");
            if (!StringUtils.hasText(name)) continue;
            String type = text(extra, "extra_service_type");
            List<String> options = splitOptions(extra.get("extra_service_value"));
            if (options.isEmpty() && "select_one".equalsIgnoreCase(type)) {
                warnings.add("额外服务「" + name + "」没有返回可选项，已跳过。");
                continue;
            }
            result.add(new ExtraServiceRule(name, type, options));
        }
        return result;
    }

    private static List<String> splitOptions(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node == null || node.isNull()) return result;
        List<String> tokens = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) tokens.add(item.asText(""));
        } else {
            String text = node.asText("");
            tokens.addAll(Arrays.asList(text.split("[;；\\n]")));
        }
        for (String token : tokens) {
            String value = token.trim();
            if (StringUtils.hasText(value) && !result.contains(value)) result.add(value);
        }
        return result;
    }

    private static String normalizedType(String raw) {
        return switch (raw == null ? "" : raw) {
            case "select_one" -> "single_select";
            case "select_many" -> "multi_select";
            case "integer", "integer_unit" -> "integer";
            case "decimal4", "decimal4_unit" -> "decimal";
            default -> "text";
        };
    }

    private static String conditionField(int code) {
        return switch (code) {
            case 1 -> "key";
            case 2 -> "value";
            case 3 -> "title";
            default -> "unknown";
        };
    }

    private static String conditionOperator(int code) {
        return switch (code) {
            case 1 -> "contains";
            case 2 -> "not_contains";
            case 3 -> "regex";
            default -> "unknown";
        };
    }

    private JsonNode call(Long shopId, String path, Map<String, Object> payload, String action) {
        try {
            return withToken(shopId, token -> apiClient.postJson(token, path, payload), action);
        } catch (PlatformApiException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "读取微信小店账号资料失败（" + action + "）：" + ex.getMessage());
        }
    }

    private JsonNode withToken(Long shopId, TokenCall call, String action) {
        WeChatProductApiClient.ApiResponse response = call.send(tokenProvider.getAccessToken(shopId));
        if (!response.success() && TOKEN_ERRORS.contains(response.errCode())) {
            tokenProvider.forceRefresh(shopId);
            response = call.send(tokenProvider.getAccessToken(shopId));
        }
        if (!response.success()) {
            throw new PlatformApiException(action + "失败（errcode " + response.errCode() + "）："
                    + (StringUtils.hasText(response.errMsg()) ? response.errMsg() : "未知错误"));
        }
        return response.body() == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : response.body();
    }

    @FunctionalInterface
    private interface TokenCall {
        WeChatProductApiClient.ApiResponse send(String token);
    }

    private static JsonNode object(JsonNode parent, String field) {
        return parent != null && parent.has(field) && parent.get(field).isObject() ? parent.get(field) : com.fasterxml.jackson.databind.node.MissingNode.getInstance();
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return "";
        return node.get(field).asText("").trim();
    }
}
