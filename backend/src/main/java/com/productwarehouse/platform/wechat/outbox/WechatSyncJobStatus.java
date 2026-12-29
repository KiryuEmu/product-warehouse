package com.productwarehouse.platform.wechat.outbox;

/** Lifecycle of one durable WeChat product-draft sync attempt chain. */
public enum WechatSyncJobStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED
}
