CREATE FUNCTION apply_author_aliases(authors jsonb) RETURNS jsonb
    LANGUAGE sql STABLE
AS $$
SELECT COALESCE(jsonb_agg(name ORDER BY first_pos), '[]'::jsonb)
FROM (
    SELECT r.name, min(a.pos) AS first_pos
    FROM jsonb_array_elements_text(authors) WITH ORDINALITY AS a(name, pos)
    CROSS JOIN LATERAL (
        SELECT COALESCE(
            (SELECT ap.name FROM author_aliases al JOIN author_approved ap ON ap.key = al.approved_key
             WHERE al.key = author_key(a.name)),
            (SELECT ap.name FROM author_approved ap WHERE ap.key = author_key(a.name)),
            a.name
        ) AS name
    ) r
    GROUP BY r.name
) s
$$;
