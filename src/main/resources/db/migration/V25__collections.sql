CREATE TABLE collections
(
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    character varying NOT NULL,
    parent_id  bigint,
    name       text              NOT NULL CHECK (name = btrim(name) AND char_length(name) BETWEEN 1 AND 100),
    created_at timestamptz       NOT NULL DEFAULT now(),
    UNIQUE (id, user_id),
    FOREIGN KEY (parent_id, user_id) REFERENCES collections (id, user_id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX uq_collections_sibling_name ON collections (user_id, COALESCE(parent_id, 0), lower(name));

CREATE INDEX idx_collections_parent ON collections (parent_id);

CREATE TABLE collection_books
(
    collection_id bigint            NOT NULL,
    user_id       character varying NOT NULL,
    isbn          character varying NOT NULL,
    added_at      timestamptz       NOT NULL DEFAULT now(),
    PRIMARY KEY (collection_id, isbn),
    FOREIGN KEY (collection_id, user_id) REFERENCES collections (id, user_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id, isbn) REFERENCES user_books (user_id, isbn) ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX idx_collection_books_user_isbn ON collection_books (user_id, isbn);
