-- Product Warehouse base schema (MySQL 8.4 compatible).
-- Business tables + RBAC. Demo data is seeded by DemoDataInitializer, not here.

CREATE TABLE sys_org (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    parent_id   BIGINT       NULL,
    name        VARCHAR(120) NOT NULL,
    path        VARCHAR(512) NOT NULL,
    sort_order  INT          NOT NULL DEFAULT 0,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_sys_org_path (path)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE sys_role (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(64)  NOT NULL,
    name        VARCHAR(120) NOT NULL,
    data_scope  VARCHAR(32)  NOT NULL,
    description VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_code UNIQUE (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE sys_permission (
    code   VARCHAR(100) NOT NULL,
    name   VARCHAR(120) NOT NULL,
    module VARCHAR(64)  NOT NULL,
    PRIMARY KEY (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(120) NOT NULL,
    org_id        BIGINT       NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_username UNIQUE (username),
    KEY idx_sys_user_org (org_id),
    CONSTRAINT fk_sys_user_org FOREIGN KEY (org_id) REFERENCES sys_org (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE sys_role_permission (
    role_id         BIGINT       NOT NULL,
    permission_code VARCHAR(100) NOT NULL,
    PRIMARY KEY (role_id, permission_code),
    CONSTRAINT fk_sys_role_permission_role FOREIGN KEY (role_id) REFERENCES sys_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_role_permission_perm FOREIGN KEY (permission_code) REFERENCES sys_permission (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE product (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    product_no        VARCHAR(64)  NOT NULL,
    title             VARCHAR(255) NOT NULL,
    subtitle          VARCHAR(255) NULL,
    category_name     VARCHAR(128) NULL,
    brand             VARCHAR(128) NULL,
    description       LONGTEXT     NULL,
    main_image_url    VARCHAR(1024) NULL,
    images            JSON         NOT NULL,
    attributes        JSON         NOT NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    source_platform   VARCHAR(32)  NULL,
    source_product_id VARCHAR(128) NULL,
    owner_id          BIGINT       NOT NULL,
    org_id            BIGINT       NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    created_at        DATETIME(6)  NOT NULL,
    updated_at        DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_product_no UNIQUE (product_no),
    KEY idx_product_org (org_id),
    KEY idx_product_owner (owner_id),
    KEY idx_product_status (status),
    CONSTRAINT fk_product_owner FOREIGN KEY (owner_id) REFERENCES sys_user (id),
    CONSTRAINT fk_product_org FOREIGN KEY (org_id) REFERENCES sys_org (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE product_sku (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    product_id BIGINT        NOT NULL,
    sku_code   VARCHAR(64)   NOT NULL,
    name       VARCHAR(255)  NOT NULL,
    price      DECIMAL(12,2) NOT NULL,
    stock      INT           NOT NULL,
    attributes JSON          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_product_sku_code UNIQUE (product_id, sku_code),
    CONSTRAINT fk_product_sku_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE shop (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    name             VARCHAR(120) NOT NULL,
    platform         VARCHAR(32)  NOT NULL,
    platform_shop_id VARCHAR(128) NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    remark           VARCHAR(500) NULL,
    owner_id         BIGINT       NOT NULL,
    org_id           BIGINT       NOT NULL,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_shop_platform_shop_id UNIQUE (platform, platform_shop_id),
    KEY idx_shop_org (org_id),
    KEY idx_shop_owner (owner_id),
    KEY idx_shop_platform (platform),
    CONSTRAINT fk_shop_owner FOREIGN KEY (owner_id) REFERENCES sys_user (id),
    CONSTRAINT fk_shop_org FOREIGN KEY (org_id) REFERENCES sys_org (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE publish_task (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    task_no             VARCHAR(64)   NOT NULL,
    type                VARCHAR(20)   NOT NULL,
    status              VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    product_id          BIGINT        NULL,
    shop_id             BIGINT        NOT NULL,
    product_title       VARCHAR(255)  NULL,
    shop_name           VARCHAR(120)  NULL,
    platform            VARCHAR(32)   NOT NULL,
    request_payload     JSON          NULL,
    result_message      VARCHAR(1000) NULL,
    platform_product_id VARCHAR(128)  NULL,
    attempts            INT           NOT NULL DEFAULT 0,
    max_attempts        INT           NOT NULL DEFAULT 3,
    next_run_at         DATETIME(6)   NOT NULL,
    started_at          DATETIME(6)   NULL,
    finished_at         DATETIME(6)   NULL,
    owner_id            BIGINT        NOT NULL,
    org_id              BIGINT        NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 0,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_publish_task_no UNIQUE (task_no),
    KEY idx_task_status_next_run (status, next_run_at),
    KEY idx_task_product_shop_status (product_id, shop_id, status),
    KEY idx_task_shop_created (shop_id, created_at),
    KEY idx_task_org (org_id),
    KEY idx_task_owner (owner_id),
    CONSTRAINT fk_publish_task_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT fk_publish_task_shop FOREIGN KEY (shop_id) REFERENCES shop (id),
    CONSTRAINT fk_publish_task_owner FOREIGN KEY (owner_id) REFERENCES sys_user (id),
    CONSTRAINT fk_publish_task_org FOREIGN KEY (org_id) REFERENCES sys_org (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE product_listing (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    product_id          BIGINT       NOT NULL,
    shop_id             BIGINT       NOT NULL,
    platform_product_id VARCHAR(128) NULL,
    status              VARCHAR(20)  NOT NULL,
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_listing_shop_product UNIQUE (shop_id, product_id),
    KEY idx_listing_product (product_id),
    CONSTRAINT fk_listing_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT fk_listing_shop FOREIGN KEY (shop_id) REFERENCES shop (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
