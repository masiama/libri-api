CREATE TABLE author_approved
(
    key         text GENERATED ALWAYS AS (author_key(name)) STORED PRIMARY KEY,
    name        text                   NOT NULL,
    approved_by character varying      NOT NULL,
    created_at  timestamptz            NOT NULL DEFAULT now()
);

CREATE TABLE author_aliases
(
    key          text GENERATED ALWAYS AS (author_key(name)) STORED PRIMARY KEY,
    approved_key text NOT NULL REFERENCES author_approved (key) ON DELETE CASCADE,
    name         text NOT NULL
);

CREATE INDEX idx_author_aliases_approved_key ON author_aliases (approved_key);
