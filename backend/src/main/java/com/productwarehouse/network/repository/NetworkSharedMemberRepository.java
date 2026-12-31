package com.productwarehouse.network.repository;

import com.productwarehouse.network.entity.NetworkSharedMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NetworkSharedMemberRepository extends JpaRepository<NetworkSharedMember, Long> {

    Optional<NetworkSharedMember> findByTransferIdAndMemberKey(String transferId, String memberKey);

    List<NetworkSharedMember> findByTransferIdOrderByImportedAtDesc(String transferId);

    List<NetworkSharedMember> findAllByOrderByImportedAtDesc();
}
