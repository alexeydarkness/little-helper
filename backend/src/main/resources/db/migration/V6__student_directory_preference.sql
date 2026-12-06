ALTER TABLE users ADD COLUMN looking_for_tutor BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD CONSTRAINT users_tutor_search_preference
    CHECK (role = 'STUDENT' OR NOT looking_for_tutor);
