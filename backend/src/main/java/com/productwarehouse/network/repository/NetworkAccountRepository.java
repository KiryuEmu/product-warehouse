package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NetworkAccountRepository extends JpaRepository<NetworkAccount, Long> {

    Optional<NetworkAccount> findByNetworkUid(String networkUid);

    Optional<NetworkAccount> findByHandle(String handle);

    Optional<NetworkAccount> findByLocalUserId(Long localUserId);

    List<NetworkAccount> findAllByOrderByLocalUserIdAsc();
}
