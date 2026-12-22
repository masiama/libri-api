package com.libri.api.repository

import com.libri.api.entity.Book
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Modifying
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

    fun findAllByUrlIn(urls: Collection<String>): List<Book>

    @NativeQuery("SELECT CAST(apply_author_aliases(CAST(:authors AS jsonb)) AS text)")
    fun applyAuthorAliases(
        @Param("authors") authors: String,
    ): String

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @NativeQuery("UPDATE books SET isbn = :newIsbn WHERE isbn = :isbn")
    fun changeIsbn(
        @Param("isbn") isbn: String,
        @Param("newIsbn") newIsbn: String,
    )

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

    @NativeQuery(
        """
            SELECT series AS name, count(*) AS cnt FROM books
            WHERE series IS NOT NULL AND strpos(lower(series), lower(:q)) > 0
            GROUP BY series
            ORDER BY strpos(lower(series), lower(:q)) = 1 DESC, cnt DESC, series
            LIMIT :limit
        """,
    )
    fun findSeriesSuggestions(
        @Param("q") q: String,
        @Param("limit") limit: Int,
    ): List<SeriesCount>
}

interface SeriesCount {
    val name: String
    val cnt: Long
}
