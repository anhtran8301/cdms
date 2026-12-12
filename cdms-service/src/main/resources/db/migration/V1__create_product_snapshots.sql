CREATE TABLE product_snapshots (
    product_id INTEGER PRIMARY KEY,

    source_version BIGINT NOT NULL,

    content_hash VARCHAR(64) NOT NULL,

    payload JSONB NOT NULL,

    source_updated_at TIMESTAMPTZ NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    last_processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_snapshots_source_version
        CHECK (source_version > 0),

    CONSTRAINT chk_snapshots_content_hash
        CHECK (content_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_snapshots_payload
        CHECK (jsonb_typeof(payload) = 'object')
);