ALTER TABLE books
    ADD COLUMN series       text,
    ADD COLUMN series_index numeric(5, 1),
    ADD CONSTRAINT books_series_index_check CHECK (series_index IS NULL OR (series IS NOT NULL AND series_index >= 0));

CREATE INDEX idx_books_series ON books (series) WHERE series IS NOT NULL;
