package com.productwarehouse.distribution.repository;

import com.productwarehouse.distribution.entity.ShopDistribution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ShopDistributionRepository extends JpaRepository<ShopDistribution, Long> {

    List<ShopDistribution> findByToUserIdOrderByIdDesc(Long toUserId);

    Optional<ShopDistribution> findByShopIdAndToUserId(Long shopId, Long toUserId);

    boolean existsByShopIdAndToUserId(Long shopId, Long toUserId);

    void deleteByFromUserIdOrToUserId(Long fromUserId, Long toUserId);

    @Query("select d.shopId from ShopDistribution d where d.toUserId = :toUserId")
    List<Long> findShopIdsByToUserId(@Param("toUserId") Long toUserId);
}
