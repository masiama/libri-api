package com.libri.api.repository

import com.libri.api.dto.ApprovedAuthorDTO
import com.libri.api.dto.UnapprovedAuthorDTO
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class AuthorRepository(
    private val jdbc: JdbcClient,
) {
    fun listUnapproved(
        filter: String?,
        pageable: Pageable,
    ): Page<UnapprovedAuthorDTO> {
        var total = 0L
        // C collation: grouping 160k Cyrillic keys with the database collation takes about 5 s, "C" takes 0.1 s
        val rows =
            jdbc
                .sql(
                    """
                    WITH g AS (
                        SELECT s.key COLLATE "C" AS k, sum(s.cnt)::bigint AS cnt, count(*) OVER () AS total
                        FROM author_suggestions s
                        WHERE s.cnt > 0
                            AND NOT EXISTS (SELECT 1 FROM author_approved a WHERE a.key = s.key)
                            AND NOT EXISTS (SELECT 1 FROM author_aliases al WHERE al.key = s.key)
                            AND s.key LIKE '%' || $FILTER_KEY || '%'
                        GROUP BY s.key COLLATE "C"
                        ORDER BY cnt DESC, k
                        LIMIT :limit OFFSET :offset
                    )
                    SELECT l.name, g.cnt, g.total
                    FROM g
                    CROSS JOIN LATERAL (
                        SELECT s.name FROM author_suggestions s WHERE s.key = g.k ORDER BY s.cnt DESC, s.name LIMIT 1
                    ) l
                    ORDER BY g.cnt DESC, g.k
                    """,
                ).param("filter", filter?.trim().orEmpty())
                .param("limit", pageable.pageSize)
                .param("offset", pageable.offset)
                .query { rs, _ ->
                    total = rs.getLong("total")
                    UnapprovedAuthorDTO(rs.getString("name"), rs.getLong("cnt"))
                }.list()
        return PageImpl(rows, pageable, total)
    }

    fun listApproved(
        filter: String?,
        pageable: Pageable,
    ): Page<ApprovedAuthorDTO> {
        var total = 0L
        val rows =
            jdbc
                .sql(
                    """
                    SELECT a.name,
                        coalesce((SELECT sum(s.cnt) FROM author_suggestions s WHERE s.key = a.key), 0)::bigint AS cnt,
                        ARRAY(SELECT al.name FROM author_aliases al WHERE al.approved_key = a.key ORDER BY al.name)
                            AS aliases,
                        count(*) OVER () AS total
                    FROM author_approved a
                    WHERE a.key LIKE '%' || $FILTER_KEY || '%'
                        OR EXISTS (
                            SELECT 1 FROM author_aliases al
                            WHERE al.approved_key = a.key AND al.key LIKE '%' || $FILTER_KEY || '%'
                        )
                    ORDER BY a.name
                    LIMIT :limit OFFSET :offset
                    """,
                ).param("filter", filter?.trim().orEmpty())
                .param("limit", pageable.pageSize)
                .param("offset", pageable.offset)
                .query { rs, _ ->
                    total = rs.getLong("total")
                    @Suppress("UNCHECKED_CAST")
                    val aliases = (rs.getArray("aliases").array as Array<String>).toList()
                    ApprovedAuthorDTO(rs.getString("name"), rs.getLong("cnt"), aliases)
                }.list()
        return PageImpl(rows, pageable, total)
    }

    private companion object {
        const val FILTER_KEY = "replace(replace(replace(author_key(:filter), '\\', '\\\\'), '%', '\\%'), '_', '\\_')"
    }
}
