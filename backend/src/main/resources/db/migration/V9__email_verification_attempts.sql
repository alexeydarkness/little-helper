ALTER TABLE users ADD COLUMN verification_sent_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN verification_attempts INTEGER NOT NULL DEFAULT 0
    CHECK (verification_attempts BETWEEN 0 AND 5);
