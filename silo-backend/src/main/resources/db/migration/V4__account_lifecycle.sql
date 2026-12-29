ALTER TABLE users
    ADD COLUMN active boolean NOT NULL DEFAULT true,
    ADD COLUMN created_at timestamp(6) with time zone NOT NULL DEFAULT now(),
    ADD COLUMN updated_at timestamp(6) with time zone NOT NULL DEFAULT now();

CREATE INDEX idx_users_active ON users (active);

DO $$
DECLARE
    fk_name text;
BEGIN
    FOR fk_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON t.relnamespace = n.oid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY (c.conkey)
        WHERE n.nspname = 'public'
          AND t.relname = 'documents'
          AND c.contype = 'f'
          AND a.attname = 'uploaded_by'
    LOOP
        EXECUTE format('ALTER TABLE documents DROP CONSTRAINT %I', fk_name);
    END LOOP;
END $$;

ALTER TABLE documents
    ALTER COLUMN uploaded_by DROP NOT NULL;

ALTER TABLE documents
    ADD CONSTRAINT fk_documents_uploaded_by
        FOREIGN KEY (uploaded_by) REFERENCES users(id) ON DELETE SET NULL;

DO $$
DECLARE
    fk_name text;
BEGIN
    FOR fk_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON t.relnamespace = n.oid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY (c.conkey)
        WHERE n.nspname = 'public'
          AND t.relname = 'conversations'
          AND c.contype = 'f'
          AND a.attname = 'user_id'
    LOOP
        EXECUTE format('ALTER TABLE conversations DROP CONSTRAINT %I', fk_name);
    END LOOP;
END $$;

ALTER TABLE conversations
    ALTER COLUMN user_id DROP NOT NULL;

ALTER TABLE conversations
    ADD CONSTRAINT fk_conversations_user
        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL;
