package com.libri.api.service

import com.libri.api.dto.BookDTO
import com.libri.api.dto.CollectionDTO
import com.libri.api.repository.CollectionRepository
import com.libri.api.repository.UserBookRepository
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class CollectionService(
    private val collectionRepository: CollectionRepository,
    private val userBookRepository: UserBookRepository,
    private val bookService: BookService,
) {
    fun list(userId: String): List<CollectionDTO> = collectionRepository.list(userId)

    fun idsForBook(
        userId: String,
        isbn: String,
    ): List<Long> = collectionRepository.idsForBook(userId, isbn)

    fun books(
        userId: String,
        id: Long,
        includeSub: Boolean,
        pageable: Pageable,
    ): Page<BookDTO> {
        if (!collectionRepository.exists(userId, id)) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
        val isbns = collectionRepository.findBookIsbns(userId, id, includeSub, pageable)
        return PageImpl(
            bookService.getByIsbns(isbns),
            pageable,
            collectionRepository.countBooks(userId, id, includeSub),
        )
    }

    @Transactional
    fun addBooks(
        userId: String,
        id: Long,
        isbns: List<String>,
    ) {
        if (!collectionRepository.exists(userId, id)) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
        val wanted = isbns.toSet()
        if (wanted.isEmpty() || wanted.size > MAX_BOOKS) {
            fail(
                HttpStatus.BAD_REQUEST,
                "Pick 1 to $MAX_BOOKS books at a time",
            )
        }
        val missing = wanted - userBookRepository.findOwned(userId, wanted.toList())
        if (missing.isNotEmpty()) fail(HttpStatus.BAD_REQUEST, "Not in your library: ${missing.joinToString()}")
        collectionRepository.addBooks(userId, id, wanted.toList())
    }

    fun removeBook(
        userId: String,
        id: Long,
        isbn: String,
    ) {
        if (!collectionRepository.exists(userId, id)) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
        collectionRepository.removeBook(userId, id, isbn)
    }

    @Transactional
    fun create(
        userId: String,
        name: String,
        parentId: Long?,
    ): CollectionDTO {
        val trimmed = checkName(name)
        collectionRepository.lock(userId)
        if (parentId != null && !collectionRepository.exists(userId, parentId)) {
            fail(HttpStatus.NOT_FOUND, "Collection $parentId not found")
        }
        val id =
            try {
                collectionRepository.insert(userId, parentId, trimmed)
            } catch (_: DuplicateKeyException) {
                fail(HttpStatus.CONFLICT, "A collection called «$trimmed» already exists here")
            }
        return CollectionDTO(id = id, parentId = parentId, name = trimmed, bookCount = 0, totalCount = 0)
    }

    @Transactional
    fun rename(
        userId: String,
        id: Long,
        name: String,
    ): CollectionDTO {
        val trimmed = checkName(name)
        collectionRepository.lock(userId)
        val changed =
            try {
                collectionRepository.rename(userId, id, trimmed)
            } catch (_: DuplicateKeyException) {
                fail(HttpStatus.CONFLICT, "A collection called «$trimmed» already exists here")
            }
        if (changed == 0) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
        return collectionRepository.list(userId).first { it.id == id }
    }

    @Transactional
    fun move(
        userId: String,
        id: Long,
        parentId: Long?,
    ): CollectionDTO {
        collectionRepository.lock(userId)
        if (!collectionRepository.exists(userId, id)) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
        if (parentId != null) {
            if (!collectionRepository.exists(userId, parentId)) {
                fail(
                    HttpStatus.NOT_FOUND,
                    "Collection $parentId not found",
                )
            }
            if (collectionRepository.isSelfOrDescendant(userId, id, parentId)) {
                fail(HttpStatus.CONFLICT, "A collection can't go inside itself or inside a collection it contains")
            }
        }
        try {
            collectionRepository.move(userId, id, parentId)
        } catch (_: DuplicateKeyException) {
            fail(HttpStatus.CONFLICT, "A collection with this name already exists there")
        }
        return collectionRepository.list(userId).first { it.id == id }
    }

    @Transactional
    fun delete(
        userId: String,
        id: Long,
    ) {
        collectionRepository.lock(userId)
        if (collectionRepository.delete(userId, id) == 0) fail(HttpStatus.NOT_FOUND, "Collection $id not found")
    }

    private fun checkName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_NAME) {
            fail(HttpStatus.BAD_REQUEST, "Name must be 1 to $MAX_NAME characters")
        }
        return trimmed
    }

    private fun fail(
        status: HttpStatus,
        message: String,
    ): Nothing = throw ResponseStatusException(status, message)

    private companion object {
        const val MAX_NAME = 100
        const val MAX_BOOKS = 500
    }
}
