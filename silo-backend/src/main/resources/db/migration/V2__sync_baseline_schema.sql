ALTER TABLE users
    ADD COLUMN IF NOT EXISTS token_version integer NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS conversations (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    title character varying(120) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    user_id bigint NOT NULL,
    CONSTRAINT conversations_pkey PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS conversation_messages (
    id uuid NOT NULL,
    citations_json text,
    content text NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    insufficient_context boolean NOT NULL,
    role character varying(20) NOT NULL,
    sequence_number integer NOT NULL,
    status character varying(32),
    conversation_id uuid NOT NULL,
    CONSTRAINT conversation_messages_pkey PRIMARY KEY (id),
    CONSTRAINT conversation_messages_role_check CHECK (
        role::text = ANY (ARRAY['USER'::character varying, 'ASSISTANT'::character varying]::text[])
    ),
    CONSTRAINT conversation_messages_status_check CHECK (
        status::text = ANY (
            ARRAY['ANSWERED'::character varying, 'INSUFFICIENT_INFORMATION'::character varying, 'ACCESS_RESTRICTED'::character varying]::text[]
        )
    )
);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON t.relnamespace = n.oid
        WHERE n.nspname = 'public'
          AND t.relname = 'conversations'
          AND c.contype = 'f'
          AND c.conname = 'fkpltqvfcbkql9svdqwh0hw4g1d'
    ) THEN
        ALTER TABLE conversations
            ADD CONSTRAINT fkpltqvfcbkql9svdqwh0hw4g1d FOREIGN KEY (user_id) REFERENCES users(id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON t.relnamespace = n.oid
        WHERE n.nspname = 'public'
          AND t.relname = 'conversation_messages'
          AND c.contype = 'f'
          AND c.conname = 'fkcr8qqgnqnaqq2hw3gr4wtfe2a'
    ) THEN
        ALTER TABLE conversation_messages
            ADD CONSTRAINT fkcr8qqgnqnaqq2hw3gr4wtfe2a FOREIGN KEY (conversation_id) REFERENCES conversations(id);
    END IF;
END $$;
