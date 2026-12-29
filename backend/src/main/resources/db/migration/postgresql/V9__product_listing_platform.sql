-- Operator-selected listing destination. Kept separate from source_platform (collection provenance).
-- Nullable for warehouse-only products and legacy rows; validated when a publish task is created.
ALTER TABLE product ADD COLUMN listing_platform VARCHAR(32);
