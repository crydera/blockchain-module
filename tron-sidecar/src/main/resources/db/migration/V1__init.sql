
CREATE TABLE IF NOT EXISTS inbox_messages (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    command_id   UUID NOT NULL UNIQUE,
    command_type TEXT NOT NULL,
    payload      JSONB NOT NULL,
    received_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_inbox_unprocessed ON inbox_messages(received_at) WHERE processed_at IS NULL;

CREATE TABLE IF NOT EXISTS outbox_events (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type    TEXT NOT NULL,
    payload       JSONB NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ,
    attempts      INT NOT NULL DEFAULT 0,
    last_error    TEXT
);
CREATE INDEX IF NOT EXISTS idx_outbox_unpublished ON outbox_events(created_at) WHERE published_at IS NULL;

CREATE TABLE IF NOT EXISTS payment_watches (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id        UUID NOT NULL UNIQUE,
    address           TEXT NOT NULL,
    expected_amount   NUMERIC(38, 18) NOT NULL,
    currency          TEXT NOT NULL,
    status            TEXT NOT NULL,
    detected_tx_hash  TEXT,
    detected_at       TIMESTAMPTZ,
    confirmed_at      TIMESTAMPTZ,
    expires_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_polled_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_watch_status ON payment_watches(status);
CREATE INDEX IF NOT EXISTS idx_watch_address ON payment_watches(address);

CREATE TABLE IF NOT EXISTS deposit_addresses (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    address         TEXT NOT NULL UNIQUE,
    hd_path         TEXT NOT NULL,
    allocated_to    UUID,
    allocated_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_deposit_free ON deposit_addresses(created_at) WHERE allocated_to IS NULL;

CREATE TABLE IF NOT EXISTS processed_transfers (
    tx_hash      TEXT NOT NULL,
    log_index    INT  NOT NULL DEFAULT 0,
    watch_id     UUID NOT NULL REFERENCES payment_watches(id) ON DELETE CASCADE,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tx_hash, log_index)
);
