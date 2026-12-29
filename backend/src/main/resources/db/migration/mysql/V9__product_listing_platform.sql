-- MySQL 8.0 counterpart of the PostgreSQL V9 migration.
ALTER TABLE product ADD COLUMN listing_platform VARCHAR(32) NULL;
