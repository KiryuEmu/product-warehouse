package com.productwarehouse.platform.wechat.outbox;

import com.productwarehouse.publish.entity.ProductListing;

import java.time.Instant;
import java.util.List;

/**
 * Read-only visibility for an asynchronous draft sync. It contains state and error text only;
 * credentials, tokens and request payloads are intentionally never included.
 */
public record WechatSyncStatusResponse(
        String mode,
        String state,
        JobView latestJob,
        List<ShopSyncState> shops
) {
    public record JobView(
            Long id,
            String jobNo,
            String status,
            int attempts,
            Instant nextRunAt,
            Instant lastAttemptAt,
            Instant finishedAt,
            String lastError
    ) {
    }

    public record ShopSyncState(
            Long shopId,
            String platformProductId,
            String status,
            String lastSyncAction,
            Instant lastSyncedAt,
            String lastSyncError
    ) {
    }

    public static WechatSyncStatusResponse of(String mode, List<WechatSyncJob> jobs,
                                               List<ProductListing> listings) {
        WechatSyncJob latest = jobs.isEmpty() ? null : jobs.get(0);
        JobView job = latest == null ? null : new JobView(latest.getId(), latest.getJobNo(),
                latest.getStatus().name(), latest.getAttempts(), latest.getNextRunAt(),
                latest.getLastAttemptAt(), latest.getFinishedAt(), latest.getLastError());
        String state = latest == null ? "NONE" : switch (latest.getStatus()) {
            case PENDING -> "PENDING";
            case RUNNING -> "RUNNING";
            case SUCCEEDED -> "SYNCED";
            case FAILED -> "FAILED";
        };
        List<ShopSyncState> shops = listings.stream()
                .map(listing -> new ShopSyncState(listing.getShopId(), listing.getPlatformProductId(),
                        listing.getStatus() == null ? null : listing.getStatus().name(),
                        listing.getLastSyncAction(), listing.getLastSyncedAt(), listing.getLastSyncError()))
                .toList();
        return new WechatSyncStatusResponse(mode, state, job, shops);
    }
}
