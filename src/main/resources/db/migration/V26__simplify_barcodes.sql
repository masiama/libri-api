-- Every book with a valid 10-digit ISBN becomes a 13-digit book.
-- A 10-digit book with a 13-digit twin is merged into the twin; the rest are renamed.

CREATE FUNCTION pg_temp.ean13_check(first12 text) RETURNS int LANGUAGE sql IMMUTABLE AS $$
    SELECT (10 - sum(substr(first12, i, 1)::int * CASE WHEN i % 2 = 1 THEN 1 ELSE 3 END) % 10) % 10
    FROM generate_series(1, 12) AS i
$$;

CREATE FUNCTION pg_temp.isbn10_check(first9 text) RETURNS int LANGUAGE sql IMMUTABLE AS $$
    SELECT (11 - sum(substr(first9, i, 1)::int * (11 - i)) % 11) % 11
    FROM generate_series(1, 9) AS i
$$;

-- Map each valid 10-digit book to its 13-digit ISBN; merged = a 13-digit book already exists.
CREATE TABLE isbn_conversion AS
WITH ten AS MATERIALIZED (SELECT isbn FROM books WHERE isbn ~ '^[0-9]{9}[0-9X]$'),
     valid AS MATERIALIZED (
         SELECT isbn, '978' || left(isbn, 9) || pg_temp.ean13_check('978' || left(isbn, 9)) AS new_isbn
         FROM ten
         WHERE pg_temp.isbn10_check(left(isbn, 9))::text = CASE WHEN right(isbn, 1) = 'X' THEN '10' ELSE right(isbn, 1) END)
SELECT v.isbn AS old_isbn, v.new_isbn, EXISTS (SELECT 1 FROM books b WHERE b.isbn = v.new_isbn) AS merged
FROM valid v;

ALTER TABLE isbn_conversion ADD PRIMARY KEY (old_isbn);

-- Stop if any merged book is verified, has a series or is in a library.
DO
$$
    BEGIN
        IF EXISTS (SELECT 1
                   FROM isbn_conversion c
                            JOIN books o ON o.isbn = c.old_isbn
                            JOIN books t ON t.isbn = c.new_isbn
                   WHERE c.merged
                     AND (o.verified OR t.verified OR o.series IS NOT NULL OR t.series IS NOT NULL
                       OR EXISTS (SELECT 1 FROM user_books u WHERE u.isbn = c.old_isbn))) THEN
            RAISE EXCEPTION 'A 10-digit book with a 13-digit twin is verified, has a series or is in a library';
        END IF;
    END
$$;

-- The 13-digit book stays with all its fields. Only missing authors are taken from the other book.
UPDATE books t
SET authors = o.authors
FROM isbn_conversion c
         JOIN books o ON o.isbn = c.old_isbn
WHERE c.merged
  AND t.isbn = c.new_isbn
  AND t.authors = '[]'::jsonb
  AND o.authors <> '[]'::jsonb;

-- Copy the 10-digit book's barcodes and author aliases to the twin.
INSERT INTO barcodes ("isbn", "source_name", "value", "type")
SELECT c.new_isbn, b.source_name, b.value, b.type
FROM isbn_conversion c
         JOIN barcodes b ON b.isbn = c.old_isbn
WHERE c.merged
ON CONFLICT DO NOTHING;

INSERT INTO author_alias_books ("alias_key", "isbn", "old_name")
SELECT a.alias_key, c.new_isbn, a.old_name
FROM isbn_conversion c
         JOIN author_alias_books a ON a.isbn = c.old_isbn
WHERE c.merged
ON CONFLICT DO NOTHING;

-- Point purgatory entries at the twin, then delete the 10-digit book.
UPDATE purgatory p
SET resolved_isbn = c.new_isbn
FROM isbn_conversion c
WHERE c.merged
  AND p.resolved_isbn = c.old_isbn;

DELETE FROM books USING isbn_conversion c WHERE c.merged AND books.isbn = c.old_isbn;

-- Rename (foreign keys cascade).
UPDATE books
SET isbn = c.new_isbn
FROM isbn_conversion c
WHERE NOT c.merged
  AND books.isbn = c.old_isbn;

DROP FUNCTION pg_temp.ean13_check(text);
DROP FUNCTION pg_temp.isbn10_check(text);
