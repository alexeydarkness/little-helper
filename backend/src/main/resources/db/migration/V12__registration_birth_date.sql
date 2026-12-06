ALTER TABLE users ADD COLUMN birth_date DATE;
ALTER TABLE users ADD COLUMN personal_consent_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN personal_consent_version VARCHAR(40);
ALTER TABLE parental_consents ADD COLUMN birth_date DATE;
DELETE FROM parental_consents WHERE user_id IS NULL;
