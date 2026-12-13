CREATE FUNCTION detach_alias(alias_key text) RETURNS TABLE (restored integer, skipped integer)
    LANGUAGE plpgsql
AS $$
DECLARE
    approved_name text;
    remembered    integer;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_merge'));

    SELECT ap.name INTO approved_name
    FROM author_aliases al JOIN author_approved ap ON ap.key = al.approved_key
    WHERE al.key = alias_key;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'No such alias';
    END IF;

    SELECT count(*) INTO remembered FROM author_alias_books ab WHERE ab.alias_key = detach_alias.alias_key;

    WITH todo AS (
        SELECT ab.isbn, ab.old_name
        FROM author_alias_books ab JOIN books b ON b.isbn = ab.isbn
        WHERE ab.alias_key = detach_alias.alias_key AND b.authors ? approved_name AND NOT b.authors ? ab.old_name
    ), upd AS (
        UPDATE books b SET authors = (
            SELECT jsonb_agg(CASE WHEN a.name = approved_name THEN t.old_name ELSE a.name END ORDER BY a.pos)
            FROM jsonb_array_elements_text(b.authors) WITH ORDINALITY AS a(name, pos)
        )
        FROM todo t WHERE b.isbn = t.isbn
        RETURNING 1
    )
    SELECT count(*) INTO restored FROM upd;
    skipped := remembered - restored;

    DELETE FROM author_aliases WHERE key = detach_alias.alias_key;
    RETURN NEXT;
END $$;

CREATE FUNCTION rename_author(old_name text, new_name text) RETURNS integer
    LANGUAGE plpgsql
AS $$
DECLARE
    old_key text := author_key(old_name);
    new_key text := author_key(new_name);
    changed integer;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('author_merge'));

    IF new_key = old_key THEN
        UPDATE author_approved SET name = new_name WHERE key = old_key;
    ELSE
        DELETE FROM author_aliases WHERE key = new_key AND approved_key = old_key;
        INSERT INTO author_approved (name, approved_by, created_at)
        SELECT new_name, approved_by, created_at FROM author_approved WHERE key = old_key;
        UPDATE author_aliases SET approved_key = new_key WHERE approved_key = old_key;
        DELETE FROM author_approved WHERE key = old_key;
        INSERT INTO author_aliases (approved_key, name) VALUES (new_key, old_name);
    END IF;

    UPDATE books SET authors = apply_author_aliases(authors)
    WHERE authors ? old_name AND authors IS DISTINCT FROM apply_author_aliases(authors);
    GET DIAGNOSTICS changed = ROW_COUNT;
    RETURN changed;
END $$;
