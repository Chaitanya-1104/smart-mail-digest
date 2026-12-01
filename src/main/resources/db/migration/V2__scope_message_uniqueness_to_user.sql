ALTER TABLE users
    ADD COLUMN IF NOT EXISTS oauth_provider VARCHAR(50),
    ADD COLUMN IF NOT EXISTS oauth_email VARCHAR(255),
    ADD COLUMN IF NOT EXISTS oauth_access_token_encrypted VARCHAR(2000),
    ADD COLUMN IF NOT EXISTS oauth_refresh_token_encrypted VARCHAR(2000),
    ADD COLUMN IF NOT EXISTS password_hash VARCHAR(100);

ALTER TABLE email_messages
    DROP CONSTRAINT IF EXISTS uk_email_message_id,
    DROP CONSTRAINT IF EXISTS email_messages_message_id_key;

ALTER TABLE users
    DROP CONSTRAINT IF EXISTS users_email_key;

ALTER TABLE processing_checkpoints
    DROP CONSTRAINT IF EXISTS processing_checkpoints_user_email_key;

DO $$
DECLARE
    legacy_constraint RECORD;
BEGIN
    FOR legacy_constraint IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'email_messages'::regclass
          AND contype = 'u'
          AND conkey = ARRAY[
              (SELECT attnum
               FROM pg_attribute
               WHERE attrelid = 'email_messages'::regclass
                 AND attname = 'message_id'
                 AND NOT attisdropped)
          ]::smallint[]
    LOOP
        EXECUTE format(
            'ALTER TABLE email_messages DROP CONSTRAINT %I',
            legacy_constraint.conname);
    END LOOP;
END
$$;

ALTER TABLE email_messages
    ADD CONSTRAINT uk_email_user_message UNIQUE (user_email, message_id);

CREATE INDEX IF NOT EXISTS idx_email_messages_user_received
    ON email_messages (user_email, received_date DESC);
