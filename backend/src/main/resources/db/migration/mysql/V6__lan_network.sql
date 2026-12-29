-- PW-LAN backend integration (MySQL 8.4). Provided alongside the PostgreSQL migration;
-- MySQL execution is not part of the current verification environment.

ALTER TABLE product ADD COLUMN network_uid VARCHAR(36);
ALTER TABLE product ADD COLUMN origin_node_id VARCHAR(64);
ALTER TABLE product ADD COLUMN origin_node_name VARCHAR(120);
ALTER TABLE product ADD COLUMN origin_product_uid VARCHAR(64);
ALTER TABLE product ADD COLUMN origin_product_no VARCHAR(64);
ALTER TABLE product ADD COLUMN received_transfer_id VARCHAR(36);
ALTER TABLE product ADD COLUMN received_at DATETIME(6);
ALTER TABLE product ADD CONSTRAINT uk_product_network_uid UNIQUE (network_uid);
CREATE INDEX idx_product_origin ON product (origin_node_id, origin_product_uid);

CREATE TABLE network_account (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    network_uid     VARCHAR(64)  NOT NULL,
    handle          VARCHAR(128) NOT NULL,
    username        VARCHAR(64)  NOT NULL,
    display_name    VARCHAR(120) NOT NULL,
    home_node_id    VARCHAR(64)  NOT NULL,
    home_node_code  VARCHAR(32)  NOT NULL,
    home_node_name  VARCHAR(120),
    role            VARCHAR(32)  NOT NULL,
    parent_uid      VARCHAR(64),
    status          VARCHAR(16)  NOT NULL,
    record_version  BIGINT,
    updated_at      DATETIME(6),
    local_user_id   BIGINT       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_network_account_uid UNIQUE (network_uid),
    CONSTRAINT uk_network_account_handle UNIQUE (handle),
    CONSTRAINT uk_network_account_local_user UNIQUE (local_user_id),
    CONSTRAINT fk_network_account_local_user FOREIGN KEY (local_user_id) REFERENCES sys_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_account_parent ON network_account (parent_uid);

CREATE TABLE network_transfer_out (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    transfer_id       VARCHAR(36)  NOT NULL,
    target_node_id    VARCHAR(64)  NOT NULL,
    target_node_code  VARCHAR(32),
    target_node_name  VARCHAR(120),
    actor_uid         VARCHAR(64)  NOT NULL,
    actor_handle      VARCHAR(128),
    product_count     INTEGER      NOT NULL DEFAULT 0,
    product_titles    VARCHAR(4000),
    note              VARCHAR(500),
    status            VARCHAR(20)  NOT NULL,
    last_error        VARCHAR(1000),
    manifest_hash     VARCHAR(128),
    created_at        DATETIME(6)  NOT NULL,
    updated_at        DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_network_transfer_out_transfer UNIQUE (transfer_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_transfer_out_created ON network_transfer_out (created_at);

CREATE TABLE network_import (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    transfer_id       VARCHAR(36)  NOT NULL,
    product_uid       VARCHAR(64)  NOT NULL,
    origin_node_id    VARCHAR(64)  NOT NULL,
    content_hash      VARCHAR(100),
    local_product_id  BIGINT       NOT NULL,
    imported_by       VARCHAR(128) NOT NULL,
    imported_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_network_import_transfer_product UNIQUE (transfer_id, product_uid),
    CONSTRAINT fk_network_import_local_product FOREIGN KEY (local_product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_import_product ON network_import (local_product_id);

CREATE TABLE network_audit_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    occurred_at   DATETIME(6)  NOT NULL,
    actor_uid     VARCHAR(64),
    actor_handle  VARCHAR(128),
    action        VARCHAR(48)  NOT NULL,
    target        VARCHAR(200),
    detail        VARCHAR(1000),
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_audit_time ON network_audit_log (occurred_at);
