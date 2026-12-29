package com.productwarehouse.distribution.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.distribution.dto.ShopDistributionBatchResponse;
import com.productwarehouse.distribution.dto.ShopDistributionRequest;
import com.productwarehouse.distribution.dto.ShopDistributionResponse;
import com.productwarehouse.distribution.dto.SkippedShopDistribution;
import com.productwarehouse.distribution.entity.ShopDistribution;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.identity.service.HierarchyService;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lets a superior bind warehouse shops to accounts beneath them in the reporting tree.
 * The original owner keeps edit/delete rights; recipients gain read access and may choose
 * the shop as a publish/delist target for products they can already act on.
 */
@Service
@RequiredArgsConstructor
public class ShopDistributionService {

    private final ShopDistributionRepository distributionRepository;
    private final ShopRepository shopRepository;
    private final SysUserRepository userRepository;
    private final DataScopeService dataScopeService;
    private final HierarchyService hierarchyService;

    @Transactional
    public ShopDistributionBatchResponse distribute(UserPrincipal actor, ShopDistributionRequest request) {
        List<Long> shopIds = request.shopIds().stream().filter(Objects::nonNull).distinct().toList();
        List<Long> recipientIds = request.recipientIds().stream().filter(Objects::nonNull).distinct().toList();
        if (shopIds.isEmpty() || recipientIds.isEmpty()) {
            throw BusinessException.badRequest("请至少选择一个店铺和一名接收成员");
        }
        DataScope scope = dataScopeService.resolve(actor);
        Map<Long, SysUser> users = new LinkedHashMap<>();
        for (SysUser user : userRepository.findAllByOrderByIdAsc()) {
            users.put(user.getId(), user);
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();

        List<ShopDistributionResponse> created = new ArrayList<>();
        List<SkippedShopDistribution> skipped = new ArrayList<>();

        for (Long shopId : shopIds) {
            Shop shop = shopRepository.findById(shopId).orElse(null);
            boolean visible = shop != null
                    && (scope.allows(shop.getOrgId(), shop.getOwnerId(), actor.id())
                    || distributionRepository.existsByShopIdAndToUserId(shopId, actor.id()));
            if (!visible) {
                for (Long recipientId : recipientIds) {
                    skipped.add(new SkippedShopDistribution(shopId, recipientId, "店铺不存在或无权访问"));
                }
                continue;
            }
            for (Long recipientId : recipientIds) {
                SysUser recipient = users.get(recipientId);
                boolean inDownline = recipient != null
                        && !recipientId.equals(actor.id())
                        && recipient.getRoles().stream().noneMatch(role -> "ADMIN".equals(role.getCode()))
                        && (scope.unrestricted() || scope.visibleUserIds().contains(recipientId));
                if (!inDownline) {
                    skipped.add(new SkippedShopDistribution(shopId, recipientId, "成员不存在或不在您的下辖范围内"));
                    continue;
                }
                if (recipient.getStatus() != UserStatus.ACTIVE) {
                    skipped.add(new SkippedShopDistribution(shopId, recipientId, "成员账号已停用"));
                    continue;
                }
                if (recipientId.equals(shop.getOwnerId())
                        || hierarchyService.isStrictDescendant(recipientId, shop.getOwnerId())) {
                    skipped.add(new SkippedShopDistribution(shopId, recipientId, "成员已可直接管理该店铺"));
                    continue;
                }
                if (distributionRepository.existsByShopIdAndToUserId(shopId, recipientId)) {
                    skipped.add(new SkippedShopDistribution(shopId, recipientId, "该店铺已下发给此成员"));
                    continue;
                }
                ShopDistribution distribution = new ShopDistribution();
                distribution.setShopId(shop.getId());
                distribution.setFromUserId(actor.id());
                distribution.setToUserId(recipientId);
                distribution.setNote(note);
                ShopDistribution saved = distributionRepository.save(distribution);
                created.add(new ShopDistributionResponse(saved.getId(), shop.getId(), shop.getName(),
                        actor.id(), actor.displayName(), recipient.getId(), recipient.getDisplayName(),
                        saved.getNote(), saved.getCreatedAt()));
            }
        }
        distributionRepository.flush();
        return new ShopDistributionBatchResponse(created, skipped);
    }
}
