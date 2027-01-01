package com.productwarehouse.platform.wechat.outbox;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.platform.wechat.WeChatProductSyncService;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.repository.ProductRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Executes one outbox attempt. Claiming, the remote sync, and recording the outcome are
 * separate transactions so a WeChat failure never rolls back the user's warehouse edit or
 * the retry bookkeeping. This is at-least-once delivery; WeChat remains the source of truth
 * for remote product ids and listing status.
 */
@Slf4j
@Service
public class WechatSyncJobProcessor {

    private final WechatSyncJobRepository jobRepository;
    private final ProductRepository productRepository;
    private final WeChatProductSyncService wechatProductSyncService;
    private final AppProperties properties;
    private final TransactionTemplate transactions;

    public WechatSyncJobProcessor(WechatSyncJobRepository jobRepository,
                                  ProductRepository productRepository,
                                  WeChatProductSyncService wechatProductSyncService,
                                  AppProperties properties,
                                  PlatformTransactionManager transactionManager) {
        this.jobRepository = jobRepository;
        this.productRepository = productRepository;
        this.wechatProductSyncService = wechatProductSyncService;
        this.properties = properties;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** @return true when this call claimed and executed the job, false when it was not due/owned. */
    public boolean process(Long jobId) {
        Claimed claimed = transactions.execute(status -> claim(jobId));
        if (claimed == null) {
            return false;
        }
        try {
            transactions.executeWithoutResult(status -> {
                Product product = productRepository.findById(claimed.productId())
                        .orElseThrow(() -> new PlatformApiException("本地商品已不存在，取消本次微信同步"));
                wechatProductSyncService.syncOnSave(product);
            });
            recordSuccess(jobId);
        } catch (Exception ex) {
            String message = rootMessage(ex);
            log.warn("WeChat async sync failed (job={}, product={}, attempt={}): {}",
                    jobId, claimed.productId(), claimed.attempts(), message);
            recordFailure(jobId, message);
        }
        return true;
    }

    private Claimed claim(Long jobId) {
        WechatSyncJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != WechatSyncJobStatus.PENDING
                || job.getNextRunAt().isAfter(Instant.now())) {
            return null;
        }
        int attempts = job.getAttempts() + 1;
        // DATETIME(6) stores microseconds; never round a scheduled/lease instant upward.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        job.setStatus(WechatSyncJobStatus.RUNNING);
        job.setAttempts(attempts);
        job.setLastAttemptAt(now);
        job.setLeaseUntil(now.plusSeconds(Math.max(30, properties.getWechat().getSyncLeaseSeconds())));
        jobRepository.saveAndFlush(job);
        return new Claimed(job.getProductId(), attempts);
    }

    private void recordSuccess(Long jobId) {
        transactions.executeWithoutResult(status -> jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(WechatSyncJobStatus.SUCCEEDED);
            job.setLeaseUntil(null);
            job.setFinishedAt(Instant.now());
            job.setLastError(null);
            jobRepository.save(job);
        }));
    }

    private void recordFailure(Long jobId, String message) {
        transactions.executeWithoutResult(status -> jobRepository.findById(jobId).ifPresent(job -> {
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
            job.setLeaseUntil(null);
            job.setLastError(message);
            if (job.getAttempts() >= Math.max(1, properties.getWechat().getSyncMaxAttempts())) {
                job.setStatus(WechatSyncJobStatus.FAILED);
                job.setFinishedAt(now);
            } else {
                job.setStatus(WechatSyncJobStatus.PENDING);
                long base = Math.max(1, properties.getWechat().getSyncRetryBackoffSeconds());
                long multiplier = 1L << Math.min(Math.max(0, job.getAttempts() - 1), 6);
                job.setNextRunAt(now.plusSeconds(Math.min(base * multiplier, 1800)));
            }
            jobRepository.save(job);
        }));
    }

    /** Called by the poller when a worker crashed after claiming a row. */
    public void recoverExpiredLeases() {
        transactions.executeWithoutResult(status -> {
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
            for (WechatSyncJob job : jobRepository.findByStatusAndLeaseUntilBefore(
                    WechatSyncJobStatus.RUNNING, now)) {
                job.setLeaseUntil(null);
                job.setLastError("同步任务执行超时或进程中断，已重新排队");
                if (job.getAttempts() >= Math.max(1, properties.getWechat().getSyncMaxAttempts())) {
                    job.setStatus(WechatSyncJobStatus.FAILED);
                    job.setFinishedAt(now);
                } else {
                    job.setStatus(WechatSyncJobStatus.PENDING);
                    job.setNextRunAt(now);
                }
                jobRepository.save(job);
            }
        });
    }

    private static String rootMessage(Throwable error) {
        Throwable cursor = error;
        while (cursor.getCause() != null && cursor.getCause() != cursor
                && (cursor.getMessage() == null || cursor.getMessage().isBlank())) {
            cursor = cursor.getCause();
        }
        String message = cursor.getMessage();
        if (message == null || message.isBlank()) {
            message = "微信小店同步异常（" + cursor.getClass().getSimpleName() + "）";
        }
        return message.length() <= 1000 ? message : message.substring(0, 1000);
    }

    private record Claimed(Long productId, int attempts) {
    }
}
