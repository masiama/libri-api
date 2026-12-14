package com.libri.api.repository

import com.libri.api.dto.CollectionDTO
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

@Component
class CollectionRepository(
    private val jdbc: JdbcClient,
) {
    fun list(userId: String): List<CollectionDTO> =
        jdbc
            .sql(
                """
                WITH RECURSIVE tree AS (
                    SELECT id AS root, id FROM collections WHERE user_id = :userId
                    UNION ALL
                    SELECT t.root, c.id FROM tree t JOIN collections c ON c.parent_id = t.id
                )
                SELECT c.id, c.parent_id, c.name,
                    (SELECT count(*) FROM collection_books cb WHERE cb.collection_id = c.id) AS book_count,
                    (SELECT count(DISTINCT cb.isbn) FROM tree t JOIN collection_books cb ON cb.collection_id = t.id WHERE t.root = c.id) AS total_count
                FROM collections c
                WHERE c.user_id = :userId
                ORDER BY lower(c.name), c.id
                """,
            ).param("userId", userId)
            .query { rs, _ ->
                CollectionDTO(
                    id = rs.getLong("id"),
                    parentId = rs.getLong("parent_id").takeUnless { rs.wasNull() },
                    name = rs.getString("name"),
                    bookCount = rs.getInt("book_count"),
                    totalCount = rs.getInt("total_count"),
                )
            }.list()

    fun findBookIsbns(
        userId: String,
        id: Long,
        includeSub: Boolean,
        pageable: Pageable,
    ): List<String> =
        jdbc
            .sql(
                """
                $TREE
                SELECT cb.isbn FROM collection_books cb JOIN books b ON b.isbn = cb.isbn
                WHERE cb.collection_id IN (SELECT id FROM tree)
                GROUP BY cb.isbn, b.title, b.authors
                ORDER BY ${orderBy(pageable.sort)}
                LIMIT :limit OFFSET :offset
                """,
            ).param("userId", userId)
            .param("id", id)
            .param("includeSub", includeSub)
            .param("limit", pageable.pageSize)
            .param("offset", pageable.offset)
            .query(String::class.java)
            .list()
            .filterNotNull()

    fun countBooks(
        userId: String,
        id: Long,
        includeSub: Boolean,
    ): Long =
        jdbc
            .sql(
                """
                $TREE
                SELECT count(DISTINCT cb.isbn) FROM collection_books cb WHERE cb.collection_id IN (SELECT id FROM tree)
                """,
            ).param("userId", userId)
            .param("id", id)
            .param("includeSub", includeSub)
            .query(Long::class.java)
            .single()

    fun addBooks(
        userId: String,
        id: Long,
        isbns: List<String>,
    ) {
        jdbc
            .sql(
                """
                INSERT INTO collection_books (collection_id, user_id, isbn)
                SELECT :id, :userId, isbn FROM user_books WHERE user_id = :userId AND isbn IN (:isbns)
                ON CONFLICT DO NOTHING
                """,
            ).param("id", id)
            .param("userId", userId)
            .param("isbns", isbns)
            .update()
    }

    fun removeBook(
        userId: String,
        id: Long,
        isbn: String,
    ) {
        jdbc
            .sql("DELETE FROM collection_books WHERE collection_id = :id AND user_id = :userId AND isbn = :isbn")
            .param("id", id)
            .param("userId", userId)
            .param("isbn", isbn)
            .update()
    }

    fun idsForBook(
        userId: String,
        isbn: String,
    ): List<Long> =
        jdbc
            .sql("SELECT collection_id FROM collection_books WHERE user_id = :userId AND isbn = :isbn ORDER BY collection_id")
            .param("userId", userId)
            .param("isbn", isbn)
            .query(Long::class.java)
            .list()
            .filterNotNull()

    fun exists(
        userId: String,
        id: Long,
    ): Boolean =
        jdbc
            .sql("SELECT EXISTS (SELECT 1 FROM collections WHERE id = :id AND user_id = :userId)")
            .param("id", id)
            .param("userId", userId)
            .query(Boolean::class.java)
            .single()

    fun insert(
        userId: String,
        parentId: Long?,
        name: String,
    ): Long =
        jdbc
            .sql("INSERT INTO collections (user_id, parent_id, name) VALUES (:userId, :parentId, :name) RETURNING id")
            .param("userId", userId)
            .param("parentId", parentId)
            .param("name", name)
            .query(Long::class.java)
            .single()

    fun rename(
        userId: String,
        id: Long,
        name: String,
    ): Int =
        jdbc
            .sql("UPDATE collections SET name = :name WHERE id = :id AND user_id = :userId")
            .param("name", name)
            .param("id", id)
            .param("userId", userId)
            .update()

    fun move(
        userId: String,
        id: Long,
        parentId: Long?,
    ) {
        jdbc
            .sql("UPDATE collections SET parent_id = :parentId WHERE id = :id AND user_id = :userId")
            .param("parentId", parentId)
            .param("id", id)
            .param("userId", userId)
            .update()
    }

    fun isSelfOrDescendant(
        userId: String,
        id: Long,
        candidateId: Long,
    ): Boolean =
        jdbc
            .sql(
                """
                WITH RECURSIVE below AS (
                    SELECT id FROM collections WHERE id = :id AND user_id = :userId
                    UNION ALL
                    SELECT c.id FROM collections c JOIN below b ON c.parent_id = b.id
                )
                SELECT EXISTS (SELECT 1 FROM below WHERE id = :candidateId)
                """,
            ).param("id", id)
            .param("userId", userId)
            .param("candidateId", candidateId)
            .query(Boolean::class.java)
            .single()

    fun delete(
        userId: String,
        id: Long,
    ): Int =
        jdbc
            .sql("DELETE FROM collections WHERE id = :id AND user_id = :userId")
            .param("id", id)
            .param("userId", userId)
            .update()

    fun lock(userId: String) {
        jdbc
            .sql("SELECT pg_advisory_xact_lock(hashtext('collections:' || :userId))")
            .param("userId", userId)
            .query()
            .listOfRows()
    }

    private fun orderBy(sort: Sort): String {
        val orders = sort.toList().ifEmpty { listOf(Sort.Order.desc("addedToCollection")) }
        val columns =
            orders.map {
                val column = requireNotNull(SORT_COLUMNS[it.property]) { "Cannot sort by ${it.property}" }
                "$column ${it.direction} NULLS LAST"
            }
        return (columns + "cb.isbn").joinToString()
    }
}

private const val TREE = """
    WITH RECURSIVE tree AS (
        SELECT id FROM collections WHERE id = :id AND user_id = :userId
        UNION ALL
        SELECT c.id FROM collections c JOIN tree t ON c.parent_id = t.id WHERE :includeSub
    )
"""

private val SORT_COLUMNS =
    mapOf(
        "addedToCollection" to "max(cb.added_at)",
        "title" to "b.title",
        "author" to "b.authors ->> 0",
    )
