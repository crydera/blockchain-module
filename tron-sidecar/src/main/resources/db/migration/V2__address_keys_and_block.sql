
ALTER TABLE deposit_addresses ADD COLUMN IF NOT EXISTS private_key TEXT;

ALTER TABLE payment_watches ADD COLUMN IF NOT EXISTS detected_block BIGINT;
