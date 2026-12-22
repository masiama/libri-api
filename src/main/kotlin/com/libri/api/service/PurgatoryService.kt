package com.libri.api.service

import com.libri.api.dto.PurgatoryBookDTO
import com.libri.api.entity.Barcode
import com.libri.api.repository.BarcodeRepository
import com.libri.api.repository.BookRepository
import com.libri.api.repository.PurgatoryBarcodeRepository
import com.libri.api.repository.PurgatoryBookRepository
import com.libri.api.repository.SourceRepository
import com.libri.api.util.IsbnValidator
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue

@Service
class PurgatoryService(
    private val purgatoryBookRepository: PurgatoryBookRepository,
    private val purgatoryBarcodeRepository: PurgatoryBarcodeRepository,
    private val bookRepository: BookRepository,
    private val barcodeRepository: BarcodeRepository,
    private val sourceRepository: SourceRepository,
    private val storageService: StorageService,
    private val objectMapper: ObjectMapper,
) {
    fun list(
        pageable: Pageable,
        filter: String?,
    ): Page<PurgatoryBookDTO> {
        val books =
            if (filter.isNullOrBlank()) {
                purgatoryBookRepository.findAllByResolvedIsbnIsNullAndDeletedFalse(pageable)
            } else {
                purgatoryBookRepository.findAllByTitleAndResolvedIsbnIsNullAndDeletedFalse(filter, pageable)
            }
        return books.map { it.toDTO() }
    }

    @Transactional
    fun approve(
        id: Long,
        isbn: String,
    ): PurgatoryBookDTO? {
        if (!IsbnValidator.isValid(isbn)) return null
        val approvedIsbn = IsbnValidator.toIsbn13(isbn)

        val purgatoryBook = purgatoryBookRepository.findByIdOrNull(id) ?: return null
        val newIsbn =
            bookRepository.findAllByUrlIn(listOf(purgatoryBook.url)).firstOrNull()?.isbn ?: approvedIsbn
        val authors =
            objectMapper.readValue<List<String>>(
                bookRepository.applyAuthorAliases(objectMapper.writeValueAsString(purgatoryBook.authors)),
            )

        val sourcePriorities =
            sourceRepository
                .findAll()
                .associate { it.name to it.priority }

        val incomingPriority = sourcePriorities[purgatoryBook.sourceName] ?: Short.MAX_VALUE
        val existing = bookRepository.findByIdOrNull(newIsbn)

        if (existing != null) {
            val existingPriority = sourcePriorities[existing.sourceName] ?: Short.MAX_VALUE
            if (!existing.verified && incomingPriority <= existingPriority) {
                bookRepository.save(purgatoryBook.toBook(existing.isbn, authors))
            }
        } else {
            bookRepository.save(purgatoryBook.toBook(newIsbn, authors))
        }

        val own =
            listOf(newIsbn, approvedIsbn)
                .flatMap { listOfNotNull(it, IsbnValidator.otherForm(it)) }
                .map { Barcode(newIsbn, it, "isbn") }
        val listed = purgatoryBarcodeRepository.findAllByPurgatoryId(id).map { Barcode(newIsbn, it.value, it.type) }
        barcodeRepository.saveAll((listed + own).distinctBy { it.value })
        purgatoryBarcodeRepository.deleteAllByPurgatoryId(id)

        purgatoryBook.resolvedIsbn = newIsbn
        val saved = purgatoryBookRepository.save(purgatoryBook)

        storageService.copyImageTransactional(purgatoryBook.invalidIsbn, newIsbn)

        return saved.toDTO()
    }

    @Transactional
    fun markDeleted(id: Long): Boolean = markDeletedBulk(listOf(id))

    @Transactional
    fun markDeletedBulk(ids: List<Long>): Boolean {
        if (ids.isEmpty()) return true
        val existing = purgatoryBookRepository.findAllById(ids)
        if (existing.isEmpty()) return false
        existing.forEach { storageService.deleteTransactional(it.invalidIsbn) }
        purgatoryBookRepository.markDeletedByIdIn(ids)
        return true
    }
}
