-- Synthetic rich data for the isolated PostgreSQL test database (never run against the real legacy database).
-- Covers every v0.24.1 business table with IDs above the baseline seed range, nullable and NOT NULL columns,
-- JSONB (nested objects/arrays, unicode, quotes, numbers, booleans, nulls), NUMERIC(12,2), microseconds and
-- non-UTC offsets in TIMESTAMPTZ, TEXT with newlines/emoji, and unique keys. All credentials below are fake.
BEGIN;

-- sys_org: child organisation exercising the self-referencing parent_id foreign key.
INSERT INTO sys_org (id, parent_id, name, path, sort_order, created_at, updated_at) VALUES
 (100, 1, '迁移测试分部 🚀', '/1/100/', 5, '2024-02-29 23:59:59.123456+08:00', '2025-06-30 18:00:00.000001-05:00');

-- sys_user: parent_id points at the existing baseline user 1, org_id points at the new org 100.
INSERT INTO sys_user (id, username, password_hash, display_name, org_id, status, created_at, updated_at, parent_id) VALUES
 (100, 'mig_tester', '$2a$10$migration.fixture.not.a.real.hash', '迁移 测试员', 100, 'ACTIVE',
  '2024-02-29 23:59:59.123456+08:00', '2025-06-30 18:00:00.000001-05:00', 1);

-- sys_user_role / sys_role_permission: composite primary keys + foreign keys.
-- ON CONFLICT keeps this fixture safe to apply on a fresh clone of the baseline data (some grants already exist).
INSERT INTO sys_user_role (user_id, role_id) VALUES (100, (SELECT MIN(id) FROM sys_role)) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_permission (role_id, permission_code)
 SELECT (SELECT MIN(id) FROM sys_role), code FROM sys_permission WHERE code IN ('product:read', 'product:distribute', 'shop:distribute') ON CONFLICT DO NOTHING;

-- shop + shop_distribution + shop_wechat_credential.
INSERT INTO shop (id, name, platform, platform_shop_id, status, remark, owner_id, org_id, version, created_at, updated_at) VALUES
 (100, '旗舰店 🛍️ "quoted"', 'WECHAT_SHOP', 'shop-0001', 'ACTIVE', E'第一行备注\n第二行\t带制表符 "引号" \\ 反斜杠 😀', 1, 100, 7,
  '2025-01-15 08:30:00.654321+05:30', '2025-01-15 03:00:00.000002+00:00');
INSERT INTO shop (id, name, platform, platform_shop_id, status, remark, owner_id, org_id, version, created_at, updated_at) VALUES
 (101, '备用空备注店铺', 'WECHAT_SHOP', NULL, 'ACTIVE', NULL, 1, 100, 0, '2025-01-16 00:00:00.000000+00:00', '2025-01-16 00:00:00.000000+00:00');
INSERT INTO shop_distribution (id, shop_id, from_user_id, to_user_id, note, created_at, updated_at) VALUES
 (100, 100, 1, 100, '店铺分配 → 测试员', '2025-02-01 00:00:00.000001+00:00', '2025-02-01 00:00:00.000001+00:00');
INSERT INTO shop_wechat_credential (id, shop_id, app_id, app_secret_cipher, access_token_cipher, token_expires_at, verified_at, created_at, updated_at) VALUES
 (100, 100, 'wx_mig_test_app', 'ENC[v1:not-a-real-secret:fixture-only]', 'ENC[token:fixture-only]',
  '2025-03-01 12:00:00.500000+08:00', '2025-02-20 09:15:00.250000+08:00', '2025-02-20 09:00:00.000000+08:00', '2025-02-20 09:15:00.250000+08:00');

-- product: every JSONB column, long TEXT with newlines/quotes/emoji, NULLs in nullable columns, microseconds.
INSERT INTO product (id, product_no, title, subtitle, category_name, brand, description, main_image_url, images, attributes,
 status, source_platform, source_product_id, owner_id, org_id, version, created_at, updated_at,
 listing_title, listing_quantity, stock_code, promo_video_url, platform_specs, network_uid, origin_node_id, origin_node_name,
 origin_product_uid, origin_product_no, received_transfer_id, received_at, wechat_info, listing_platform) VALUES
 (100, 'P-MIG-0100', '迁移测试商品 🧪', '副标题 / with "quotes"', '测试类目', 'BrandX',
  $txt$第一段：中文、emoji 🧪🚀、单引号 '、双引号 "、反斜杠 \、百分号 100%、分号;
第二段：JSON-like {"a": 1, "b": [true, false, null]}, HTML <b>not markup</b>, 制表符	结束。$txt$,
  'https://example.invalid/img/main.png?a=1&b=2', '[{"url":"https://example.invalid/a.png","sort":1},{"url":"https://example.invalid/b.png","sort":2}]',
  '{"color":"红/黑","size":["S","M","L"],"weight":0.123456789,"nullField":null,"flag":true,"quote":"he said \"hi\"","中文键":"值","emoji":"🧪"}',
  'ACTIVE', 'MANUAL', NULL, 1, 100, 3, '2025-04-05 06:07:08.123456+00:00', '2025-04-05 14:07:08.654321+08:00',
  '【测试】迁移商品', 3, 'STK-0100', NULL, '{"specA":{"v":"1"},"specB":["x","y"]}', NULL, NULL, NULL, NULL, NULL, NULL, NULL,
  '{"productId":"wx-prod-1","skus":[{"id":"s1","price":19.90}],"nested":{"中文键":"值","emoji":"🧪"}}', 'WECHAT_SHOP');

