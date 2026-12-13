CREATE TABLE author_alias_books
(
    alias_key text    NOT NULL REFERENCES author_aliases (key) ON DELETE CASCADE,
    isbn      varchar NOT NULL REFERENCES books (isbn) ON DELETE CASCADE ON UPDATE CASCADE,
    old_name  text    NOT NULL,
    PRIMARY KEY (alias_key, isbn)
);

CREATE INDEX idx_author_alias_books_isbn ON author_alias_books (isbn);

CREATE FUNCTION merge_authors(target text, names jsonb, user_id text) RETURNS integer
    LANGUAGE plpgsql
AS $$
DECLARE
    target_key  text := author_key(target);
    alias_keys  text[];
    spellings   text[];
    changed     integer;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_merge'));

    INSERT INTO author_approved (name, approved_by) VALUES (target, user_id) ON CONFLICT (key) DO NOTHING;

    INSERT INTO author_aliases (approved_key, name)
    SELECT DISTINCT ON (author_key(n)) target_key, n
    FROM jsonb_array_elements_text(names) n
    WHERE author_key(n) <> target_key
    ORDER BY author_key(n), n;

    SELECT array_agg(DISTINCT k) INTO alias_keys
    FROM (SELECT author_key(n) AS k FROM jsonb_array_elements_text(names) n UNION SELECT target_key) x;

    SELECT array_agg(DISTINCT n) INTO spellings
    FROM (
        SELECT jsonb_array_elements_text(names) AS n
        UNION
        SELECT s.name FROM author_suggestions s WHERE s.key = ANY (alias_keys) AND s.cnt > 0
    ) x;

    INSERT INTO author_alias_books (alias_key, isbn, old_name)
    SELECT DISTINCT ON (author_key(a.name), b.isbn) author_key(a.name), b.isbn, a.name
    FROM books b
    CROSS JOIN LATERAL jsonb_array_elements_text(b.authors) WITH ORDINALITY AS a(name, pos)
    WHERE jsonb_exists_any(b.authors, spellings)
        AND author_key(a.name) = ANY (alias_keys)
        AND author_key(a.name) <> target_key
    ORDER BY author_key(a.name), b.isbn, a.pos;

    UPDATE books SET authors = apply_author_aliases(authors)
    WHERE jsonb_exists_any(authors, spellings) AND authors IS DISTINCT FROM apply_author_aliases(authors);
    GET DIAGNOSTICS changed = ROW_COUNT;

    RETURN changed;
END $$;
