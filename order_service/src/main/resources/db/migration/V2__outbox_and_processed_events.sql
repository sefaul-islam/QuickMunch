CREATE TABLE outbox_events (
    id UUID NOT NULL PRIMARY KEY,
    aggregate_type VARCHAR(80) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    routing_key VARCHAR(120) NOT NULL,
    payload VARCHAR(4000) NOT NULL,
    published BOOLEAN NOT NULL,
    publish_attempts INTEGER NOT NULL,
    last_error VARCHAR(500),
    created_at TIMESTAMP(6),
    published_at TIMESTAMP(6)
);

CREATE INDEX idx_order_outbox_published_created ON outbox_events (published, created_at);

CREATE TABLE processed_events (
    event_id UUID NOT NULL PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP(6) NOT NULL
);
