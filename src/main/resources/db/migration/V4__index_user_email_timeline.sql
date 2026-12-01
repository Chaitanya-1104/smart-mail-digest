CREATE INDEX idx_email_messages_user_received_id
    ON email_messages (user_email, received_date DESC, id DESC);
