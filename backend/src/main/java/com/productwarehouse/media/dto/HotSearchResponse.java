package com.productwarehouse.media.dto;

import java.time.Instant;
import java.util.List;

/** A page of keyword search results; the tokens are opaque client values. */
public record HotSearchResponse(
        String searchId,
        String platform,
        String keyword,
        List<HotSearchItem> items,
        String nextPageToken,
        boolean hasMore,
        Long total,
        List<String> warnings,
        Instant fetchedAt) {
}
