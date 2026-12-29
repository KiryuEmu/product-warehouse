package com.productwarehouse.platform.wechat.outbox;

import com.productwarehouse.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/** Polls the durable outbox; safe to disable in tests or when a dedicated worker is used. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatSyncJobWorker {

    private final AppProperties properties;
    private final WechatSyncJobRepository jobRepository;
    private final WechatSyncJobProcessor processor;
    private final WechatSyncJobService jobService;

    @Scheduled(fixedDelayString = "${app.wechat.sync-poll-interval-ms:1000}",
            initialDelayString = "${app.wechat.sync-initial-delay-ms:1500}")
    public void poll() {
        AppProperties.WeChat config = properties.getWechat();
        if (!config.isSyncWorkerEnabled() || !jobService.isAsyncEnabled()) {
            return;
        }
        try {
            processor.recoverExpiredLeases();
            int batchSize = Math.max(1, config.getSyncBatchSize());
            List<WechatSyncJob> jobs = jobRepository.findByStatusAndNextRunAtLessThanEqualOrderByIdAsc(
                    WechatSyncJobStatus.PENDING, Instant.now(), PageRequest.of(0, batchSize));
            for (WechatSyncJob job : jobs) {
                try {
                    processor.process(job.getId());
                } catch (Exception ex) {
                    log.error("Unexpected error while processing WeChat sync job {}", job.getId(), ex);
                }
            }
        } catch (Exception ex) {
            log.error("Failed to poll WeChat sync outbox", ex);
        }
    }
}
