-- WeChat Shop product information and real synchronization metadata.
ALTER TABLE product ADD COLUMN wechat_info JSONB NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE product_listing ADD COLUMN sku_map JSONB;
ALTER TABLE product_listing ADD COLUMN last_synced_at TIMESTAMPTZ;
ALTER TABLE product_listing ADD COLUMN last_sync_action VARCHAR(32);
ALTER TABLE product_listing ADD COLUMN last_sync_error VARCHAR(1000);
