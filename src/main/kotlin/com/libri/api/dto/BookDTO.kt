package com.libri.api.dto

import com.libri.api.entity.Book
import com.libri.api.entity.PurgatoryBook
import java.math.BigDecimal

data class BookDTO(
    val isbn: String,
    val title: String,
    val authors: List<String>,
    val url: String,
    val sourceName: String,
    val barcodes: List<BarcodeDTO>,
    // Null on input means "leave unchanged" (false for new books).
    val verified: Boolean? = null,
    // Null clears: the edit form always sends the current series.
    val series: String? = null,
    val seriesIndex: BigDecimal? = null,
) {
    fun toEntity(current: Boolean = false): Book {
        val seriesName = series?.trim()?.ifEmpty { null }
        require(
            seriesIndex == null ||
                (seriesName != null && seriesIndex >= BigDecimal.ZERO && seriesIndex < BigDecimal(10_000)),
        ) {
            "Series volume needs a series and must be from 0 to 9999.9"
        }
        return Book(isbn, title, authors, url, sourceName, verified ?: current, seriesName, seriesIndex)
    }

    fun toPurgatoryEntity() =
        PurgatoryBook(
            invalidIsbn = isbn,
            title = title,
            authors = authors,
            url = url,
            sourceName = sourceName,
        )
}
