CREATE TABLE IF NOT EXISTS withdrawal_txs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id      UUID NOT NULL UNIQUE,
    from_address    TEXT NOT NULL,
    to_address      TEXT NOT NULL,
    amount          NUMERIC(38, 18) NOT NULL,
    currency        TEXT NOT NULL,
    tx_hash         TEXT NOT NULL UNIQUE,
    status          TEXT NOT NULL,
    block_number    BIGINT,
    failure_reason  TEXT,
    last_polled_at  TIMESTAMPTZ,
    broadcast_at    TIMESTAMPTZ NOT NULL,
    confirmed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_withdrawal_status ON withdrawal_txs(status);
