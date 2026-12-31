package com.productwarehouse.network.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.common.util.UuidV7;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import com.productwarehouse.identity.api.UserSummaryResponse;
import com.productwarehouse.identity.service.DirectoryService;
import com.productwarehouse.identity.service.UserService;
import com.productwarehouse.media.service.MediaStorageService;
import com.productwarehouse.network.agent.AgentControlClient;
import com.productwarehouse.network.api.NetworkDtos.ImportResult;
import com.productwarehouse.network.api.NetworkDtos.InboxMemberView;
import com.productwarehouse.network.api.NetworkDtos.InboxProductView;
import com.productwarehouse.network.api.NetworkDtos.InboxShopView;
import com.productwarehouse.network.api.NetworkDtos.InboxView;
import com.productwarehouse.network.api.NetworkDtos.MemberTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.OutgoingView;
import com.productwarehouse.network.api.NetworkDtos.PackageImportResult;
import com.productwarehouse.network.api.NetworkDtos.RejectResult;
import com.productwarehouse.network.api.NetworkDtos.ShopTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.TransferRequest;
import com.productwarehouse.network.entity.NetworkAccount;
import com.productwarehouse.network.entity.NetworkAudit;
import com.productwarehouse.network.entity.NetworkImport;
import com.productwarehouse.network.entity.NetworkOutgoing;
import com.productwarehouse.network.entity.NetworkSharedMember;
import com.productwarehouse.network.entity.NetworkShopImport;
import com.productwarehouse.network.repository.NetworkAccountRepository;
import com.productwarehouse.network.repository.NetworkAuditRepository;
import com.productwarehouse.network.repository.NetworkImportRepository;
import com.productwarehouse.network.repository.NetworkOutgoingRepository;
import com.productwarehouse.network.repository.NetworkSharedMemberRepository;
import com.productwarehouse.network.repository.NetworkShopImportRepository;
import com.productwarehouse.product.dto.ProductDetailResponse;
import com.productwarehouse.product.dto.ProductRequest;
import com.productwarehouse.product.dto.ProductSkuRequest;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.product.service.ProductService;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.dto.ShopRequest;
import com.productwarehouse.shop.dto.ShopResponse;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.service.ShopService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cross-device product transfer built on the signed quarantine channel of pw-auth-agent.
 *
 * <p>Sending snapshots one version of each product and its local media. Receiving never
 * auto-overwrites local products: an operator must confirm an inbox package, then the
 * service imports each item as a fresh local DRAFT owned by that operator and acknowledges
 * the quarantine package. Duplicate deliveries are suppressed by (transferId, productUid).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NetworkTransferService {

    private static final String LOCAL_MEDIA_PREFIX = "/api/media/files/";
    private static final String HASH_PATTERN = "^[0-9a-f]{64}$";
    private static final Map<String, String> EXT_BY_TYPE = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/webp", "webp",
            "image/gif", "gif",
            "video/mp4", "mp4",
            "video/webm", "webm");
    private static final Map<String, String> TYPE_BY_EXT = Map.of(
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "webp", "image/webp",
            "gif", "image/gif",
            "mp4", "video/mp4",
            "webm", "video/webm");

    private final AppProperties properties;
    private final AgentControlClient agent;
    private final ObjectMapper mapper;
    private final Validator validator;
    private final MediaStorageService mediaStorage;
    private final ProductService productService;
    private final ProductRepository productRepository;
    private final DataScopeService dataScopeService;
    private final NetworkAccountRepository accountRepository;
    private final NetworkOutgoingRepository outgoingRepository;
    private final NetworkImportRepository importRepository;
    private final NetworkAuditRepository auditRepository;
    private final ShopService shopService;
    private final ShopRepository shopRepository;
    private final ShopDistributionRepository shopDistributionRepository;
    private final UserService userService;
    private final NetworkShopImportRepository shopImportRepository;
    private final NetworkSharedMemberRepository sharedMemberRepository;
    private final DirectoryService directoryService;

    public List<OutgoingView> listOutgoing(UserPrincipal actor) {
        requireEnabled();
        boolean admin = actor.roles() != null && actor.roles().contains("ADMIN");
        String actorUid = admin ? null : accountRepository.findByLocalUserId(actor.id())
                .map(NetworkAccount::getNetworkUid).orElse("");
        return outgoingRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(out -> admin || out.getActorUid().equals(actorUid))
                .filter(out -> canUseKind(actor, out.getPackageKind() == null ? "PRODUCT" : out.getPackageKind()))
                .map(this::toOutgoingView)
                .toList();
    }

    public List<InboxView> inbox(UserPrincipal actor) {
        requireEnabled();
        List<InboxView> result = new ArrayList<>();
        for (JsonNode pkg : agent.inbox()) {
            InboxView view = toInboxView(pkg);
            if (canUseKind(actor, view.packageKind())) {
                result.add(view);
            }
        }
        return result;
    }

    /** Which package kinds an account may list and import; enforced again on import. */
    private static boolean canUseKind(UserPrincipal actor, String kind) {
        if (actor == null || actor.permissions() == null) {
            return false;
        }
        if (actor.roles() != null && actor.roles().contains("ADMIN")) {
            return true;
        }
        return switch (kind == null ? "PRODUCT" : kind) {
            case "SHOP" -> actor.permissions().contains("shop:write");
            case "MEMBER" -> actor.permissions().contains("user:read");
            case "PRODUCT" -> actor.permissions().contains("product:write");
            default -> actor.roles() != null && actor.roles().contains("ADMIN");
        };
    }

    /**
     * Synchronously snapshots and delivers the selected products. A failed delivery is
     * recorded (status FAILED) and the bounded error is rethrown for the UI; no local
     * product is altered or locked by sending.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public OutgoingView send(UserPrincipal actor, TransferRequest request) {
        requireEnabled();
        NetworkAccount account = requireAccount(actor);
        JsonNode status = agent.status();
        if (!status.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("本机尚未创建或加入网络，请先完成初始化");
        }
        JsonNode target = null;
        for (JsonNode node : agent.nodes()) {
            if (request.targetNodeId().equals(text(node, "nodeId"))) {
                target = node;
                break;
            }
        }
        if (target == null) {
            throw BusinessException.notFound("目标设备不存在或不在当前网络内");
        }
        if (text(status, "nodeId").equals(request.targetNodeId())) {
            throw BusinessException.badRequest("不能向本机发送商品");
        }

        String transferId = UuidV7.next();
        String note = request.note() == null ? "" : request.note().trim();
        long maxBytes = properties.getNetwork().getMaxTransferBytes();
        LinkedHashSet<Long> ids = new LinkedHashSet<>(request.productIds());
        var scope = dataScopeService.resolve(actor);
        Map<String, byte[]> blobs = new LinkedHashMap<>();
        Map<String, String> mediaTypes = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        long totalBytes = 0;

        for (Long id : ids) {
            Product product = productRepository.findById(id)
                    .orElseThrow(() -> BusinessException.notFound("商品不存在或无权发送：" + id));
            if (!scope.allows(product.getOrgId(), product.getOwnerId(), actor.id())) {
                throw BusinessException.forbidden("只能发送自己数据范围内的商品：" + product.getTitle());
            }
            // Archived products are history only and must not leave the node. Keep this
            // guard server-side as well: the UI disables them, but API callers can bypass it.
            if (product.getStatus() == ProductStatus.ARCHIVED) {
                throw BusinessException.badRequest("已归档商品不可发送：" + product.getTitle());
            }
            if (product.getNetworkUid() == null || product.getNetworkUid().isBlank()) {
                product.setNetworkUid(UuidV7.next());
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productUid", product.getNetworkUid());
            item.put("productNo", product.getProductNo());
            item.put("title", product.getTitle());
            item.put("listingTitle", product.getListingTitle());
            item.put("listingQuantity", product.getListingQuantity());
            item.put("subtitle", product.getSubtitle());
            item.put("categoryName", product.getCategoryName());
            item.put("brand", product.getBrand());
            item.put("description", product.getDescription());
            item.put("stockCode", product.getStockCode());
            item.put("status", product.getStatus().name());
            item.put("listingPlatform", product.getListingPlatform() == null ? null : product.getListingPlatform().name());
            item.put("sourcePlatform", product.getSourcePlatform() == null ? null : product.getSourcePlatform().name());
            item.put("sourceProductId", product.getSourceProductId());
            item.put("attributes", product.getAttributes());
            item.put("platformSpecs", product.getPlatformSpecs());
            List<Map<String, Object>> skus = new ArrayList<>();
            for (ProductSku sku : product.getSkus()) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("skuCode", sku.getSkuCode());
                node.put("name", sku.getName());
                node.put("price", sku.getPrice());
                node.put("stock", sku.getStock());
                node.put("attributes", sku.getAttributes());
                skus.add(node);
            }
            item.put("skus", skus);

            MediaBag bag = new MediaBag(blobs, mediaTypes, maxBytes);
            String mainImage = bag.snapshot(product.getMainImageUrl(), "主图", product.getTitle());
            String promoVideo = bag.snapshot(product.getPromoVideoUrl(), "宣传视频", product.getTitle());
            List<String> images = new ArrayList<>();
            if (product.getImages() != null) {
                for (String image : product.getImages()) {
                    images.add(bag.snapshot(image, "商品图片", product.getTitle()));
                }
            }
            item.put("mainImageUrl", mainImage);
            item.put("promoVideoUrl", promoVideo);
            item.put("images", images);
            // contentHash binds the manifest item to its canonical JSON representation.
            // Numbers are normalized because the agent round-trips JSON (129.90 -> 129.9).
            String contentHash = sha256(writeJson(normalizeNumbers(mapper.valueToTree(item))));
            item.put("contentHash", contentHash);
            items.add(item);
            titles.add(product.getTitle());
            totalBytes = blobs.values().stream().mapToLong(b -> b.length).sum();
            if (totalBytes > maxBytes) {
                throw BusinessException.badRequest("所选商品的媒体素材合计超过单次传输上限 "
                        + (maxBytes / 1024 / 1024) + "MB，请分批发送或压缩素材");
            }
        }

        List<Map<String, Object>> media = new ArrayList<>();
        List<Map<String, Object>> encodedBlobs = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : blobs.entrySet()) {
            byte[] bytes = entry.getValue();
            String mediaType = mediaTypes.get(entry.getKey());
            if (mediaType == null) {
                throw BusinessException.badRequest("媒体素材类型不在跨设备传输白名单内（不支持 SVG）");
            }
            media.add(Map.of("sha256", entry.getKey(), "mediaType", mediaType, "size", bytes.length));
            encodedBlobs.add(Map.of("sha256", entry.getKey(), "mediaType", mediaType,
                    "size", bytes.length, "data", Base64.getEncoder().encodeToString(bytes)));
        }

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("manifestFormat", "pw-product-bundle");
        manifest.put("manifestVersion", 1);
        manifest.put("transferId", transferId);
        manifest.put("createdAt", System.currentTimeMillis());
        manifest.put("senderHandle", account.getHandle());
        manifest.put("note", note);
        manifest.put("items", items);
        manifest.put("media", media);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("transferId", transferId);
        payload.put("targetNodeId", request.targetNodeId());
        payload.put("actorUid", account.getNetworkUid());
        payload.put("manifest", manifest);
        payload.put("blobs", encodedBlobs);

        Instant now = Instant.now();
        NetworkOutgoing outgoing = new NetworkOutgoing();
        outgoing.setTransferId(transferId);
        outgoing.setTargetNodeId(request.targetNodeId());
        outgoing.setTargetNodeCode(text(target, "nodeCode"));
        outgoing.setTargetNodeName(text(target, "nodeName"));
        outgoing.setActorUid(account.getNetworkUid());
        outgoing.setActorHandle(account.getHandle());
        outgoing.setProductCount(items.size());
        outgoing.setProductTitles(clamp(String.join("、", titles), 4000));
        outgoing.setNote(clamp(note, 500));
        outgoing.setStatus("SENDING");
        outgoing.setCreatedAt(now);
        outgoing.setUpdatedAt(now);
        outgoing = outgoingRepository.saveAndFlush(outgoing);

        try {
            JsonNode receipt = agent.sendTransfer(payload);
            outgoing.setStatus("DELIVERED");
            outgoing.setManifestHash(clamp(text(receipt, "manifestHash"), 128));
            outgoing.setUpdatedAt(Instant.now());
            outgoing = outgoingRepository.saveAndFlush(outgoing);
            writeAudit(account.getNetworkUid(), account.getHandle(), "transfer_sent", transferId,
                    "target=" + outgoing.getTargetNodeCode() + ", products=" + items.size()
                            + ", bytes=" + totalBytes);
        } catch (BusinessException ex) {
            outgoing.setStatus("FAILED");
            outgoing.setLastError(clamp(ex.getMessage(), 1000));
            outgoing.setUpdatedAt(Instant.now());
            outgoingRepository.saveAndFlush(outgoing);
            writeAudit(account.getNetworkUid(), account.getHandle(), "transfer_failed", transferId,
                    "target=" + outgoing.getTargetNodeCode() + ", error=" + clamp(ex.getMessage(), 500));
            throw ex;
        }
        return toOutgoingView(outgoing);
    }

    /**
     * Sends non-secret storefront metadata for the selected shops. Platform credentials,
     * cookies and tokens are never read or put into the manifest; the recipient creates a
     * fresh local shop owned by the importing operator after explicit confirmation.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public OutgoingView sendShops(UserPrincipal actor, ShopTransferRequest request) {
        requireEnabled();
        requirePermission(actor, "shop:write", "当前账号没有发送店铺的权限（shop:write）");
        NetworkAccount account = requireAccount(actor);
        JsonNode status = agent.status();
        requireInitialized(status);
        JsonNode target = requireTarget(status, request.targetNodeId(), "店铺");
        if (request.shopIds() == null || request.shopIds().isEmpty()) {
            throw BusinessException.badRequest("请选择要发送的店铺");
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>(request.shopIds());
        if (ids.size() > 100) {
            throw BusinessException.badRequest("单次最多发送 100 个店铺，请分批发送");
        }
        var scope = dataScopeService.resolve(actor);
        Map<Long, String> userNames = directoryService.userDisplayNames();
        Map<Long, String> orgNames = directoryService.orgNames();
        String transferId = UuidV7.next();
        String note = request.note() == null ? "" : request.note().trim();
        List<Map<String, Object>> items = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        for (Long id : ids) {
            Shop shop = shopRepository.findById(id)
                    .orElseThrow(() -> BusinessException.notFound("店铺不存在或无权发送：" + id));
            boolean visible = scope.allows(shop.getOrgId(), shop.getOwnerId(), actor.id())
                    || shopDistributionRepository.existsByShopIdAndToUserId(shop.getId(), actor.id());
            if (!visible) {
                throw BusinessException.forbidden("只能发送自己数据范围内的店铺：" + shop.getName());
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("shopKey", UuidV7.next());
            item.put("name", shop.getName());
            item.put("platform", shop.getPlatform() == null ? null : shop.getPlatform().name());
            item.put("platformShopId", blankToNull(shop.getPlatformShopId()));
            item.put("status", shop.getStatus() == null ? null : shop.getStatus().name());
            item.put("remark", shop.getRemark());
            item.put("ownerDisplayName", clamp(userNames.get(shop.getOwnerId()), 120));
            item.put("orgName", clamp(orgNames.get(shop.getOrgId()), 120));
            String contentHash = contentHashOf(item);
            item.put("contentHash", contentHash);
            items.add(item);
            titles.add(shop.getName());
        }
        Map<String, Object> manifest = baseManifest(transferId, "SHOP", "pw-shop-bundle", account, note);
        manifest.put("items", items);
        manifest.put("media", List.of());
        return deliver(account, target, transferId, "SHOP", manifest, items.size(), titles, note, 0);
    }

    /**
     * Sends safe directory cards (username, display name, role label, organisation and
     * parent relationship). Passwords, reset secrets, tokens and private keys never enter
     * the payload, and importing creates no account, no role assignment and no membership.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public OutgoingView sendMembers(UserPrincipal actor, MemberTransferRequest request) {
        requireEnabled();
        requirePermission(actor, "user:read", "当前账号没有发送成员信息的权限（user:read）");
        NetworkAccount account = requireAccount(actor);
        JsonNode status = agent.status();
        requireInitialized(status);
        JsonNode target = requireTarget(status, request.targetNodeId(), "成员");
        if (request.memberIds() == null || request.memberIds().isEmpty()) {
            throw BusinessException.badRequest("请选择要发送的成员");
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>(request.memberIds());
        if (ids.size() > 100) {
            throw BusinessException.badRequest("单次最多发送 100 个成员，请分批发送");
        }
        Map<Long, UserSummaryResponse> visible = new LinkedHashMap<>();
        for (UserSummaryResponse user : userService.list(actor)) {
            visible.put(user.id(), user);
        }
        String nodeCode = text(status, "nodeCode");
        String nodeName = text(status, "nodeName");
        String transferId = UuidV7.next();
        String note = request.note() == null ? "" : request.note().trim();
        List<Map<String, Object>> items = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        for (Long id : ids) {
            UserSummaryResponse user = visible.get(id);
            if (user == null) {
                throw BusinessException.forbidden("成员不存在或不在可发送范围内：" + id);
            }
            String role = user.roles() == null || user.roles().isEmpty() ? null : user.roles().get(0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("memberKey", UuidV7.next());
            item.put("handle", clamp(user.username(), 128));
            item.put("displayName", clamp(user.displayName() == null || user.displayName().isBlank()
                    ? user.username() : user.displayName(), 120));
            item.put("role", clamp(role, 32));
            item.put("homeNodeCode", clamp(nodeCode, 32));
            item.put("homeNodeName", clamp(nodeName, 120));
            item.put("orgName", clamp(user.orgName(), 120));
            item.put("parentHandle", user.parentId() == null ? null
                    : visible.containsKey(user.parentId())
                    ? clamp(visible.get(user.parentId()).username(), 128)
                    : clamp(user.parentName(), 128));
            item.put("status", clamp(user.status(), 16));
            String contentHash = contentHashOf(item);
            item.put("contentHash", contentHash);
            items.add(item);
            titles.add(text(mapper.valueToTree(item), "displayName"));
        }
        Map<String, Object> manifest = baseManifest(transferId, "MEMBER", "pw-member-bundle", account, note);
        manifest.put("items", items);
        manifest.put("media", List.of());
        return deliver(account, target, transferId, "MEMBER", manifest, items.size(), titles, note, 0);
    }

    private Map<String, Object> baseManifest(String transferId, String kind, String format,
                                             NetworkAccount account, String note) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("manifestFormat", format);
        manifest.put("manifestVersion", 1);
        manifest.put("packageKind", kind);
        manifest.put("transferId", transferId);
        manifest.put("createdAt", System.currentTimeMillis());
        manifest.put("senderHandle", account.getHandle());
        manifest.put("note", note);
        return manifest;
    }

    private static void requireInitialized(JsonNode status) {
        if (!status.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("本机尚未创建或加入网络，请先完成初始化");
        }
    }

    private static void requirePermission(UserPrincipal actor, String permission, String message) {
        if (actor == null || actor.permissions() == null || !actor.permissions().contains(permission)) {
            throw BusinessException.forbidden(message);
        }
    }

    private JsonNode requireTarget(JsonNode status, String targetNodeId, String label) {
        JsonNode target = null;
        for (JsonNode node : agent.nodes()) {
            if (text(node, "nodeId").equals(targetNodeId)) {
                target = node;
                break;
            }
        }
        if (target == null) {
            throw BusinessException.notFound("目标设备不存在或不在当前网络内");
        }
        if (text(status, "nodeId").equals(targetNodeId)) {
            throw BusinessException.badRequest("不能向本机发送" + label);
        }
        return target;
    }

    private OutgoingView deliver(NetworkAccount account, JsonNode target, String transferId, String kind,
                                 Map<String, Object> manifest, int itemCount, List<String> titles,
                                 String note, long totalBytes) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("transferId", transferId);
        payload.put("targetNodeId", text(target, "nodeId"));
        payload.put("actorUid", account.getNetworkUid());
        payload.put("manifest", manifest);
        payload.put("blobs", List.of());

        Instant now = Instant.now();
        NetworkOutgoing outgoing = new NetworkOutgoing();
        outgoing.setTransferId(transferId);
        outgoing.setPackageKind(kind);
        outgoing.setTargetNodeId(text(target, "nodeId"));
        outgoing.setTargetNodeCode(text(target, "nodeCode"));
        outgoing.setTargetNodeName(text(target, "nodeName"));
        outgoing.setActorUid(account.getNetworkUid());
        outgoing.setActorHandle(account.getHandle());
        outgoing.setProductCount(itemCount);
        outgoing.setProductTitles(clamp(String.join("、", titles), 4000));
        outgoing.setNote(clamp(note, 500));
        outgoing.setStatus("SENDING");
        outgoing.setCreatedAt(now);
        outgoing.setUpdatedAt(now);
        outgoing = outgoingRepository.saveAndFlush(outgoing);
        try {
            JsonNode receipt = agent.sendTransfer(payload);
            outgoing.setStatus("DELIVERED");
            outgoing.setManifestHash(clamp(text(receipt, "manifestHash"), 128));
            outgoing.setUpdatedAt(Instant.now());
            outgoing = outgoingRepository.saveAndFlush(outgoing);
            writeAudit(account.getNetworkUid(), account.getHandle(), "transfer_sent", transferId,
                    "target=" + outgoing.getTargetNodeCode() + ", kind=" + kind + ", items=" + itemCount
                            + ", bytes=" + totalBytes);
        } catch (BusinessException ex) {
            outgoing.setStatus("FAILED");
            outgoing.setLastError(clamp(ex.getMessage(), 1000));
            outgoing.setUpdatedAt(Instant.now());
            outgoingRepository.saveAndFlush(outgoing);
            writeAudit(account.getNetworkUid(), account.getHandle(), "transfer_failed", transferId,
                    "target=" + outgoing.getTargetNodeCode() + ", kind=" + kind + ", error="
                            + clamp(ex.getMessage(), 500));
            throw ex;
        }
        return toOutgoingView(outgoing);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Canonical content hash of a manifest item without its contentHash field. */
    String contentHashOf(Map<String, Object> item) {
        return sha256(writeJson(normalizeNumbers(mapper.valueToTree(item))));
    }

    /**
     * Imports a verified inbox package as new local DRAFT products. All-or-nothing within
     * one transaction; the package is acknowledged only after every item succeeded.
     */
    @Transactional
    public PackageImportResult importPackage(UserPrincipal actor, String transferId) {
        requireEnabled();
        NetworkAccount account = requireAccount(actor);
        JsonNode pkg = findInbox(transferId);
        String kind = packageKind(pkg.path("manifest"));
        if (!canUseKind(actor, kind)) {
            throw BusinessException.forbidden("当前账号无权导入该类型的收件包");
        }
        return switch (kind) {
            case "PRODUCT" -> productResult(importProducts(actor, account, transferId, pkg));
            case "SHOP" -> importShops(actor, account, transferId, pkg);
            case "MEMBER" -> importMembers(actor, account, transferId, pkg);
            default -> throw BusinessException.badRequest("不支持的收件包类型：" + kind);
        };
    }

    private static PackageImportResult productResult(ImportResult result) {
        List<String> refs = new ArrayList<>();
        for (Long id : result.importedProductIds()) {
            refs.add(String.valueOf(id));
        }
        return new PackageImportResult(result.transferId(), "PRODUCT", refs, result.importedTitles(),
                result.skipped(), result.acknowledged());
    }

    private ImportResult importProducts(UserPrincipal actor, NetworkAccount account, String transferId, JsonNode pkg) {
        JsonNode manifest = pkg.path("manifest");
        JsonNode items = manifest.path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw BusinessException.badRequest("收件包中没有可导入的商品");
        }
        Map<String, byte[]> mediaBytes = verifiedBlobs(pkg);
        Map<String, String> urlCache = new HashMap<>();
        List<Long> importedIds = new ArrayList<>();
        List<String> importedTitles = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        String senderNodeId = text(manifest, "senderNodeId");
        String senderNodeName = text(manifest, "senderNodeName");

        for (JsonNode item : items) {
            String productUid = text(item, "productUid");
            String title = text(item, "title");
            if (productUid.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少商品标识");
            }
            if (importRepository.findByTransferIdAndProductUid(transferId, productUid).isPresent()) {
                skipped.add(title + "（此前已导入）");
                continue;
            }
            verifyItemHash(item);
            ProductRequest request = toProductRequest(item, mediaBytes, urlCache);
            Set<ConstraintViolation<ProductRequest>> violations = validator.validate(request);
            if (!violations.isEmpty()) {
                ConstraintViolation<ProductRequest> first = violations.stream()
                        .min(Comparator.comparing(v -> v.getPropertyPath().toString())).orElseThrow();
                throw BusinessException.badRequest("商品《" + title + "》字段校验失败：" + first.getMessage());
            }
            ProductDetailResponse created = productService.create(actor, request);
            Product product = productRepository.findById(created.id())
                    .orElseThrow(() -> new IllegalStateException("导入后未找到新商品"));
            String localUid = product.getNetworkUid() == null || product.getNetworkUid().isBlank()
                    ? UuidV7.next() : product.getNetworkUid();
            product.setNetworkUid(localUid);
            product.setOriginNodeId(clamp(senderNodeId, 64));
            product.setOriginNodeName(clamp(senderNodeName, 120));
            product.setOriginProductUid(productUid);
            product.setOriginProductNo(clamp(textOrNull(item, "productNo"), 64));
            product.setReceivedTransferId(transferId);
            product.setReceivedAt(Instant.now());
            productRepository.saveAndFlush(product);

            NetworkImport record = new NetworkImport();
            record.setTransferId(transferId);
            record.setProductUid(productUid);
            record.setOriginNodeId(clamp(senderNodeId, 64));
            record.setContentHash(clamp(text(item, "contentHash"), 100));
            record.setLocalProductId(product.getId());
            record.setImportedBy(clamp(account.getHandle(), 128));
            record.setImportedAt(Instant.now());
            importRepository.save(record);
            importedIds.add(product.getId());
            importedTitles.add(product.getTitle());
        }
        // If the operator only clicked import again for an already imported package, ack it as well.
        agent.ackInbox(transferId);
        writeAudit(account.getNetworkUid(), account.getHandle(), "inbox_imported", transferId,
                "sender=" + text(manifest, "senderNodeCode") + ", imported=" + importedIds.size()
                        + ", skipped=" + skipped.size());
        return new ImportResult(transferId, importedIds, importedTitles, skipped, true);
    }

    private PackageImportResult importShops(UserPrincipal actor, NetworkAccount account, String transferId, JsonNode pkg) {
        requirePermission(actor, "shop:write", "当前账号没有导入店铺的权限（shop:write）");
        JsonNode manifest = pkg.path("manifest");
        JsonNode items = manifest.path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw BusinessException.badRequest("收件包中没有可导入的店铺");
        }
        String senderNodeId = text(manifest, "senderNodeId");
        List<String> importedRefs = new ArrayList<>();
        List<String> importedTitles = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (JsonNode item : items) {
            String shopKey = text(item, "shopKey");
            String name = text(item, "name").trim();
            if (shopKey.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少店铺标识");
            }
            if (name.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少店铺名称");
            }
            if (shopImportRepository.findByTransferIdAndShopKey(transferId, shopKey).isPresent()) {
                skipped.add(name + "（此前已导入）");
                continue;
            }
            verifyItemHash(item);
            PlatformType platform;
            try {
                platform = PlatformType.valueOf(text(item, "platform").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw BusinessException.badRequest("店铺《" + name + "》的平台类型无效");
            }
            String platformShopId = blankToNull(text(item, "platformShopId"));
            if (platformShopId != null && shopRepository.findByPlatformAndPlatformShopId(platform, platformShopId).isPresent()) {
                platformShopId = null;
                skipped.add(name + "（平台店铺 ID 已被本机其他店铺占用，未绑定）");
            }
            String remark = blankToNull(text(item, "remark"));
            ShopRequest request = new ShopRequest(name, platform, platformShopId, null, remark);
            Set<ConstraintViolation<ShopRequest>> violations = validator.validate(request);
            if (!violations.isEmpty()) {
                ConstraintViolation<ShopRequest> first = violations.stream()
                        .min(Comparator.comparing(v -> v.getPropertyPath().toString())).orElseThrow();
                throw BusinessException.badRequest("店铺《" + name + "》字段校验失败：" + first.getMessage());
            }
            ShopResponse created = shopService.create(actor, request);
            NetworkShopImport record = new NetworkShopImport();
            record.setTransferId(transferId);
            record.setShopKey(shopKey);
            record.setOriginNodeId(clamp(senderNodeId, 64));
            record.setContentHash(clamp(text(item, "contentHash"), 100));
            record.setLocalShopId(created.id());
            record.setImportedBy(clamp(account.getHandle(), 128));
            record.setImportedAt(Instant.now());
            shopImportRepository.save(record);
            importedRefs.add(shopKey);
            importedTitles.add(created.name());
        }
        agent.ackInbox(transferId);
        writeAudit(account.getNetworkUid(), account.getHandle(), "inbox_imported", transferId,
                "sender=" + text(manifest, "senderNodeCode") + ", kind=SHOP, imported=" + importedRefs.size()
                        + ", skipped=" + skipped.size());
        return new PackageImportResult(transferId, "SHOP", importedRefs, importedTitles, skipped, true);
    }

    /**
     * Imports shared member cards as read-only directory references. Nothing here creates
     * a login account, assigns a role, or joins the receiving organisation.
     */
    private PackageImportResult importMembers(UserPrincipal actor, NetworkAccount account, String transferId,
                                              JsonNode pkg) {
        requirePermission(actor, "user:read", "当前账号没有导入成员信息的权限（user:read）");
        JsonNode manifest = pkg.path("manifest");
        JsonNode items = manifest.path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw BusinessException.badRequest("收件包中没有可导入的成员信息");
        }
        String senderNodeId = text(manifest, "senderNodeId");
        String senderNodeName = text(manifest, "senderNodeName");
        List<String> importedRefs = new ArrayList<>();
        List<String> importedTitles = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (JsonNode item : items) {
            String memberKey = text(item, "memberKey");
            String handleRaw = text(item, "handle").trim();
            String displayNameRaw = text(item, "displayName").trim();
            if (memberKey.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少成员标识");
            }
            if (handleRaw.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少成员账号名");
            }
            if (displayNameRaw.isBlank()) {
                throw BusinessException.badRequest("传输清单缺少成员显示名称");
            }
            String displayName = clamp(displayNameRaw, 120);
            if (sharedMemberRepository.findByTransferIdAndMemberKey(transferId, memberKey).isPresent()) {
                skipped.add(displayName + "（此前已导入）");
                continue;
            }
            verifyItemHash(item);
            NetworkSharedMember record = new NetworkSharedMember();
            record.setTransferId(transferId);
            record.setMemberKey(memberKey);
            record.setHandle(clamp(handleRaw, 128));
            record.setDisplayName(displayName);
            record.setRole(safeLabel(text(item, "role"), 32));
            record.setHomeNodeCode(clamp(blankToNull(text(item, "homeNodeCode")), 32));
            record.setHomeNodeName(clamp(blankToNull(text(item, "homeNodeName")), 120));
            record.setOrgName(clamp(blankToNull(text(item, "orgName")), 120));
            record.setParentHandle(clamp(blankToNull(text(item, "parentHandle")), 128));
            record.setStatus(safeLabel(text(item, "status"), 16));
            record.setOriginNodeId(clamp(senderNodeId, 64));
            record.setOriginNodeName(clamp(senderNodeName, 120));
            record.setSharedBy(clamp(blankToNull(text(manifest, "senderHandle")), 128));
            record.setImportedBy(clamp(account.getHandle(), 128));
            record.setImportedAt(Instant.now());
            record.setContentHash(clamp(text(item, "contentHash"), 100));
            sharedMemberRepository.save(record);
            importedRefs.add(memberKey);
            importedTitles.add(displayName);
        }
        agent.ackInbox(transferId);
        writeAudit(account.getNetworkUid(), account.getHandle(), "inbox_imported", transferId,
                "sender=" + text(manifest, "senderNodeCode") + ", kind=MEMBER, imported=" + importedRefs.size()
                        + ", skipped=" + skipped.size());
        return new PackageImportResult(transferId, "MEMBER", importedRefs, importedTitles, skipped, true);
    }

    /** Upper-case role/status labels only; anything unusual is dropped instead of trusted. */
    private static String safeLabel(String value, int max) {
        String trimmed = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return trimmed.matches("^[A-Z][A-Z0-9_]{0," + Math.max(0, max - 1) + "}$") ? trimmed : null;
    }

    /** Resolves the package kind from the manifest; unknown declared kinds stay UNKNOWN. */
    static String packageKind(JsonNode manifest) {
        String declared = textOrNull(manifest, "packageKind");
        if (declared != null) {
            String kind = declared.toUpperCase(Locale.ROOT);
            return Set.of("PRODUCT", "SHOP", "MEMBER").contains(kind) ? kind : "UNKNOWN";
        }
        String format = text(manifest, "manifestFormat");
        if ("pw-shop-bundle".equals(format)) {
            return "SHOP";
        }
        if ("pw-member-bundle".equals(format)) {
            return "MEMBER";
        }
        return "PRODUCT";
    }

    @Transactional
    public RejectResult reject(UserPrincipal actor, String transferId) {
        requireEnabled();
        NetworkAccount account = requireAccount(actor);
        JsonNode pkg = findInbox(transferId);
        if (!canUseKind(actor, packageKind(pkg.path("manifest")))) {
            throw BusinessException.forbidden("当前账号无权处理该类型的收件包");
        }
        agent.ackInbox(transferId);
        writeAudit(account.getNetworkUid(), account.getHandle(), "inbox_rejected", transferId, "");
        return new RejectResult(transferId, true);
    }

    private JsonNode findInbox(String transferId) {
        if (transferId == null || transferId.isBlank()) {
            throw BusinessException.badRequest("传输编号不能为空");
        }
        for (JsonNode pkg : agent.inbox()) {
            if (transferId.equals(text(pkg, "transferId"))) {
                return pkg;
            }
        }
        throw BusinessException.notFound("收件包不存在或已处理");
    }

    private Map<String, byte[]> verifiedBlobs(JsonNode pkg) {
        Map<String, JsonNode> declared = new HashMap<>();
        long declaredTotal = 0;
        for (JsonNode media : pkg.path("manifest").path("media")) {
            String sha = text(media, "sha256");
            String mediaType = text(media, "mediaType");
            long size = media.path("size").asLong(-1);
            if (!sha.matches(HASH_PATTERN) || EXT_BY_TYPE.get(mediaType) == null || size <= 0) {
                throw BusinessException.badRequest("收件包含不支持或无效的媒体类型（SVG 不参与跨设备传输）");
            }
            if (declared.put(sha, media) != null) {
                throw BusinessException.badRequest("收件包含重复的媒体条目");
            }
            declaredTotal += size;
        }
        long maxBytes = properties.getNetwork().getMaxTransferBytes();
        if (declaredTotal > maxBytes) {
            throw BusinessException.badRequest("收件包超过本机允许的传输大小上限");
        }
        Map<String, byte[]> decoded = new LinkedHashMap<>();
        long actualTotal = 0;
        for (JsonNode blob : pkg.path("blobs")) {
            String sha = text(blob, "sha256");
            JsonNode meta = declared.get(sha);
            if (meta == null) {
                throw BusinessException.badRequest("媒体内容与清单不一致");
            }
            if (!text(meta, "mediaType").equals(text(blob, "mediaType")) || meta.path("size").asLong() != blob.path("size").asLong()) {
                throw BusinessException.badRequest("媒体元数据不一致");
            }
            if (decoded.containsKey(sha)) {
                throw BusinessException.badRequest("收件包包含重复媒体内容");
            }
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(text(blob, "data"));
            } catch (IllegalArgumentException ex) {
                throw BusinessException.badRequest("媒体内容不是有效 base64");
            }
            actualTotal += bytes.length;
            if (actualTotal > maxBytes) {
                throw BusinessException.badRequest("收件包超过本机允许的传输大小上限");
            }
            if (bytes.length != meta.path("size").asLong() || !sha256Hex(bytes).equals(sha)) {
                throw BusinessException.badRequest("媒体 SHA-256 校验失败");
            }
            if (!matchesSignature(text(meta, "mediaType"), bytes)) {
                throw BusinessException.badRequest("媒体文件头与声明类型不一致");
            }
            decoded.put(sha, bytes);
        }
        if (decoded.size() != declared.size()) {
            throw BusinessException.badRequest("媒体内容数量与清单不一致");
        }
        return decoded;
    }

    private void verifyItemHash(JsonNode item) {
        String expected = text(item, "contentHash");
        if (!expected.matches(HASH_PATTERN)) {
            throw BusinessException.badRequest("清单缺少内容哈希");
        }
        ObjectNode copy = item.deepCopy();
        copy.remove("contentHash");
        try {
            if (!sha256(writeJson(normalizeNumbers(copy))).equals(expected)) {
                throw BusinessException.badRequest("清单内容哈希校验失败，清单可能被修改");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw BusinessException.badRequest("无法校验清单内容哈希");
        }
    }

    private ProductRequest toProductRequest(JsonNode item, Map<String, byte[]> mediaBytes,
                                            Map<String, String> urlCache) {
        String title = requiredText(item, "title", "商品标题不能为空");
        String listingTitle = textOrNull(item, "listingTitle");
        if (listingTitle == null) {
            listingTitle = title;
        }
        List<ProductSkuRequest> skus = mapper.convertValue(item.path("skus"), new TypeReference<>() {});
        Map<String, Object> attributes = mapper.convertValue(item.path("attributes"), new TypeReference<>() {});
        Map<String, List<PlatformSpecGroup>> platformSpecs = mapper.convertValue(item.path("platformSpecs"),
                new TypeReference<>() {});
        PlatformType sourcePlatform = null;
        PlatformType listingPlatform = null;
        String rawListingPlatform = textOrNull(item, "listingPlatform");
        if (rawListingPlatform != null) {
            try {
                listingPlatform = PlatformType.valueOf(rawListingPlatform);
            } catch (IllegalArgumentException ignored) {
                // Listing intent is local to the receiving operator; older manifests may omit it.
            }
        }
        String rawPlatform = textOrNull(item, "sourcePlatform");
        if (rawPlatform != null) {
            try {
                sourcePlatform = PlatformType.valueOf(rawPlatform);
            } catch (IllegalArgumentException ignored) {
                // An older sender may use an unknown platform value; provenance is non-critical.
            }
        }
        Integer listingQuantity = item.hasNonNull("listingQuantity") ? item.get("listingQuantity").asInt() : 0;
        List<String> images = new ArrayList<>();
        for (JsonNode image : item.path("images")) {
            images.add(resolveMediaRef(image.asText(""), "商品图片", mediaBytes, urlCache));
        }
        return new ProductRequest(
                title,
                listingTitle,
                listingQuantity,
                textOrNull(item, "subtitle"),
                textOrNull(item, "categoryName"),
                textOrNull(item, "brand"),
                textOrNull(item, "description"),
                textOrNull(item, "stockCode"),
                resolveOptionalMediaRef(textOrNull(item, "mainImageUrl"), "主图", mediaBytes, urlCache),
                resolveOptionalMediaRef(textOrNull(item, "promoVideoUrl"), "宣传视频", mediaBytes, urlCache),
                images,
                attributes,
                platformSpecs,
                ProductStatus.DRAFT,
                listingPlatform,
                sourcePlatform,
                textOrNull(item, "sourceProductId"),
                skus,
                null);
    }

    private String resolveOptionalMediaRef(String ref, String label, Map<String, byte[]> mediaBytes,
                                           Map<String, String> urlCache) {
        return ref == null || ref.isBlank() ? null : resolveMediaRef(ref, label, mediaBytes, urlCache);
    }

    /**
     * Hashed refs are verified blobs (stored once locally); plain https links and built-in
     * /api/media/demo assets stay as references. Local /api/media/files URLs from another
     * node are never accepted as they would point at the sender's storage.
     */
    private String resolveMediaRef(String ref, String label, Map<String, byte[]> mediaBytes,
                                   Map<String, String> urlCache) {
        String value = ref == null ? "" : ref.trim();
        if (value.matches(HASH_PATTERN)) {
            byte[] bytes = mediaBytes.get(value);
            if (bytes == null) {
                throw BusinessException.badRequest(label + "引用的媒体不在收件包内");
            }
            String cached = urlCache.get(value);
            if (cached != null) {
                return cached;
            }
            String type = mediaTypeFromBytes(bytes);
            if (type == null) {
                throw BusinessException.badRequest(label + "的媒体类型不受支持");
            }
            String stored = mediaStorage.storeGenerated(EXT_BY_TYPE.get(type), bytes);
            String url = mediaStorage.urlOf(stored);
            urlCache.put(value, url);
            return url;
        }
        if (value.startsWith("https://") || value.startsWith("http://") || value.startsWith("/api/media/demo/")) {
            return value;
        }
        throw BusinessException.badRequest(label + "链接无法随商品传输，请检查素材：" + value);
    }

    private String sha256(String value) {
        return sha256Hex(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String writeJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("无法序列化传输清单", ex);
        }
    }

    /**
     * Canonical form for content hashing: a numeric JSON value only carries its value,
     * never its incidental scale/formatting. The auth agent preserves numbers through
     * Go's JSON codec, which drops BigDecimal trailing zeros, so both nodes normalize
     * before hashing. Objects keep their insertion order (the sender's deterministic map order).
     */
    private JsonNode normalizeNumbers(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isObject()) {
            ObjectNode canonical = mapper.createObjectNode();
            node.fields().forEachRemaining(entry -> canonical.set(entry.getKey(), normalizeNumbers(entry.getValue())));
            return canonical;
        }
        if (node.isArray()) {
            ArrayNode canonical = mapper.createArrayNode();
            node.forEach(element -> canonical.add(normalizeNumbers(element)));
            return canonical;
        }
        if (node.isNumber()) {
            BigDecimal value = node.decimalValue().stripTrailingZeros();
            if (value.signum() == 0) {
                value = BigDecimal.ZERO;
            }
            return DecimalNode.valueOf(value);
        }
        return node;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean matchesSignature(String mediaType, byte[] b) {
        return switch (mediaType) {
            case "image/png" -> b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                    && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
            case "image/jpeg" -> b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/gif" -> b.length >= 6 && (ascii(b, "GIF87a") || ascii(b, "GIF89a"));
            case "image/webp" -> b.length >= 12 && ascii(b, "RIFF") && chars(b, 8, "WEBP");
            case "video/mp4" -> b.length >= 8 && chars(b, 4, "ftyp");
            case "video/webm" -> b.length >= 4 && b[0] == 0x1A && b[1] == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3;
            default -> false;
        };
    }

    private String mediaTypeFromBytes(byte[] bytes) {
        for (String type : EXT_BY_TYPE.keySet()) {
            if (matchesSignature(type, bytes)) {
                return type;
            }
        }
        return null;
    }

    private static boolean ascii(byte[] b, String expected) {
        return chars(b, 0, expected);
    }

    private static boolean chars(byte[] b, int offset, String expected) {
        if (b.length < offset + expected.length()) {
            return false;
        }
        for (int i = 0; i < expected.length(); i++) {
            if (b[offset + i] != (byte) expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private OutgoingView toOutgoingView(NetworkOutgoing row) {
        List<String> titles = row.getProductTitles() == null || row.getProductTitles().isBlank()
                ? List.of() : List.of(row.getProductTitles().split("、"));
        return new OutgoingView(row.getTransferId(), row.getPackageKind() == null ? "PRODUCT" : row.getPackageKind(),
                row.getTargetNodeId(), row.getTargetNodeCode(),
                row.getTargetNodeName(), row.getActorHandle(), row.getProductCount(), titles, row.getNote(),
                row.getStatus(), row.getLastError(), row.getManifestHash(), row.getCreatedAt(), row.getUpdatedAt());
    }

    private InboxView toInboxView(JsonNode pkg) {
        JsonNode manifest = pkg.path("manifest");
        String kind = packageKind(manifest);
        List<InboxProductView> products = new ArrayList<>();
        List<InboxShopView> shops = new ArrayList<>();
        List<InboxMemberView> members = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        long totalBytes = 0;
        for (JsonNode media : manifest.path("media")) {
            totalBytes += Math.max(0, media.path("size").asLong(0));
        }
        String expectedFormat = switch (kind) {
            case "SHOP" -> "pw-shop-bundle";
            case "MEMBER" -> "pw-member-bundle";
            default -> "pw-product-bundle";
        };
        if (!expectedFormat.equals(text(manifest, "manifestFormat"))) {
            warnings.add("清单格式标识不存在，将按当前已知字段尽量解析；请发送前确认两端版本一致。");
        }
        if ("UNKNOWN".equals(kind)) {
            warnings.add("收件包类型不受当前版本支持，无法导入。");
        }
        boolean alreadyImported;
        if ("SHOP".equals(kind)) {
            for (JsonNode item : manifest.path("items")) {
                shops.add(new InboxShopView(text(item, "shopKey"), text(item, "name"), text(item, "platform"),
                        text(item, "platformShopId"), text(item, "status"), text(item, "remark"),
                        text(item, "ownerDisplayName"), text(item, "orgName")));
            }
            alreadyImported = !shopImportRepository.findByTransferId(text(pkg, "transferId")).isEmpty();
        } else if ("MEMBER".equals(kind)) {
            for (JsonNode item : manifest.path("items")) {
                members.add(new InboxMemberView(text(item, "memberKey"), text(item, "handle"),
                        text(item, "displayName"), text(item, "role"), text(item, "homeNodeCode"),
                        text(item, "homeNodeName"), text(item, "orgName"), text(item, "parentHandle"),
                        text(item, "status")));
            }
            alreadyImported = !sharedMemberRepository
                    .findByTransferIdOrderByImportedAtDesc(text(pkg, "transferId")).isEmpty();
        } else {
            for (JsonNode item : manifest.path("items")) {
                int mediaCount = 0;
                if (textOrNull(item, "mainImageUrl") != null) mediaCount++;
                if (textOrNull(item, "promoVideoUrl") != null) mediaCount++;
                mediaCount += item.path("images").size();
                products.add(new InboxProductView(text(item, "productUid"), text(item, "productNo"),
                        text(item, "title"), text(item, "listingTitle"), text(item, "categoryName"),
                        text(item, "brand"), item.path("skus").size(), mediaCount, text(item, "status")));
            }
            alreadyImported = importRepository.findByTransferId(text(pkg, "transferId")).size() > 0;
        }
        String state = alreadyImported ? "IMPORTED" : "PENDING";
        return new InboxView(text(pkg, "transferId"), text(pkg, "manifestHash"), kind,
                text(manifest, "senderNodeId"), text(manifest, "senderNodeCode"), text(manifest, "senderNodeName"),
                text(manifest, "senderHandle"), text(manifest, "note"), manifest.path("createdAt").asLong(0),
                pkg.path("receivedAt").asLong(0), products.size() + shops.size() + members.size(), totalBytes,
                products, shops, members, warnings);
    }

    private NetworkAccount requireAccount(UserPrincipal actor) {
        return accountRepository.findByLocalUserId(actor.id())
                .orElseThrow(() -> BusinessException.forbidden("当前账号没有对应的网络身份，无法执行该操作"));
    }

    private void requireEnabled() {
        if (!properties.getNetwork().isEnabled()) {
            throw BusinessException.badRequest("未启用局域网模式，请先配置 APP_NETWORK_ENABLED=true");
        }
    }

    private void writeAudit(String actorUid, String actorHandle, String action, String target, String detail) {
        NetworkAudit audit = new NetworkAudit();
        audit.setOccurredAt(Instant.now());
        audit.setActorUid(clamp(actorUid, 64));
        audit.setActorHandle(clamp(actorHandle, 128));
        audit.setAction(action);
        audit.setTarget(clamp(target, 200));
        audit.setDetail(clamp(detail, 1000));
        auditRepository.save(audit);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }

    private static String textOrNull(JsonNode node, String field) {
        String value = text(node, field).trim();
        return value.isEmpty() ? null : value;
    }

    private static String requiredText(JsonNode node, String field, String message) {
        String value = textOrNull(node, field);
        if (value == null) {
            throw BusinessException.badRequest(message);
        }
        return value;
    }

    private static String clamp(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /**
     * Small per-send collector that snapshots local uploaded media into SHA-addressed blobs.
     * Files outside the media root or of unsupported type are rejected rather than silently
     * omitted, so a recipient never gets a product with a surprise missing main image.
     */
    private final class MediaBag {
        private final Map<String, byte[]> blobs;
        private final Map<String, String> types;
        private final long maxBytes;

        private MediaBag(Map<String, byte[]> blobs, Map<String, String> types, long maxBytes) {
            this.blobs = blobs;
            this.types = types;
            this.maxBytes = maxBytes;
        }

        private String snapshot(String url, String label, String title) {
            if (url == null || url.isBlank()) {
                return url;
            }
            String value = url.trim();
            if (value.startsWith("http://") || value.startsWith("https://") || value.startsWith("/api/media/demo/")) {
                return value;
            }
            if (!value.startsWith(LOCAL_MEDIA_PREFIX)) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label + "链接无法发送：" + value);
            }
            String fileName = value.substring(LOCAL_MEDIA_PREFIX.length());
            if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label + "文件名不合法");
            }
            int dot = fileName.lastIndexOf('.');
            String ext = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
            String type = TYPE_BY_EXT.get(ext);
            if (type == null) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label
                        + "为 SVG 或其他暂不支持跨设备传输的格式，请更换为 PNG/JPG/WebP/GIF/MP4/WebM 后重试");
            }
            Path root = mediaStorage.root();
            Path path = root.resolve(fileName).normalize();
            if (!path.startsWith(root) || !Files.isRegularFile(path)) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label + "文件不存在，无法发送");
            }
            byte[] bytes;
            try {
                bytes = Files.readAllBytes(path);
            } catch (IOException ex) {
                throw BusinessException.badRequest("读取商品《" + title + "》的" + label + "失败，无法发送");
            }
            if (bytes.length == 0 || bytes.length > maxBytes) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label + "为空或超过单次传输大小上限");
            }
            if (!matchesSignature(type, bytes)) {
                throw BusinessException.badRequest("商品《" + title + "》的" + label + "内容与扩展名不匹配");
            }
            String sha = sha256Hex(bytes);
            String previousType = types.putIfAbsent(sha, type);
            if (previousType != null && !previousType.equals(type)) {
                throw BusinessException.badRequest("相同文件内容（" + sha.substring(0, 12) + "）被识别为不同类型");
            }
            blobs.putIfAbsent(sha, bytes);
            long total = blobs.values().stream().mapToLong(b -> b.length).sum();
            if (total > maxBytes) {
                throw BusinessException.badRequest("所选商品的媒体素材合计超过单次传输上限 "
                        + (maxBytes / 1024 / 1024) + "MB，请分批发送或压缩素材");
            }
            return sha;
        }
    }
}
