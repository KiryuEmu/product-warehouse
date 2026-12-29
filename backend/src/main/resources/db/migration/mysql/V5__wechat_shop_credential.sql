-- Per-shop WeChat Shop stable-token credentials (MySQL 8.4).
-- Secrets are AES-256-GCM envelopes produced by the application; plaintext is never stored.

CREATE TABLE shop_wechat_credential (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    shop_id              BIGINT       NOT NULL,
    app_id               VARCHAR(64)  NOT NULL,
    app_secret_cipher    TEXT         NOT NULL,
    access_token_cipher  TEXT         NOT NULL,
    token_expires_at     DATETIME(6)  NOT NULL,
    verified_at          DATETIME(6)  NOT NULL,
    created_at           DATETIME(6)  NOT NULL,
    updated_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_shop_wechat_credential_shop UNIQUE (shop_id),
    CONSTRAINT fk_shop_wechat_credential_shop FOREIGN KEY (shop_id) REFERENCES shop (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
