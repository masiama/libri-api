CREATE TABLE user_books
(
    "user_id"  character varying NOT NULL,
    "isbn"     character varying NOT NULL REFERENCES books ("isbn") ON DELETE CASCADE,
    "added_at" timestamptz       NOT NULL DEFAULT now(),
    PRIMARY KEY ("user_id", "isbn")
);
