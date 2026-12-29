-- Phase 5: superior-to-subordinate shop binding (MySQL 8.4).
-- Fresh databases are seeded afterwards by DemoDataInitializer; already-seeded databases
-- receive the new permission and role grants here.

CREATE TABLE shop_distribution (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    shop_id       BIGINT       NOT NULL,
    from_user_id  BIGINT       NOT NULL,
    to_user_id    BIGINT       NOT NULL,
    note          VARCHAR(500) NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_shop_distribution_shop_to UNIQUE (shop_id, to_user_id),
    CONSTRAINT fk_shop_distribution_shop FOREIGN KEY (shop_id) REFERENCES shop (id) ON DELETE CASCADE,
    CONSTRAINT fk_shop_distribution_from_user FOREIGN KEY (from_user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_shop_distribution_to_user FOREIGN KEY (to_user_id) REFERENCES sys_user (id),
    KEY idx_shop_distribution_from_user (from_user_id),
    KEY idx_shop_distribution_to_user (to_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO sys_permission (code, name, module)
VALUES ('shop:distribute', '下发店铺给下辖成员', 'shop');

INSERT IGNORE INTO sys_role_permission (role_id, permission_code)
SELECT r.id, 'shop:distribute'
FROM sys_role r
WHERE r.code IN ('ADMIN', 'SUPERVISOR', 'TEAM_LEAD');
