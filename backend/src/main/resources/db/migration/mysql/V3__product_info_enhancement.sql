-- Product information enhancement for the multi-platform warehouse.
-- MySQL 8.0 counterpart of the PostgreSQL V3 migration.

ALTER TABLE product ADD COLUMN listing_title VARCHAR(255) NULL AFTER title;
UPDATE product SET listing_title = title WHERE listing_title IS NULL;
ALTER TABLE product MODIFY COLUMN listing_title VARCHAR(255) NOT NULL;

ALTER TABLE product ADD COLUMN listing_quantity INT NOT NULL DEFAULT 0 AFTER listing_title;
ALTER TABLE product ADD COLUMN stock_code VARCHAR(128) NULL AFTER listing_quantity;
ALTER TABLE product ADD COLUMN promo_video_url VARCHAR(1024) NULL AFTER main_image_url;
ALTER TABLE product ADD COLUMN platform_specs JSON NULL AFTER attributes;
UPDATE product SET platform_specs = JSON_OBJECT() WHERE platform_specs IS NULL;
ALTER TABLE product MODIFY COLUMN platform_specs JSON NOT NULL;

UPDATE product SET
    listing_title = '秋冬加绒连帽卫衣 男女同款',
    listing_quantity = 200,
    stock_code = 'JS-DEMO-0001',
    main_image_url = '/api/media/demo/hoodie/main',
    images = JSON_ARRAY('/api/media/demo/hoodie/1', '/api/media/demo/hoodie/2'),
    promo_video_url = '/api/media/demo/video',
    platform_specs = JSON_OBJECT(
        'DOUYIN', JSON_ARRAY(
            JSON_OBJECT('name', '颜色分类', 'values', JSON_ARRAY('黑色', '灰色')),
            JSON_OBJECT('name', '尺码', 'values', JSON_ARRAY('L', 'XL'))),
        'WECHAT', JSON_ARRAY(
            JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('黑色', '灰色')),
            JSON_OBJECT('name', '尺码', 'values', JSON_ARRAY('L', 'XL'))),
        'KUAISHOU', JSON_ARRAY(
            JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('黑色', '灰色')),
            JSON_OBJECT('name', '规格', 'values', JSON_ARRAY('L', 'XL'))))
WHERE product_no = 'P-DEMO-0001' AND main_image_url IS NULL;

UPDATE product SET
    listing_title = '316不锈钢便携保温杯 500ml',
    listing_quantity = 300,
    stock_code = 'JS-DEMO-0002',
    main_image_url = '/api/media/demo/cup/main',
    images = JSON_ARRAY('/api/media/demo/cup/1', '/api/media/demo/cup/2'),
    promo_video_url = '/api/media/demo/video',
    platform_specs = JSON_OBJECT(
        'DOUYIN', JSON_ARRAY(JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('奶油白', '雾霾蓝'))),
        'WECHAT', JSON_ARRAY(
            JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('奶油白', '雾霾蓝')),
            JSON_OBJECT('name', '容量', 'values', JSON_ARRAY('500ml'))),
        'KUAISHOU', JSON_ARRAY(JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('奶油白', '雾霾蓝'))))
WHERE product_no = 'P-DEMO-0002' AND main_image_url IS NULL;

UPDATE product SET
    listing_title = '迷你桌面暖手宝 三档速热',
    listing_quantity = 120,
    stock_code = 'JS-DEMO-0003',
    main_image_url = '/api/media/demo/warmer/main',
    images = JSON_ARRAY('/api/media/demo/warmer/1', '/api/media/demo/warmer/2'),
    platform_specs = JSON_OBJECT(
        'DOUYIN', JSON_ARRAY(JSON_OBJECT('name', '颜色', 'values', JSON_ARRAY('暖白', '燕麦色'))))
WHERE product_no = 'P-DEMO-0003' AND main_image_url IS NULL;
