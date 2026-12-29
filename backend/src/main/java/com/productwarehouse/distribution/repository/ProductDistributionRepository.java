package com.productwarehouse.distribution.repository;

import com.productwarehouse.distribution.entity.ProductDistribution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface ProductDistributionRepository extends JpaRepository<ProductDistribution, Long> {

    List<ProductDistribution> findByToUserIdOrderByIdDesc(Long toUserId);

    /** Only the page's products are needed to compute the per-row distribution flags. */
    List<ProductDistribution> findByToUserIdAndProductIdInOrderByIdDesc(Long toUserId, Collection<Long> productIds);

    Optional<ProductDistribution> findByProductIdAndToUserId(Long productId, Long toUserId);

    boolean existsByProductIdAndToUserId(Long productId, Long toUserId);

    void deleteByFromUserIdOrToUserId(Long fromUserId, Long toUserId);

    @Query("select d.productId from ProductDistribution d where d.toUserId = :toUserId")
    List<Long> findProductIdsByToUserId(@Param("toUserId") Long toUserId);
}
