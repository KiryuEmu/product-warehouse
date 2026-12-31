-- Product information enhancement for the multi-platform warehouse:
-- listing name / quantity, stock code (reserved for ERP such as Jushuitan),
-- promotion video and per-platform specification dimensions.

ALTER TABLE product ADD COLUMN listing_title VARCHAR(255);
UPDATE product SET listing_title = title WHERE listing_title IS NULL;
ALTER TABLE product ALTER COLUMN listing_title SET NOT NULL;

ALTER TABLE product ADD COLUMN listing_quantity INTEGER NOT NULL DEFAULT 0;
ALTER TABLE product ADD COLUMN stock_code VARCHAR(128);
ALTER TABLE product ADD COLUMN promo_video_url VARCHAR(1024);
ALTER TABLE product ADD COLUMN platform_specs JSONB NOT NULL DEFAULT '{}'::jsonb;

-- Upgrade the built-in demo products in an existing database to the richer
-- information model. Fresh databases are seeded by DemoDataInitializer with
-- the same values; products created by users are not touched.
UPDATE product SET
    listing_title = '秋冬加绒连帽卫衣 男女同款',
    listing_quantity = 200,
    stock_code = 'JS-DEMO-0001',
    main_image_url = '/api/media/demo/hoodie/main',
    images = '["/api/media/demo/hoodie/1","/api/media/demo/hoodie/2"]'::jsonb,
    promo_video_url = '/api/media/demo/video',
    platform_specs = '{"DOUYIN":[{"name":"颜色分类","values":["黑色","灰色"]},{"name":"尺码","values":["L","XL"]}],"WECHAT":[{"name":"颜色","values":["黑色","灰色"]},{"name":"尺码","values":["L","XL"]}],"KUAISHOU":[{"name":"颜色","values":["黑色","灰色"]},{"name":"规格","values":["L","XL"]}]}'::jsonb
WHERE product_no = 'P-DEMO-0001' AND main_image_url IS NULL;

UPDATE product SET
    listing_title = '316不锈钢便携保温杯 500ml',
    listing_quantity = 300,
    stock_code = 'JS-DEMO-0002',
    main_image_url = '/api/media/demo/cup/main',
    images = '["/api/media/demo/cup/1","/api/media/demo/cup/2"]'::jsonb,
    promo_video_url = '/api/media/demo/video',
    platform_specs = '{"DOUYIN":[{"name":"颜色","values":["奶油白","雾霾蓝"]}],"WECHAT":[{"name":"颜色","values":["奶油白","雾霾蓝"]},{"name":"容量","values":["500ml"]}],"KUAISHOU":[{"name":"颜色","values":["奶油白","雾霾蓝"]}]}'::jsonb
WHERE product_no = 'P-DEMO-0002' AND main_image_url IS NULL;

UPDATE product SET
    listing_title = '迷你桌面暖手宝 三档速热',
    listing_quantity = 120,
    stock_code = 'JS-DEMO-0003',
    main_image_url = '/api/media/demo/warmer/main',
    images = '["/api/media/demo/warmer/1","/api/media/demo/warmer/2"]'::jsonb,
    platform_specs = '{"DOUYIN":[{"name":"颜色","values":["暖白","燕麦色"]}]}'::jsonb
WHERE product_no = 'P-DEMO-0003' AND main_image_url IS NULL;
