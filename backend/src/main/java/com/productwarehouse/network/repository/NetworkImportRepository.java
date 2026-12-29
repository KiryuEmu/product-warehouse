package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkImport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NetworkImportRepository extends JpaRepository<NetworkImport, Long> {

    Optional<NetworkImport> findByTransferIdAndProductUid(String transferId, String productUid);

    List<NetworkImport> findByTransferId(String transferId);
}
