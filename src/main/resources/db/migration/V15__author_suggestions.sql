CREATE EXTENSION IF NOT EXISTS unaccent;

CREATE FUNCTION author_key(name text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
AS $$ SELECT lower(public.unaccent('public.unaccent', name)) $$;

CREATE TABLE author_suggestions
(
    name text PRIMARY KEY,
    key  text NOT NULL GENERATED ALWAYS AS (author_key(name)) STORED,
    cnt  integer NOT NULL
);

CREATE INDEX idx_author_suggestions_key_trgm ON author_suggestions USING gin (key gin_trgm_ops);
CREATE INDEX idx_author_suggestions_unused ON author_suggestions (name) WHERE cnt <= 0;

CREATE FUNCTION rebuild_author_suggestions() RETURNS void
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_suggestions'));
    WITH live AS (
        SELECT a AS name, count(*)::integer AS cnt
        FROM books, jsonb_array_elements_text(authors) a
        GROUP BY a
    ),
    upserted AS (
        INSERT INTO author_suggestions (name, cnt)
        SELECT name, cnt FROM live ORDER BY name
        ON CONFLICT (name) DO UPDATE SET cnt = EXCLUDED.cnt
        WHERE author_suggestions.cnt IS DISTINCT FROM EXCLUDED.cnt
    )
    DELETE FROM author_suggestions s WHERE NOT EXISTS (SELECT 1 FROM live l WHERE l.name = s.name);
END $$;

CREATE FUNCTION author_suggestions_on_insert() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_suggestions'));
    INSERT INTO author_suggestions (name, cnt)
    SELECT a, count(*) FROM new_rows, jsonb_array_elements_text(authors) a GROUP BY a ORDER BY a
    ON CONFLICT (name) DO UPDATE SET cnt = author_suggestions.cnt + EXCLUDED.cnt;
    RETURN NULL;
END $$;

CREATE FUNCTION author_suggestions_on_delete() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_suggestions'));
    INSERT INTO author_suggestions (name, cnt)
    SELECT a, -count(*) FROM old_rows, jsonb_array_elements_text(authors) a GROUP BY a ORDER BY a
    ON CONFLICT (name) DO UPDATE SET cnt = author_suggestions.cnt + EXCLUDED.cnt;
    DELETE FROM author_suggestions WHERE cnt <= 0;
    RETURN NULL;
END $$;

CREATE FUNCTION author_suggestions_on_update() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_suggestions'));
    INSERT INTO author_suggestions (name, cnt)
    SELECT a, sum(c) FROM (
        SELECT a, 1 AS c FROM new_rows, jsonb_array_elements_text(authors) a
        UNION ALL
        SELECT a, -1 FROM old_rows, jsonb_array_elements_text(authors) a
    ) changes
    GROUP BY a HAVING sum(c) <> 0 ORDER BY a
    ON CONFLICT (name) DO UPDATE SET cnt = author_suggestions.cnt + EXCLUDED.cnt;
    DELETE FROM author_suggestions WHERE cnt <= 0;
    RETURN NULL;
END $$;

CREATE TRIGGER books_author_suggestions_insert
    AFTER INSERT ON books
    REFERENCING NEW TABLE AS new_rows
    FOR EACH STATEMENT EXECUTE FUNCTION author_suggestions_on_insert();

CREATE TRIGGER books_author_suggestions_update
    AFTER UPDATE ON books
    REFERENCING OLD TABLE AS old_rows NEW TABLE AS new_rows
    FOR EACH STATEMENT EXECUTE FUNCTION author_suggestions_on_update();

CREATE TRIGGER books_author_suggestions_delete
    AFTER DELETE ON books
    REFERENCING OLD TABLE AS old_rows
    FOR EACH STATEMENT EXECUTE FUNCTION author_suggestions_on_delete();

SELECT rebuild_author_suggestions();
