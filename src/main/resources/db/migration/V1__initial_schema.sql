CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    imap_password_encrypted VARCHAR(1000) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    oauth_provider VARCHAR(50),
    oauth_email VARCHAR(255),
    oauth_access_token_encrypted VARCHAR(2000),
    oauth_refresh_token_encrypted VARCHAR(2000),
    password_hash VARCHAR(100),
    CONSTRAINT uk_user_email UNIQUE (email),
    CONSTRAINT users_email_key UNIQUE (email)
);

CREATE TABLE email_messages (
    id BIGSERIAL PRIMARY KEY,
    message_id VARCHAR(500) NOT NULL,
    subject VARCHAR(255),
    sender VARCHAR(255),
    received_date TIMESTAMP,
    body TEXT,
    category VARCHAR(255),
    importance VARCHAR(255),
    conversation_id VARCHAR(255),
    user_email VARCHAR(255) NOT NULL DEFAULT '',
    direction VARCHAR(20) NOT NULL DEFAULT 'INBOUND',
    CONSTRAINT uk_email_message_id UNIQUE (message_id)
);

CREATE TABLE processing_checkpoints (
    id BIGSERIAL PRIMARY KEY,
    user_email VARCHAR(255) NOT NULL,
    last_processed_at TIMESTAMP NOT NULL,
    last_run_at TIMESTAMP NOT NULL,
    emails_processed INTEGER DEFAULT 0,
    CONSTRAINT uk_checkpoint_user UNIQUE (user_email),
    CONSTRAINT processing_checkpoints_user_email_key UNIQUE (user_email)
);
