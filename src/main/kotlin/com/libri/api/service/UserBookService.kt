package com.libri.api.service

import com.libri.api.dto.BookDTO
import com.libri.api.repository.UserBookRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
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
}
