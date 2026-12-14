package com.libri.api.repository

import com.libri.api.dto.CollectionDTO
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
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
}
