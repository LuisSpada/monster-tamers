CREATE TABLE outbox_message
(
    id              UUID PRIMARY KEY,
    type            VARCHAR(100) NOT NULL,
    payload         TEXT         NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error      TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_outbox_message_next_attempt_at ON outbox_message (next_attempt_at);
