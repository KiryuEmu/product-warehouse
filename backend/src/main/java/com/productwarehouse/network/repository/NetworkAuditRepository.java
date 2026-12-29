package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NetworkAuditRepository extends JpaRepository<NetworkAudit, Long> {

    List<NetworkAudit> findTop100ByOrderByOccurredAtDesc();
}
