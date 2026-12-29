package com.productwarehouse.shop.repository;

import com.productwarehouse.shop.entity.ShopWeChatCredential;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ShopWeChatCredentialRepository extends JpaRepository<ShopWeChatCredential, Long> {

    Optional<ShopWeChatCredential> findByShopId(Long shopId);

    List<ShopWeChatCredential> findByShopIdIn(Collection<Long> shopIds);
}
