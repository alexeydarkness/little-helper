ALTER TABLE users ADD COLUMN password_reset_hash VARCHAR(64);
ALTER TABLE users ADD COLUMN password_reset_expires_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN password_reset_attempts INTEGER NOT NULL DEFAULT 0
    CHECK (password_reset_attempts BETWEEN 0 AND 5);
ALTER TABLE users ADD COLUMN session_version INTEGER NOT NULL DEFAULT 0;
