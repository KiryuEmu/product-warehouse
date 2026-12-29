package com.productwarehouse.platform.wechat.outbox;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface WechatSyncJobRepository extends JpaRepository<WechatSyncJob, Long> {

    List<WechatSyncJob> findByStatusAndNextRunAtLessThanEqualOrderByIdAsc(
            WechatSyncJobStatus status, Instant now, Pageable pageable);

    List<WechatSyncJob> findByStatusAndLeaseUntilBefore(WechatSyncJobStatus status, Instant now);

    List<WechatSyncJob> findByProductIdOrderByIdDesc(Long productId);

    /** Serializes manual retries and save-enqueue checks for one product. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from WechatSyncJob j where j.productId = :productId order by j.id desc")
    List<WechatSyncJob> findByProductIdForUpdate(@Param("productId") Long productId);

    long countByProductIdAndStatusIn(Long productId, Collection<WechatSyncJobStatus> statuses);

    void deleteByProductId(Long productId);
}
