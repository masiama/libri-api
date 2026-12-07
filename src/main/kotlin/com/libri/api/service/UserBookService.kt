package com.libri.api.service

import com.libri.api.dto.BookDTO
import com.libri.api.dto.OwnedBookDTO
import com.libri.api.repository.UserBookRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service

@Service
class UserBookService(
    private val userBookRepository: UserBookRepository,
    private val bookService: BookService,
) {
    fun list(
        userId: String,
        pageable: Pageable,
    ): Page<BookDTO> {
        val isbns = userBookRepository.findIsbns(userId, pageable)
        return PageImpl(bookService.getByIsbns(isbns), pageable, userBookRepository.count(userId))
    }

    fun search(
        userId: String,
        query: String,
    ): List<OwnedBookDTO> {
        if (query.isBlank()) return emptyList()
        val books = bookService.list(PageRequest.of(0, SEARCH_LIMIT), query, null, null).content
        return markOwned(userId, books)
    }

    fun lookup(
        userId: String,
        code: String,
    ): OwnedBookDTO? = bookService.getByCode(code)?.let { markOwned(userId, listOf(it)).single() }

    fun add(
        userId: String,
        code: String,
    ): Pair<BookDTO, Boolean>? {
        val book = bookService.getByCode(code) ?: return null
        return book to userBookRepository.insert(userId, book.isbn)
    }

    fun remove(
        userId: String,
        isbn: String,
    ) = userBookRepository.delete(userId, isbn)

    private fun markOwned(
        userId: String,
        books: List<BookDTO>,
    ): List<OwnedBookDTO> {
        val owned = userBookRepository.findOwned(userId, books.map { it.isbn })
        return books.map { OwnedBookDTO(it, it.isbn in owned) }
    }
}

private const val SEARCH_LIMIT = 10
