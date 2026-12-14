package com.libri.api.repository

import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

@Component
class UserBookRepository(
    private val jdbc: JdbcClient,
) {
    fun findIsbns(
        userId: String,
        unsorted: Boolean,
        pageable: Pageable,
    ): List<String> =
        jdbc
            .sql(
                """
                SELECT ub.isbn FROM user_books ub JOIN books b ON b.isbn = ub.isbn
                WHERE ub.user_id = :userId AND (NOT :unsorted OR NOT EXISTS ($IN_COLLECTION))
                ORDER BY ${orderBy(pageable.sort)}
                LIMIT :limit OFFSET :offset
                """,
            ).param("userId", userId)
            .param("unsorted", unsorted)
            .param("limit", pageable.pageSize)
            .param("offset", pageable.offset)
            .query(String::class.java)
            .list()
            .filterNotNull()

    fun count(
        userId: String,
        unsorted: Boolean,
    ): Long =
        jdbc
            .sql(
                """
                SELECT count(1) FROM user_books ub
                WHERE ub.user_id = :userId AND (NOT :unsorted OR NOT EXISTS ($IN_COLLECTION))
                """,
            ).param("userId", userId)
            .param("unsorted", unsorted)
            .query(Long::class.java)
            .single()

    fun findOwned(
        userId: String,
        isbns: List<String>,
    ): Set<String> {
        if (isbns.isEmpty()) return emptySet()
        return jdbc
            .sql("SELECT isbn FROM user_books WHERE user_id = :userId AND isbn IN (:isbns)")
            .param("userId", userId)
            .param("isbns", isbns)
            .query(String::class.java)
            .list()
            .filterNotNull()
            .toSet()
    }

    fun insert(
        userId: String,
        isbn: String,
    ): Boolean =
        jdbc
            .sql("INSERT INTO user_books (user_id, isbn) VALUES (:userId, :isbn) ON CONFLICT DO NOTHING")
            .param("userId", userId)
            .param("isbn", isbn)
            .update() == 1

    fun delete(
        userId: String,
        isbn: String,
    ) {
        jdbc
            .sql("DELETE FROM user_books WHERE user_id = :userId AND isbn = :isbn")
            .param("userId", userId)
            .param("isbn", isbn)
            .update()
    }

    private fun orderBy(sort: Sort): String {
        val orders = sort.toList().ifEmpty { listOf(Sort.Order.desc("addedAt")) }
        val columns =
            orders.map {
                val column = requireNotNull(SORT_COLUMNS[it.property]) { "Cannot sort by ${it.property}" }
                "$column ${it.direction} NULLS LAST"
            }
        return (columns + "ub.isbn").joinToString()
    }
}

private val SORT_COLUMNS = mapOf("addedAt" to "ub.added_at", "title" to "b.title", "author" to "b.authors ->> 0")

private const val IN_COLLECTION =
    "SELECT 1 FROM collection_books cb WHERE cb.user_id = ub.user_id AND cb.isbn = ub.isbn"
