package com.libri.api.repository

import com.libri.api.entity.PurgatoryBook
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper

data class PurgatoryBarcodeRow(
    val purgatoryId: Long,
    val value: String,
    val type: String,
)

@Repository
class PurgatoryBatchRepository(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
    private val purgatoryBookRepository: PurgatoryBookRepository,
) {
    fun upsertBooks(rows: List<PurgatoryBook>) {
        if (rows.isEmpty()) return
        jdbcTemplate.update { conn ->
            conn.prepareStatement(UPSERT_PURGATORY_SQL).apply {
                setArray(1, conn.createArrayOf("text", rows.map { it.invalidIsbn }.toTypedArray()))
                setArray(2, conn.createArrayOf("text", rows.map { it.title }.toTypedArray()))
                setArray(
                    3,
                    conn.createArrayOf("text", rows.map { objectMapper.writeValueAsString(it.authors) }.toTypedArray()),
                )
                setArray(4, conn.createArrayOf("text", rows.map { it.url }.toTypedArray()))
                setArray(5, conn.createArrayOf("text", rows.map { it.sourceName }.toTypedArray()))
            }
        }
    }

    fun findStatesByInvalidIsbn(invalidIsbns: List<String>): Map<Pair<String, String>, PurgatoryBook> =
        purgatoryBookRepository
            .findAllByInvalidIsbnIn(invalidIsbns)
            .associateBy { (it.invalidIsbn to it.sourceName) }

    fun findInvalidIsbnsByUrl(urls: List<String>): Map<String, String> =
        purgatoryBookRepository.findAllByUrlIn(urls).associate { it.url to it.invalidIsbn }

    fun insertBarcodes(rows: List<PurgatoryBarcodeRow>) {
        if (rows.isEmpty()) return
        jdbcTemplate.update { conn ->
            conn.prepareStatement(INSERT_PURGATORY_BARCODES_SQL).apply {
                setArray(1, conn.createArrayOf("int8", rows.map { it.purgatoryId }.toTypedArray()))
                setArray(2, conn.createArrayOf("text", rows.map { it.value }.toTypedArray()))
                setArray(3, conn.createArrayOf("text", rows.map { it.type }.toTypedArray()))
            }
        }
    }

    private companion object {
        private const val UPSERT_PURGATORY_SQL = """
            INSERT INTO purgatory (invalid_isbn, title, authors, url, source_name)
            SELECT t.invalid_isbn, t.title, t.authors::jsonb, t.url, t.source_name
            FROM unnest(?::text[], ?::text[], ?::text[], ?::text[], ?::text[])
                AS t(invalid_isbn, title, authors, url, source_name)
            ON CONFLICT (invalid_isbn, source_name) DO UPDATE SET
                title = EXCLUDED.title,
                authors = EXCLUDED.authors,
                url = EXCLUDED.url
            WHERE (SELECT priority FROM sources WHERE name = EXCLUDED.source_name)
                <= (SELECT priority FROM sources WHERE name = purgatory.source_name)
        """

        private const val INSERT_PURGATORY_BARCODES_SQL = """
            INSERT INTO purgatory_barcodes (purgatory_id, value, type)
            SELECT t.purgatory_id, t.value, t.type
            FROM unnest(?::bigint[], ?::text[], ?::text[]) AS t(purgatory_id, value, type)
            ON CONFLICT (purgatory_id, value) DO NOTHING
        """
    }
}
