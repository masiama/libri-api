package com.libri.api.repository

import com.libri.api.entity.Book
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.NativeQuery
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface BookRepository :
    JpaRepository<Book, String>,
    JpaSpecificationExecutor<Book> {
    @Query("select b.url from Book b")
    fun findAllUrls(): List<String>

    @NativeQuery(
        """
            SELECT * FROM (
                SELECT *, source_name AS "sourcename" FROM books
                WHERE
                 (title ILIKE (:query || '%')
                 OR title ILIKE ('% ' || :query || '%')
                 OR title % :query
                 OR authors_text ILIKE ('%' || :query || '%'))
                 AND (CAST(:source AS text) IS NULL OR source_name = :source)
                 AND (CAST(:verified AS boolean) IS NULL OR verified = CAST(:verified AS boolean))
                ORDER BY
                 (title ILIKE (:query || '%')) DESC,
                 similarity(title, :query) DESC
            ) as results
        """,
        countQuery = """
            SELECT count(1) FROM books
            WHERE
             (title ILIKE (:query || '%')
             OR title ILIKE ('% ' || :query || '%')
             OR title % :query
             OR authors_text ILIKE ('%' || :query || '%'))
             AND (CAST(:source AS text) IS NULL OR source_name = :source)
             AND (CAST(:verified AS boolean) IS NULL OR verified = CAST(:verified AS boolean))
        """,
    )
    fun search(
        @Param("query") query: String,
        @Param("source") source: String?,
        @Param("verified") verified: Boolean?,
        pageable: Pageable,
    ): Page<Book>

    @NativeQuery(
        """
            SELECT * FROM (
                SELECT *, source_name AS "sourcename" FROM books
                WHERE
                 (isbn LIKE (:code || '%')
                 OR EXISTS (SELECT 1 FROM barcodes bc WHERE bc.isbn = books.isbn AND bc.value = :code))
                 AND (CAST(:source AS text) IS NULL OR source_name = :source)
                 AND (CAST(:verified AS boolean) IS NULL OR verified = CAST(:verified AS boolean))
                ORDER BY
                 (isbn = :code) DESC,
                 isbn
            ) as results
        """,
        countQuery = """
            SELECT count(1) FROM books
            WHERE
             (isbn LIKE (:code || '%')
             OR EXISTS (SELECT 1 FROM barcodes bc WHERE bc.isbn = books.isbn AND bc.value = :code))
             AND (CAST(:source AS text) IS NULL OR source_name = :source)
             AND (CAST(:verified AS boolean) IS NULL OR verified = CAST(:verified AS boolean))
        """,
    )
    fun searchByCode(
        @Param("code") code: String,
        @Param("source") source: String?,
        @Param("verified") verified: Boolean?,
        pageable: Pageable,
    ): Page<Book>
}
