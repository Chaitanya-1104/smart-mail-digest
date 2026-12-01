CREATE TABLE email_processing_failures (
    id BIGSERIAL PRIMARY KEY,
    user_email VARCHAR(255) NOT NULL,
    message_id VARCHAR(500) NOT NULL,
    direction VARCHAR(20) NOT NULL,
    attempt_count INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL,
    last_error VARCHAR(100) NOT NULL,
    received_date TIMESTAMP,
    first_failed_at TIMESTAMP NOT NULL,
    last_failed_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_email_failure_user_message UNIQUE (user_email, message_id)
);

CREATE INDEX idx_email_failure_user_status
    ON email_processing_failures (user_email, status, last_failed_at DESC);
