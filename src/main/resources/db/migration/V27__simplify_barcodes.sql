-- barcodes become (isbn, value).
-- Keeps every ISBN row and the kniga.lv mpn.
-- Every book also gets a barcode for its own ISBN, and a 978 book for its 10-digit form.
-- The same cleanup is applied to purgatory_barcodes.

-- Remove shop codes: keep only ISBNs and the kniga.lv mpn.
DELETE FROM barcodes WHERE NOT (type = 'isbn' OR (source_name = 'kniga.lv' AND type = 'mpn'));

-- Remove duplicates that differ only by source_name or type.
DELETE FROM barcodes a
    USING barcodes b
WHERE a.isbn = b.isbn
  AND a.value = b.value
  AND (a.source_name, a.type) > (b.source_name, b.type);

-- Drop source_name; the key becomes (isbn, value).
ALTER TABLE barcodes DROP COLUMN source_name;
ALTER TABLE barcodes ADD CONSTRAINT pk_barcodes PRIMARY KEY ("isbn", "value");

CREATE FUNCTION pg_temp.ean13_check(first12 text) RETURNS int LANGUAGE sql IMMUTABLE AS $$
    SELECT (10 - sum(substr(first12, i, 1)::int * CASE WHEN i % 2 = 1 THEN 1 ELSE 3 END) % 10) % 10
    FROM generate_series(1, 12) AS i
$$;

CREATE FUNCTION pg_temp.isbn10_check(first9 text) RETURNS int LANGUAGE sql IMMUTABLE AS $$
    SELECT (11 - sum(substr(first9, i, 1)::int * (11 - i)) % 11) % 11
    FROM generate_series(1, 9) AS i
$$;

-- Add a barcode for every book's own ISBN.
INSERT INTO barcodes ("isbn", "value", "type")
SELECT isbn, isbn, 'isbn'
FROM books
ON CONFLICT DO NOTHING;

-- Add the 10-digit form for 978 books with a valid check digit (X when the check is 10).
WITH b978 AS MATERIALIZED (SELECT isbn FROM books WHERE isbn ~ '^978[0-9]{10}$'),
     valid AS MATERIALIZED (SELECT isbn
                            FROM b978
                            WHERE pg_temp.ean13_check(left(isbn, 12))::text = right(isbn, 1))
INSERT
INTO barcodes ("isbn", "value", "type")
SELECT isbn, substr(isbn, 4, 9) || replace(pg_temp.isbn10_check(substr(isbn, 4, 9))::text, '10', 'X'), 'isbn'
FROM valid
ON CONFLICT DO NOTHING;

-- Purgatory: remove shop codes.
DELETE FROM purgatory_barcodes WHERE NOT (type = 'isbn' OR (source_name = 'kniga.lv' AND type = 'mpn'));

-- Purgatory: remove duplicates.
DELETE FROM purgatory_barcodes a
    USING purgatory_barcodes b
WHERE a.purgatory_id = b.purgatory_id
  AND a.value = b.value
  AND (a.source_name, a.type) > (b.source_name, b.type);

-- Purgatory: drop source_name; the key becomes (purgatory_id, value).
ALTER TABLE purgatory_barcodes DROP COLUMN source_name;
ALTER TABLE purgatory_barcodes ADD CONSTRAINT pk_purgatory_barcodes PRIMARY KEY ("purgatory_id", "value");
