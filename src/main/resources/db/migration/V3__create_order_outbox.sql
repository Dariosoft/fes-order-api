CREATE TABLE outbox_messages (
    message_id UUID PRIMARY KEY,
    event_type VARCHAR(50) NOT NULL,
    aggregate_id UUID NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX outbox_messages_aggregate_id_idx ON outbox_messages (aggregate_id);

CREATE TABLE outbox_deliveries (
    message_id UUID NOT NULL REFERENCES outbox_messages (message_id) ON DELETE CASCADE,
    broker VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at TIMESTAMPTZ NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT outbox_deliveries_pk PRIMARY KEY (message_id, broker),
    CONSTRAINT outbox_deliveries_broker_check CHECK (broker IN ('RABBIT', 'KAFKA')),
    CONSTRAINT outbox_deliveries_status_check CHECK (status IN ('PENDING', 'PUBLISHED'))
);

CREATE INDEX outbox_deliveries_pending_idx
    ON outbox_deliveries (broker, status, next_attempt_at);
