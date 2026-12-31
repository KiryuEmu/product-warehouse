package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkShopImport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NetworkShopImportRepository extends JpaRepository<NetworkShopImport, Long> {

    Optional<NetworkShopImport> findByTransferIdAndShopKey(String transferId, String shopKey);

    List<NetworkShopImport> findByTransferId(String transferId);

    boolean existsByLocalShopId(Long localShopId);
}
