package com.productwarehouse.shop.repository;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface ShopRepository extends JpaRepository<Shop, Long>, JpaSpecificationExecutor<Shop> {

    Optional<Shop> findByPlatformAndPlatformShopId(PlatformType platform, String platformShopId);

    List<Shop> findByPlatformAndStatus(PlatformType platform, ShopStatus status);

    List<Shop> findByPlatform(PlatformType platform);

    long countByOwnerId(Long ownerId);
}
