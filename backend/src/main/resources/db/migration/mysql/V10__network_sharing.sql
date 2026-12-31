-- PW-LAN v0.25.0: shop and member directory sharing (MySQL 8.4).
-- transfer_out keeps its legacy product_count/product_titles column names for compatibility;
-- package_kind tells the UI how to label them.

ALTER TABLE network_transfer_out ADD COLUMN package_kind VARCHAR(16) NOT NULL DEFAULT 'PRODUCT';

CREATE TABLE network_shop_import (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    transfer_id     VARCHAR(36)  NOT NULL,
    shop_key        VARCHAR(64)  NOT NULL,
    origin_node_id  VARCHAR(64)  NOT NULL,
    content_hash    VARCHAR(100),
    local_shop_id   BIGINT       NOT NULL,
    imported_by     VARCHAR(128) NOT NULL,
    imported_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_network_shop_import_transfer_shop UNIQUE (transfer_id, shop_key),
    CONSTRAINT fk_network_shop_import_local_shop FOREIGN KEY (local_shop_id) REFERENCES shop (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_shop_import_shop ON network_shop_import (local_shop_id);

-- Read-only directory cards only: no FK to sys_user / sys_role and no credential columns.
CREATE TABLE network_shared_member (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    transfer_id       VARCHAR(36)  NOT NULL,
    member_key        VARCHAR(64)  NOT NULL,
    handle            VARCHAR(128) NOT NULL,
    display_name      VARCHAR(120) NOT NULL,
    role              VARCHAR(32),
    home_node_code    VARCHAR(32),
    home_node_name    VARCHAR(120),
    org_name          VARCHAR(120),
    parent_handle     VARCHAR(128),
    status            VARCHAR(16),
    origin_node_id    VARCHAR(64),
    origin_node_name  VARCHAR(120),
    shared_by         VARCHAR(128),
    imported_by       VARCHAR(128) NOT NULL,
    imported_at       DATETIME(6)  NOT NULL,
    content_hash      VARCHAR(100),
    PRIMARY KEY (id),
    CONSTRAINT uk_network_shared_member_transfer_key UNIQUE (transfer_id, member_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_network_shared_member_key ON network_shared_member (member_key);
