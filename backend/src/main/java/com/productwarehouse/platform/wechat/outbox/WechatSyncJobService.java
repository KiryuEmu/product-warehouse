package com.productwarehouse.platform.wechat.outbox;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.publish.entity.ProductListing;
import com.productwarehouse.publish.repository.ProductListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Creates durable sync intents and exposes their read-only status. */
@Service
@RequiredArgsConstructor
public class WechatSyncJobService {

    private final WechatSyncJobRepository jobRepository;
    private final ProductListingRepository listingRepository;
    private final AppProperties properties;

    public boolean isAsyncEnabled() {
        String mode = properties.getWechat().getSyncMode();
        if ("ASYNC".equalsIgnoreCase(mode)) {
            return true;
        }
        if ("SYNC".equalsIgnoreCase(mode)) {
            return false;
        }
        throw new IllegalStateException("app.wechat.sync-mode 仅支持 ASYNC 或 SYNC");
    }

    /** Must participate in the caller's product transaction so both rows commit or roll back together. */
    @Transactional
    public void enqueue(Long productId) {
        WechatSyncJob job = new WechatSyncJob();
        job.setJobNo(UUID.randomUUID().toString());
        job.setProductId(productId);
        job.setStatus(WechatSyncJobStatus.PENDING);
        job.setAttempts(0);
        // Match DATETIME(6): rounding up a sub-microsecond Instant can make a brand-new job temporarily not due.
        job.setNextRunAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        jobRepository.save(job);
    }

    public boolean hasActiveJobs(Long productId) {
        return jobRepository.countByProductIdAndStatusIn(productId,
                List.of(WechatSyncJobStatus.PENDING, WechatSyncJobStatus.RUNNING)) > 0;
    }

    @Transactional(readOnly = true)
    public WechatSyncStatusResponse statusFor(Long productId) {
        List<WechatSyncJob> jobs = jobRepository.findByProductIdOrderByIdDesc(productId);
        List<ProductListing> listings = listingRepository.findByProductId(productId);
        return WechatSyncStatusResponse.of(isAsyncEnabled() ? "ASYNC" : "SYNC", jobs, listings);
    }

    /**
     * Reopens only the latest exhausted job. PENDING/RUNNING jobs are never duplicated;
     * callers must check that the user may manage the product before invoking this method.
     */
    @Transactional
    public WechatSyncStatusResponse retryFailed(Long productId) {
        if (!isAsyncEnabled()) {
            throw BusinessException.conflict("当前未启用异步微信同步，无需重试同步任务");
        }
        List<WechatSyncJob> jobs = jobRepository.findByProductIdForUpdate(productId);
        if (jobs.isEmpty()) {
            throw BusinessException.conflict("尚未找到可重试的微信同步任务，请先保存商品");
        }
        boolean active = jobs.stream().anyMatch(job ->
                job.getStatus() == WechatSyncJobStatus.PENDING
                        || job.getStatus() == WechatSyncJobStatus.RUNNING);
        if (active) {
            throw BusinessException.conflict("微信同步任务正在排队或执行中，请等待完成");
        }
        WechatSyncJob latest = jobs.get(0);
        if (latest.getStatus() != WechatSyncJobStatus.FAILED) {
            throw BusinessException.conflict("仅失败的微信同步任务可以重试");
        }
        latest.setStatus(WechatSyncJobStatus.PENDING);
        latest.setAttempts(0);
        latest.setNextRunAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        latest.setLeaseUntil(null);
        latest.setFinishedAt(null);
        latest.setLastError(null);
        jobRepository.saveAndFlush(latest);
        List<ProductListing> listings = listingRepository.findByProductId(productId);
        return WechatSyncStatusResponse.of("ASYNC", jobs, listings);
    }
}
