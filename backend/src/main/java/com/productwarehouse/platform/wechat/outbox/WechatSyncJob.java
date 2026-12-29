package com.productwarehouse.platform.wechat.outbox;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A product save that still has to be reflected on WeChat. The row commits with the local
 * product edit, so a worker crash or temporary WeChat outage cannot silently lose the sync.
 */
@Entity
@Table(name = "wechat_sync_job",
        uniqueConstraints = @UniqueConstraint(name = "uk_wechat_sync_job_no", columnNames = "job_no"),
        indexes = {
                @Index(name = "idx_wechat_sync_job_due", columnList = "status,next_run_at"),
                @Index(name = "idx_wechat_sync_job_product", columnList = "product_id,id")
        })
@Getter
@Setter
@NoArgsConstructor
public class WechatSyncJob extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_no", nullable = false, length = 64)
    private String jobNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WechatSyncJobStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_run_at", nullable = false)
    private Instant nextRunAt;

    /** Lease expiry prevents a job left RUNNING by a crashed process from being lost forever. */
    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Version
    private Long version;
}
