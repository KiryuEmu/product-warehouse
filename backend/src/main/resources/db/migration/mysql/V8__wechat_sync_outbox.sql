-- MySQL 8.0 counterpart of the PostgreSQL V8 migration.
CREATE TABLE wechat_sync_job (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    job_no          VARCHAR(64)   NOT NULL,
    product_id      BIGINT        NOT NULL,
    status          VARCHAR(16)   NOT NULL,
    attempts        INT           NOT NULL DEFAULT 0,
    next_run_at     DATETIME(6)   NOT NULL,
    lease_until     DATETIME(6)   NULL,
    last_attempt_at DATETIME(6)   NULL,
    finished_at     DATETIME(6)   NULL,
    last_error      VARCHAR(1000) NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_wechat_sync_job_no UNIQUE (job_no),
    KEY idx_wechat_sync_job_due (status, next_run_at),
    KEY idx_wechat_sync_job_product (product_id, id),
    CONSTRAINT fk_wechat_sync_job_product FOREIGN KEY (product_id)
        REFERENCES product (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
