package com.libri.api.service

import com.libri.api.dto.AuthorSuggestionDTO
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
class AuthorSuggestionService(
    private val jdbcTemplate: JdbcTemplate,
) {
    private val logger = LoggerFactory.getLogger(AuthorSuggestionService::class.java)

    fun search(
        query: String,
        limit: Int,
    ): List<AuthorSuggestionDTO> =
        jdbcTemplate.query(
            """
                SELECT s.name, s.cnt
                FROM author_suggestions s,
                    (SELECT author_key(?) AS q) p,
                    LATERAL (SELECT replace(replace(replace(p.q, '\', '\\'), '%', '\%'), '_', '\_') AS pat) e
                WHERE s.key LIKE '%' || e.pat || '%' OR s.key % p.q
                ORDER BY
                    CASE WHEN s.key LIKE e.pat || '%' THEN 0
                        WHEN translate(s.key, '.-', '  ') LIKE '% ' || e.pat || '%' THEN 1
                        WHEN s.key LIKE '%' || e.pat || '%' THEN 2
                        ELSE 3 END,
                    similarity(s.key, p.q) DESC, s.cnt DESC, s.name
                LIMIT ?
            """,
            { rs, _ -> AuthorSuggestionDTO(rs.getString("name"), rs.getInt("cnt")) },
            query.trim(),
            limit,
        )

    @EventListener(ApplicationReadyEvent::class)
    @Scheduled(cron = "0 0 4 * * *")
    fun rebuild() {
        try {
            jdbcTemplate.execute("SELECT rebuild_author_suggestions()")
        } catch (e: Exception) {
            logger.warn("Author suggestions rebuild failed", e)
        }
    }
}
