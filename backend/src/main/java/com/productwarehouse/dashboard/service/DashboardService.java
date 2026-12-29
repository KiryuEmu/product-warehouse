package com.productwarehouse.dashboard.service;

import com.productwarehouse.dashboard.dto.DashboardOverviewResponse;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.DataScopeSpecs;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final ProductRepository productRepository;
    private final ShopRepository shopRepository;
    private final PublishTaskRepository publishTaskRepository;
    private final ProductDistributionRepository distributionRepository;
    private final DataScopeService dataScopeService;

    @Transactional(readOnly = true)
    public DashboardOverviewResponse overview(UserPrincipal user) {
        DataScope scope = dataScopeService.resolve(user);
        Specification<Product> productSpec = DataScopeSpecs.visible(scope, user.id());
        if (!scope.unrestricted()) {
            List<Long> assignedIds = distributionRepository.findProductIdsByToUserId(user.id());
            if (!assignedIds.isEmpty()) {
                productSpec = productSpec.or((root, query, cb) -> root.get("id").in(assignedIds));
            }
        }
        Specification<Shop> shopSpec = DataScopeSpecs.visible(scope, user.id());
        Specification<PublishTask> taskSpec = DataScopeSpecs.visible(scope, user.id());
        return new DashboardOverviewResponse(
                productRepository.count(productSpec),
                shopRepository.count(shopSpec),
                countTasks(taskSpec, TaskStatus.PENDING),
                countTasks(taskSpec, TaskStatus.RUNNING),
                countTasks(taskSpec, TaskStatus.SUCCESS),
                countTasks(taskSpec, TaskStatus.FAILED),
                Instant.now());
    }

    private long countTasks(Specification<PublishTask> base, TaskStatus status) {
        return publishTaskRepository.count(base.and((root, query, cb) -> cb.equal(root.get("status"), status)));
    }
}
