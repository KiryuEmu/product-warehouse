-- Phase 2: reporting-line accounts and superior-to-subordinate product distribution (MySQL 8.4).
-- Safe on a fresh database (tables are empty; DemoDataInitializer seeds afterwards) and on an
-- already-seeded database (backfills the demo hierarchy and the new permissions).

ALTER TABLE sys_user ADD COLUMN parent_id BIGINT NULL;
ALTER TABLE sys_user ADD CONSTRAINT fk_sys_user_parent FOREIGN KEY (parent_id) REFERENCES sys_user (id);
CREATE INDEX idx_sys_user_parent ON sys_user (parent_id);

CREATE TABLE product_distribution (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    product_id    BIGINT       NOT NULL,
    from_user_id  BIGINT       NOT NULL,
    to_user_id    BIGINT       NOT NULL,
    note          VARCHAR(500) NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_distribution_product_to UNIQUE (product_id, to_user_id),
    CONSTRAINT fk_distribution_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE CASCADE,
    CONSTRAINT fk_distribution_from_user FOREIGN KEY (from_user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_distribution_to_user FOREIGN KEY (to_user_id) REFERENCES sys_user (id),
    KEY idx_distribution_from_user (from_user_id),
    KEY idx_distribution_to_user (to_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

UPDATE sys_role SET name = '主管', data_scope = 'TEAM_SUBTREE',
    description = '管理本人及下辖汇报链的数据，可添加组长'
WHERE code = 'SUPERVISOR';
UPDATE sys_role SET name = '组长', data_scope = 'TEAM_SUBTREE',
    description = '管理本人及下辖组员的数据，可添加组员'
WHERE code = 'TEAM_LEAD';
UPDATE sys_role SET description = '只能查看和操作自己的、以及上级下发的商品'
WHERE code = 'MEMBER';

INSERT IGNORE INTO sys_permission (code, name, module) VALUES
    ('product:distribute', '下发商品给下辖成员', 'product'),
    ('user:create', '添加下级账号', 'identity'),
    ('user:manage', '启用或停用下辖账号', 'identity');

INSERT IGNORE INTO sys_role_permission (role_id, permission_code)
SELECT r.id, p.code
FROM sys_role r
CROSS JOIN sys_permission p
WHERE r.code IN ('ADMIN', 'SUPERVISOR', 'TEAM_LEAD')
  AND p.code IN ('product:distribute', 'user:read', 'user:create', 'user:manage');

INSERT IGNORE INTO sys_user (username, password_hash, display_name, org_id, status, parent_id, created_at, updated_at)
SELECT 'leader2', l.password_hash, '二组组长', g.id, 'ACTIVE', s.id, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
FROM sys_user l
JOIN sys_user s ON s.username = 'supervisor'
JOIN sys_org g ON g.name = '店铺二组'
WHERE l.username = 'leader';

INSERT IGNORE INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON r.code = 'TEAM_LEAD'
WHERE u.username = 'leader2';

UPDATE sys_user u JOIN sys_user p ON p.username = 'admin'
SET u.parent_id = p.id WHERE u.username = 'supervisor' AND u.parent_id IS NULL;
UPDATE sys_user u JOIN sys_user p ON p.username = 'supervisor'
SET u.parent_id = p.id WHERE u.username IN ('leader', 'leader2') AND u.parent_id IS NULL;
UPDATE sys_user u JOIN sys_user p ON p.username = 'leader'
SET u.parent_id = p.id WHERE u.username = 'member' AND u.parent_id IS NULL;
UPDATE sys_user u JOIN sys_user p ON p.username = 'leader2'
SET u.parent_id = p.id WHERE u.username = 'member2' AND u.parent_id IS NULL;

INSERT IGNORE INTO product_distribution (product_id, from_user_id, to_user_id, note, created_at, updated_at)
SELECT p.id, f.id, t.id, '演示：上级下发', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)
FROM product p
JOIN sys_user f ON f.username = 'leader'
JOIN sys_user t ON t.username = 'member'
WHERE p.product_no = 'P-DEMO-0001';
