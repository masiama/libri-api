package com.libri.api.service

import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class AuthorService(
    private val jdbc: JdbcClient,
) {
    @Transactional
    fun approve(
        name: String,
        userId: String,
    ) {
        if (name.isBlank() || name.length > MAX_NAME) {
            fail(
                HttpStatus.BAD_REQUEST,
                "Name must be 1 to $MAX_NAME characters",
            )
        }
        lock()
        jdbc
            .sql(
                "SELECT ap.name FROM author_aliases al JOIN author_approved ap ON ap.key = al.approved_key WHERE al.key = author_key(:name)",
            ).param("name", name)
            .query(String::class.java)
            .optional()
            .ifPresent { fail(HttpStatus.CONFLICT, "«$name» is already merged into «$it»") }
        val inserted =
            jdbc
                .sql("INSERT INTO author_approved (name, approved_by) VALUES (:name, :user) ON CONFLICT (key) DO NOTHING")
                .param("name", name)
                .param("user", userId)
                .update()
        if (inserted == 0) fail(HttpStatus.CONFLICT, "«$name» is already approved")
        jdbc
            .sql(
                """
                UPDATE books SET authors = apply_author_aliases(authors)
                WHERE jsonb_exists_any(authors, ARRAY(
                    SELECT s.name FROM author_suggestions s WHERE s.key = author_key(:name) AND s.name <> :name AND s.cnt > 0))
                """,
            ).param("name", name)
            .update()
    }

    @Transactional
    fun unapprove(name: String) {
        lock()
        val (exists, hasAliases) =
            jdbc
                .sql(
                    """
                    SELECT EXISTS (SELECT 1 FROM author_approved WHERE key = author_key(:name)),
                        EXISTS (SELECT 1 FROM author_aliases WHERE approved_key = author_key(:name))
                    """,
                ).param("name", name)
                .query { rs, _ -> rs.getBoolean(1) to rs.getBoolean(2) }
                .single()
        if (!exists) fail(HttpStatus.NOT_FOUND, "«$name» is not approved")
        if (hasAliases) fail(HttpStatus.CONFLICT, "«$name» has merged spellings. Detach them first")
        jdbc.sql("DELETE FROM author_approved WHERE key = author_key(:name)").param("name", name).update()
    }

    private fun lock() {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtext('author_merge'))").query().listOfRows()
    }

    private fun fail(
        status: HttpStatus,
        message: String,
    ): Nothing = throw ResponseStatusException(status, message)

    private companion object {
        const val MAX_NAME = 255
    }
}
