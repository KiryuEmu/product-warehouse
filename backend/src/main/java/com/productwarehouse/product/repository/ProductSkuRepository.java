package com.productwarehouse.product.repository;

import com.productwarehouse.product.dto.ProductSkuStats;
import com.productwarehouse.product.entity.ProductSku;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

    @Query("""
            select new com.productwarehouse.product.dto.ProductSkuStats(
                s.product.id, count(s), min(s.price), max(s.price), sum(s.stock)
            )
            from ProductSku s
            where s.product.id in :productIds
            group by s.product.id
            """)
    List<ProductSkuStats> summarizeByProductIds(@Param("productIds") Collection<Long> productIds);
}
