package com.productwarehouse.media.service;

import com.productwarehouse.media.dto.HotSearchItem;

import java.util.List;

/** Provider-neutral page returned by one open-platform search call. */
record HotSearchPage(List<HotSearchItem> items, String nextPageToken, boolean hasMore, Long total) {
}
