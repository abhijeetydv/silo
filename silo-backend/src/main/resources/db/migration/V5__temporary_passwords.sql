ALTER TABLE users
    ADD COLUMN must_change_password boolean NOT NULL DEFAULT false,
    ADD COLUMN temp_password_expires_at timestamp(6) with time zone NULL;
