ALTER TABLE books DROP COLUMN search_text;

ALTER TABLE books ADD COLUMN search_text text GENERATED ALWAYS AS (translate(lower(title || ' ' || authors::text || ' ' || coalesce(series, '')), 'ё', 'е')) STORED;

CREATE INDEX idx_books_search_text_trgm ON books USING gin (search_text gin_trgm_ops);
