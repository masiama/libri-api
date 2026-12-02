package com.libri.api.dto

import com.libri.api.entity.Book
import com.libri.api.entity.PurgatoryBook

data class BookDTO(
    val isbn: String,
    val title: String,
    val authors: List<String>,
    val url: String,
    val sourceName: String,
    val barcodes: List<BarcodeDTO>,
    // Null on input means "leave unchanged" (false for new books).
    val verified: Boolean? = null,
) {
    fun toEntity(current: Boolean = false) = Book(isbn, title, authors, url, sourceName, verified ?: current)

    fun toPurgatoryEntity() =
        PurgatoryBook(
            invalidIsbn = isbn,
            title = title,
            authors = authors,
            url = url,
            sourceName = sourceName,
        )
}
