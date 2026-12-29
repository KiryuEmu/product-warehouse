package com.productwarehouse.shop.service;

import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.distribution.entity.ShopDistribution;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import com.productwarehouse.identity.service.DirectoryService;
import com.productwarehouse.publish.repository.ProductListingRepository;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.DataScopeSpecs;
import com.productwarehouse.security.ScopeGuard;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.dto.ShopRequest;
import com.productwarehouse.shop.dto.ShopResponse;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.entity.ShopWeChatCredential;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.service.WeChatCredentialService.CredentialChange;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ShopService {

    private final ShopRepository shopRepository;
    private final ShopDistributionRepository shopDistributionRepository;
    private final PublishTaskRepository publishTaskRepository;
    private final ProductListingRepository productListingRepository;
    private final DataScopeService dataScopeService;
    private final ScopeGuard scopeGuard;
    private final DirectoryService directoryService;
    private final WeChatCredentialService wechatCredentialService;

    @Transactional(readOnly = true)
    public PageResponse<ShopResponse> list(UserPrincipal user, String keyword, PlatformType platform,
                                           ShopStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        DataScope scope = dataScopeService.resolve(user);
        Specification<Shop> spec = DataScopeSpecs.visible(scope, user.id());
        if (!scope.unrestricted()) {
            List<Long> assignedShopIds = shopDistributionRepository.findShopIdsByToUserId(user.id());
            if (!assignedShopIds.isEmpty()) {
                spec = spec.or((root, query, cb) -> root.get("id").in(assignedShopIds));
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.<String>get("name")), pattern, '\\'),
                    cb.like(cb.lower(root.<String>get("platformShopId")), pattern, '\\')));
        }
        if (platform != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("platform"), platform));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        Page<Shop> result = shopRepository.findAll(spec,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, String> userNames = directoryService.userDisplayNames();
        Map<Long, String> orgNames = directoryService.orgNames();
        Map<Long, ShopDistribution> bindings = bindingsFor(user);
        List<Long> credentialShopIds = result.getContent().stream()
                .filter(shop -> shop.getPlatform() == PlatformType.WECHAT)
                .filter(shop -> scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id()))
                .map(Shop::getId)
                .toList();
        Map<Long, ShopWeChatCredential> credentials = wechatCredentialService.byShopIds(credentialShopIds);
        List<ShopResponse> items = result.getContent().stream()
                .map(shop -> toResponse(shop, scope, bindings, credentials.get(shop.getId()),
                        userNames, orgNames, user.id()))
                .toList();
        return PageResponse.of(items, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ShopResponse get(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Shop shop = shopRepository.findById(id).orElse(null);
        if (shop == null) {
            throw BusinessException.notFound("店铺不存在或无权访问");
        }
        Map<Long, ShopDistribution> bindings = Map.of();
        if (!scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())) {
            ShopDistribution binding = shopDistributionRepository.findByShopIdAndToUserId(id, user.id())
                    .orElseThrow(() -> BusinessException.notFound("店铺不存在或无权访问"));
            bindings = Map.of(id, binding);
        }
        ShopWeChatCredential credential = scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())
                ? wechatCredentialService.findByShopId(shop.getId()) : null;
        return toResponse(shop, scope, bindings, credential, directoryService.userDisplayNames(),
                directoryService.orgNames(), user.id());
    }

    @Transactional
    public ShopResponse create(UserPrincipal user, ShopRequest request) {
        String platformShopId = trimToNull(request.platformShopId());
        ensurePlatformShopIdUnique(request.platform(), platformShopId, null);
        Shop shop = new Shop();
        shop.setOwnerId(user.id());
        shop.setOrgId(user.orgId());
        shop.setStatus(ShopStatus.ACTIVE);
        applyChanges(shop, request);
        CredentialChange credentialChange = wechatCredentialService.prepareChange(
                request.platform(), null, request.wechatCredential());
        Shop saved = shopRepository.saveAndFlush(shop);
        ShopWeChatCredential credential = wechatCredentialService.applyChange(saved, null, credentialChange);
        DataScope scope = dataScopeService.resolve(user);
        return toResponse(saved, scope, Map.of(), credential, directoryService.userDisplayNames(),
                directoryService.orgNames(), user.id());
    }

    @Transactional
    public ShopResponse update(Long id, UserPrincipal user, ShopRequest request) {
        DataScope scope = dataScopeService.resolve(user);
        Shop shop = loadManageable(id, scope, user);
        if (shop.getPlatform() != request.platform() && publishTaskRepository.existsByShopId(id)) {
            throw BusinessException.conflict("该店铺已有发布任务，不能修改所属平台");
        }
        String platformShopId = trimToNull(request.platformShopId());
        ensurePlatformShopIdUnique(request.platform(), platformShopId, id);
        ShopWeChatCredential existingCredential = wechatCredentialService.findByShopId(id);
        CredentialChange credentialChange = wechatCredentialService.prepareChange(
                request.platform(), existingCredential, request.wechatCredential());
        applyChanges(shop, request);
        Shop saved = shopRepository.saveAndFlush(shop);
        ShopWeChatCredential credential = wechatCredentialService.applyChange(
                saved, existingCredential, credentialChange);
        return toResponse(saved, scope, Map.of(), credential, directoryService.userDisplayNames(),
                directoryService.orgNames(), user.id());
    }

    @Transactional
    public void delete(Long id, UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Shop shop = loadManageable(id, scope, user);
        if (publishTaskRepository.existsByShopId(id) || productListingRepository.existsByShopId(id)) {
            throw BusinessException.conflict("该店铺已有发布任务或商品记录，不能删除；可改为停用");
        }
        shopRepository.delete(shop);
    }

    private void applyChanges(Shop shop, ShopRequest request) {
        shop.setName(request.name().trim());
        shop.setPlatform(request.platform());
        shop.setPlatformShopId(trimToNull(request.platformShopId()));
        if (request.status() != null) {
            shop.setStatus(request.status());
        }
        shop.setRemark(trimToNull(request.remark()));
    }

    private void ensurePlatformShopIdUnique(PlatformType platform, String platformShopId, Long currentShopId) {
        if (platformShopId == null) {
            return;
        }
        shopRepository.findByPlatformAndPlatformShopId(platform, platformShopId).ifPresent(existing -> {
            if (currentShopId == null || !existing.getId().equals(currentShopId)) {
                throw BusinessException.conflict("该平台下已存在相同平台店铺 ID 的店铺");
            }
        });
    }

    /**
     * A shop bound from above can be viewed and selected for publish/delist, but never rewritten here.
     */
    private Shop loadManageable(Long id, DataScope scope, UserPrincipal user) {
        Shop shop = shopRepository.findById(id).orElse(null);
        if (shop == null) {
            throw BusinessException.notFound("店铺不存在或无权访问");
        }
        if (!scope.allows(shop.getOrgId(), shop.getOwnerId(), user.id())) {
            if (shopDistributionRepository.existsByShopIdAndToUserId(id, user.id())) {
                throw BusinessException.forbidden("上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除");
            }
            throw BusinessException.notFound("店铺不存在或无权访问");
        }
        return shop;
    }

    private Map<Long, ShopDistribution> bindingsFor(UserPrincipal user) {
        Map<Long, ShopDistribution> bindings = new LinkedHashMap<>();
        for (ShopDistribution binding : shopDistributionRepository.findByToUserIdOrderByIdDesc(user.id())) {
            bindings.putIfAbsent(binding.getShopId(), binding);
        }
        return bindings;
    }

    private ShopResponse toResponse(Shop shop, DataScope scope, Map<Long, ShopDistribution> bindings,
                                    ShopWeChatCredential credential, Map<Long, String> userNames,
                                    Map<Long, String> orgNames, Long viewerId) {
        boolean manageable = scope.allows(shop.getOrgId(), shop.getOwnerId(), viewerId);
        ShopDistribution binding = bindings.get(shop.getId());
        boolean distributed = binding != null && !manageable;
        return new ShopResponse(shop.getId(), shop.getName(), shop.getPlatform(), shop.getPlatformShopId(),
                shop.getStatus(), shop.getRemark(), shop.getOwnerId(), userNames.get(shop.getOwnerId()),
                shop.getOrgId(), orgNames.get(shop.getOrgId()), shop.getCreatedAt(), shop.getUpdatedAt(),
                shop.getVersion(), manageable, distributed,
                distributed ? userNames.get(binding.getFromUserId()) : null,
                wechatCredentialService.info(shop, credential, manageable));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
