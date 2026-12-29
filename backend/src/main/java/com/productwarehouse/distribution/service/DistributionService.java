package com.productwarehouse.distribution.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.distribution.dto.DistributionBatchResponse;
import com.productwarehouse.distribution.dto.DistributionRequest;
import com.productwarehouse.distribution.dto.DistributionResponse;
import com.productwarehouse.distribution.dto.SkippedDistribution;
import com.productwarehouse.distribution.entity.ProductDistribution;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.identity.service.HierarchyService;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lets a superior hand warehouse product data down to accounts beneath them in the reporting tree.
 * The original owner keeps edit/delete rights; recipients gain read and publish/delist rights.
 */
@Service
@RequiredArgsConstructor
public class DistributionService {

    private final ProductDistributionRepository distributionRepository;
    private final ProductRepository productRepository;
    private final SysUserRepository userRepository;
    private final DataScopeService dataScopeService;
    private final HierarchyService hierarchyService;

    @Transactional
    public DistributionBatchResponse distribute(UserPrincipal actor, DistributionRequest request) {
        List<Long> productIds = request.productIds().stream().filter(Objects::nonNull).distinct().toList();
        List<Long> recipientIds = request.recipientIds().stream().filter(Objects::nonNull).distinct().toList();
        if (productIds.isEmpty() || recipientIds.isEmpty()) {
            throw BusinessException.badRequest("请至少选择一个商品和一名接收成员");
        }
        DataScope scope = dataScopeService.resolve(actor);
        Map<Long, SysUser> users = new LinkedHashMap<>();
        for (SysUser user : userRepository.findAllByOrderByIdAsc()) {
            users.put(user.getId(), user);
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();

        List<DistributionResponse> created = new ArrayList<>();
        List<SkippedDistribution> skipped = new ArrayList<>();

        for (Long productId : productIds) {
            Product product = productRepository.findById(productId).orElse(null);
            boolean visible = product != null
                    && (scope.allows(product.getOrgId(), product.getOwnerId(), actor.id())
                    || distributionRepository.existsByProductIdAndToUserId(productId, actor.id()));
            if (!visible) {
                for (Long recipientId : recipientIds) {
                    skipped.add(new SkippedDistribution(productId, recipientId, "商品不存在或无权访问"));
                }
                continue;
            }
            if (product.getStatus() == ProductStatus.ARCHIVED) {
                for (Long recipientId : recipientIds) {
                    skipped.add(new SkippedDistribution(productId, recipientId, "已归档商品不能下发"));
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
                    skipped.add(new SkippedDistribution(productId, recipientId, "成员不存在或不在您的下辖范围内"));
                    continue;
                }
                if (recipient.getStatus() != UserStatus.ACTIVE) {
                    skipped.add(new SkippedDistribution(productId, recipientId, "成员账号已停用"));
                    continue;
                }
                if (recipientId.equals(product.getOwnerId())
                        || hierarchyService.isStrictDescendant(recipientId, product.getOwnerId())) {
                    skipped.add(new SkippedDistribution(productId, recipientId, "成员已可直接管理该商品"));
                    continue;
                }
                if (distributionRepository.existsByProductIdAndToUserId(productId, recipientId)) {
                    skipped.add(new SkippedDistribution(productId, recipientId, "该商品已下发给此成员"));
                    continue;
                }
                ProductDistribution distribution = new ProductDistribution();
                distribution.setProductId(product.getId());
                distribution.setFromUserId(actor.id());
                distribution.setToUserId(recipientId);
                distribution.setNote(note);
                ProductDistribution saved = distributionRepository.save(distribution);
                created.add(new DistributionResponse(saved.getId(), product.getId(), product.getTitle(),
                        actor.id(), actor.displayName(), recipient.getId(), recipient.getDisplayName(),
                        saved.getNote(), saved.getCreatedAt()));
            }
        }
        distributionRepository.flush();
        return new DistributionBatchResponse(created, skipped);
    }
}
