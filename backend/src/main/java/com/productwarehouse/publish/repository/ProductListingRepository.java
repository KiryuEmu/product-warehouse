package com.productwarehouse.publish.repository;

import com.productwarehouse.publish.entity.ProductListing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductListingRepository extends JpaRepository<ProductListing, Long> {

    Optional<ProductListing> findByShopIdAndProductId(Long shopId, Long productId);

    List<ProductListing> findByProductId(Long productId);

    boolean existsByShopId(Long shopId);

    boolean existsByProductId(Long productId);

    void deleteByProductId(Long productId);
}
