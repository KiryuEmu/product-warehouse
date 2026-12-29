package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkOutgoing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NetworkOutgoingRepository extends JpaRepository<NetworkOutgoing, Long> {

    Optional<NetworkOutgoing> findByTransferId(String transferId);

    List<NetworkOutgoing> findAllByOrderByCreatedAtDesc();
}
