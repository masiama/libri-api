ALTER TABLE books ADD COLUMN search_text text GENERATED ALWAYS AS (translate(lower(title || ' ' || authors::text), 'ё', 'е')) STORED;

CREATE INDEX idx_books_search_text_trgm ON books USING gin (search_text gin_trgm_ops);

DROP INDEX idx_books_title_trgm;
ALTER TABLE books DROP COLUMN authors_text;
