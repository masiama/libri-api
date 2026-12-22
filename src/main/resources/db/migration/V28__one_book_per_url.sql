-- One book per shop page. Books that share a URL are merged into one; then url becomes unique.
-- The survivor is the real 978/979 ISBN, otherwise the lower ISBN. The other ISBN stays as a barcode.

-- Map every book that goes to the book that stays.
CREATE TABLE url_merge AS
SELECT isbn AS old_isbn, new_isbn
FROM (SELECT isbn, first_value(isbn) OVER (PARTITION BY url ORDER BY isbn !~ '^97[89]', isbn) AS new_isbn
      FROM books) b
WHERE isbn <> new_isbn;

ALTER TABLE url_merge ADD PRIMARY KEY (old_isbn);

-- Merging must not lose admin work: stop if a book that goes is verified, has a series or is in a library.
DO
$$
    BEGIN
        IF EXISTS (SELECT 1
                   FROM url_merge m
                            JOIN books o ON o.isbn = m.old_isbn
                   WHERE o.verified OR o.series IS NOT NULL
                      OR EXISTS (SELECT 1 FROM user_books u WHERE u.isbn = m.old_isbn)) THEN
            RAISE EXCEPTION 'A duplicate book is verified, has a series or is in a library';
        END IF;
    END
$$;

-- The book that stays keeps all its fields. Only missing authors are taken from the other book.
UPDATE books t
SET authors = o.authors
FROM url_merge m
         JOIN books o ON o.isbn = m.old_isbn
WHERE t.isbn = m.new_isbn
  AND t.authors = '[]'::jsonb
  AND o.authors <> '[]'::jsonb;

-- Copy the barcodes (this includes the old ISBN itself) and author aliases to the book that stays.
INSERT INTO barcodes ("isbn", "value", "type")
SELECT m.new_isbn, b.value, b.type
FROM url_merge m
         JOIN barcodes b ON b.isbn = m.old_isbn
ON CONFLICT DO NOTHING;

INSERT INTO author_alias_books ("alias_key", "isbn", "old_name")
SELECT a.alias_key, m.new_isbn, a.old_name
FROM url_merge m
         JOIN author_alias_books a ON a.isbn = m.old_isbn
ON CONFLICT DO NOTHING;

-- Point purgatory entries at the book that stays, then delete the books that go.
UPDATE purgatory p
SET resolved_isbn = m.new_isbn
FROM url_merge m
WHERE p.resolved_isbn = m.old_isbn;

DELETE FROM books USING url_merge m WHERE books.isbn = m.old_isbn;

-- Purgatory entries with the same URL: keep a pending one (else the oldest), move the barcodes and the resolved ISBN to it.
CREATE TEMP TABLE purgatory_merge ON COMMIT DROP AS
SELECT id AS old_id, keep_id
FROM (SELECT id, first_value(id) OVER (PARTITION BY url ORDER BY deleted, id) AS keep_id FROM purgatory) p
WHERE id <> keep_id;

INSERT INTO purgatory_barcodes ("purgatory_id", "value", "type")
SELECT m.keep_id, b.value, b.type
FROM purgatory_merge m
         JOIN purgatory_barcodes b ON b.purgatory_id = m.old_id
ON CONFLICT DO NOTHING;

UPDATE purgatory k
SET resolved_isbn = o.resolved_isbn
FROM purgatory_merge m
         JOIN purgatory o ON o.id = m.old_id
WHERE k.id = m.keep_id
  AND k.resolved_isbn IS NULL
  AND o.resolved_isbn IS NOT NULL;

DELETE FROM purgatory USING purgatory_merge m WHERE purgatory.id = m.old_id;

-- One book and one purgatory entry per URL from now on; the unique index replaces the plain one.
ALTER TABLE books ADD CONSTRAINT uq_books_url UNIQUE (url);
DROP INDEX idx_books_url;
ALTER TABLE purgatory ADD CONSTRAINT uq_purgatory_url UNIQUE (url);