INSERT INTO product_sku (id, product_id, sku_code, name, price, stock, attributes) VALUES
 (100, 100, 'SKU-红-001', '规格 A / 红色', 9876543210.99, 42, '{"color":"红","weight":0.50,"tags":["热销","new"],"note":null}'),
 (101, 100, 'SKU-B-002', '规格 B / 蓝色', 0.01, 0, '{}'),
 (102, 100, 'SKU-C-003', '规格 C / 清仓', 0.00, 2147483647, '{"clearance":true,"ratio":-0.125}');

INSERT INTO product_distribution (id, product_id, from_user_id, to_user_id, note, created_at, updated_at) VALUES
 (100, 100, 1, 100, '商品分配 ✨', '2025-04-06 00:00:00.000001+00:00', '2025-04-06 00:00:00.000001+00:00');

INSERT INTO publish_task (id, task_no, type, status, product_id, shop_id, product_title, shop_name, platform, request_payload,
 result_message, platform_product_id, attempts, max_attempts, next_run_at, started_at, finished_at, owner_id, org_id, version, created_at, updated_at) VALUES
 (100, 'T-MIG-0100', 'PUBLISH', 'FAILED', 100, 100, '迁移测试商品 🧪', '旗舰店 🛍️ "quoted"', 'WECHAT_SHOP',
  '{"action":"publish","payload":{"title":"带\"引号\"的标题","stock":42,"price":19.9,"nested":{"k":[1,2,3]}}}',
  '模拟失败：平台返回 {"code":500,"message":"fixture error"}', NULL, 3, 5,
  '2025-04-07 01:02:03.000004+00:00', '2025-04-07 01:02:04.000005+00:00', '2025-04-07 01:02:05.000006+00:00', 1, 100, 2,
  '2025-04-07 01:00:00.000000+00:00', '2025-04-07 01:02:05.000006+00:00');

INSERT INTO product_listing (id, product_id, shop_id, platform_product_id, status, created_at, updated_at, sku_map, last_synced_at, last_sync_action, last_sync_error) VALUES
 (100, 100, 100, 'wx-listing-100', 'SYNCED', '2025-04-08 00:00:00.111111+00:00', '2025-04-08 12:00:00.222222+08:00',
  '{"SKU-红-001":"wx-sku-1","SKU-B-002":"wx-sku-2","SKU-C-003":null}', '2025-04-08 04:00:00.333333+00:00', 'SYNC', NULL),
 (101, 100, 101, 'wx-listing-101', 'PENDING', '2025-04-09 00:00:00.000000+00:00', '2025-04-09 00:00:00.000000+00:00', NULL, NULL, NULL, NULL);

INSERT INTO network_account (id, network_uid, handle, username, display_name, home_node_id, home_node_code, home_node_name, role, parent_uid, status, record_version, updated_at, local_user_id) VALUES
 (100, 'NET-UID-0001', '@mig_tester', 'tester', '测试节点', 'node-1', 'NODE01', '总部节点', 'MEMBER', NULL, 'ACTIVE', 9, '2025-05-01 01:01:01.010101+00:00', 100);

INSERT INTO network_audit_log (id, occurred_at, actor_uid, actor_handle, action, target, detail) VALUES
 (100, '2025-05-02 02:02:02.020202+00:00', 'NET-UID-0001', '@mig_tester', 'PRODUCT_RECEIVED', 'product:100', '收到商品 "迁移测试商品 🧪"；来源节点 node-1'),
 (101, '2025-05-02 02:02:03.000000+00:00', 'NET-UID-0001', '@mig_tester', 'PRODUCT_FAILED', 'product:999', NULL);

INSERT INTO network_transfer_out (id, transfer_id, target_node_id, target_node_code, target_node_name, actor_uid, actor_handle, product_count, product_titles, note, status, last_error, manifest_hash, created_at, updated_at) VALUES
 (100, '11111111-2222-4333-8444-555555555555', 'node-2', 'NODE02', '分支节点', 'NET-UID-0001', '@mig_tester', 1, '迁移测试商品 🧪', '外发备注', 'COMPLETED', NULL,
  'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', '2025-05-03 03:03:03.030303+00:00', '2025-05-03 03:04:03.030303+00:00'),
 (101, '22222222-3333-4444-8555-666666666666', 'node-3', NULL, NULL, 'NET-UID-0001', NULL, 0, NULL, NULL, 'FAILED', '目标节点离线', NULL,
  '2025-05-04 04:04:04.040404+00:00', '2025-05-04 04:05:04.040404+00:00');

INSERT INTO network_import (id, transfer_id, product_uid, origin_node_id, content_hash, local_product_id, imported_by, imported_at) VALUES
 (100, '11111111-2222-4333-8444-555555555555', 'NET-PROD-0001', 'node-1', 'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb', 100, 'NET-UID-0001', '2025-05-05 05:05:05.050505+00:00');

INSERT INTO wechat_sync_job (id, job_no, product_id, status, attempts, next_run_at, lease_until, last_attempt_at, finished_at, last_error, version, created_at, updated_at) VALUES
 (100, 'JOB-MIG-0100', 100, 'PENDING', 2, '2025-06-01 00:00:00.000001+00:00', NULL, '2025-05-31 23:59:59.000002+00:00', NULL, NULL, 4,
  '2025-05-31 23:00:00.000000+00:00', '2025-05-31 23:59:59.000002+00:00');

COMMIT;
