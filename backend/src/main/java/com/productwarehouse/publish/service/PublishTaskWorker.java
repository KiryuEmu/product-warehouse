package com.productwarehouse.publish.service;

import com.productwarehouse.config.AppProperties;
import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.repository.PublishTaskRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Lightweight in-process worker. Tasks are durably stored in the database, so they survive restarts.
 * For larger scale, the same publish_task table can be consumed by an external worker or MQ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublishTaskWorker {

    private final AppProperties appProperties;
    private final PublishTaskRepository publishTaskRepository;
    private final PublishTaskProcessor publishTaskProcessor;

    @Scheduled(fixedDelayString = "${app.publish.poll-interval-ms:2000}",
            initialDelayString = "${app.publish.initial-delay-ms:5000}")
    public void poll() {
        AppProperties.Publish publish = appProperties.getPublish();
        if (!publish.isWorkerEnabled()) {
            return;
        }
        try {
            int batchSize = Math.max(1, publish.getBatchSize());
            List<PublishTask> dueTasks = publishTaskRepository
                    .findByStatusAndNextRunAtLessThanEqualOrderByIdAsc(TaskStatus.PENDING, Instant.now(),
                            PageRequest.of(0, batchSize));
            for (PublishTask task : dueTasks) {
                try {
                    publishTaskProcessor.process(task.getId());
                } catch (Exception ex) {
                    log.error("Unexpected error while processing publish task {}", task.getId(), ex);
                }
            }
        } catch (Exception ex) {
            log.error("Failed to poll due publish tasks", ex);
        }
    }
}
