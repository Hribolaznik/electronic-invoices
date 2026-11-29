-- Accounting-program integration: per-tenant webhook for status pushes, with a delivery cursor into document_event.
ALTER TABLE tenant ADD COLUMN webhook_url VARCHAR(1024);
ALTER TABLE tenant ADD COLUMN webhook_secret VARCHAR(256);
ALTER TABLE tenant ADD COLUMN webhook_cursor BIGINT NOT NULL DEFAULT 0;
