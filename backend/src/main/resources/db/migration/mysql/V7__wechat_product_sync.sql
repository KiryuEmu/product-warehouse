-- MySQL 8.0 counterpart of the PostgreSQL V7 migration.
ALTER TABLE product ADD COLUMN wechat_info JSON NULL AFTER promo_video_url;
UPDATE product SET wechat_info = JSON_OBJECT() WHERE wechat_info IS NULL;
ALTER TABLE product MODIFY COLUMN wechat_info JSON NOT NULL;

ALTER TABLE product_listing ADD COLUMN sku_map JSON NULL;
ALTER TABLE product_listing ADD COLUMN last_synced_at DATETIME(6) NULL;
ALTER TABLE product_listing ADD COLUMN last_sync_action VARCHAR(32) NULL;
ALTER TABLE product_listing ADD COLUMN last_sync_error VARCHAR(1000) NULL;
