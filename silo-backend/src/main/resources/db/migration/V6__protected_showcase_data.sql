ALTER TABLE users
    ADD COLUMN is_immutable boolean NOT NULL DEFAULT false;

ALTER TABLE roles
    ADD COLUMN is_immutable boolean NOT NULL DEFAULT false;

ALTER TABLE role_hierarchy
    ADD COLUMN is_immutable boolean NOT NULL DEFAULT false;

ALTER TABLE documents
    ADD COLUMN is_immutable boolean NOT NULL DEFAULT false;

ALTER TABLE conversations
    ADD COLUMN is_immutable boolean NOT NULL DEFAULT false;
