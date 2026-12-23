package com.libri.api.service

import com.libri.api.config.ImageSide
import com.libri.api.config.StorageConfig
import com.libri.api.dto.BarcodeDTO
import com.libri.api.dto.BookDTO
import com.libri.api.dto.SuggestionDTO
import com.libri.api.entity.Barcode
import com.libri.api.entity.Book
import com.libri.api.repository.BarcodeRepository
import com.libri.api.repository.BookBarcodeRow
import com.libri.api.repository.BookBatchRepository
import com.libri.api.repository.BookRepository
import com.libri.api.repository.BookSearchRepository
import com.libri.api.repository.PurgatoryBarcodeRow
import com.libri.api.repository.PurgatoryBatchRepository
import com.libri.api.util.IsbnValidator
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.data.support.PageableExecutionUtils
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import java.io.File

@Service
class BookService(
    private val bookRepository: BookRepository,
    private val barcodeRepository: BarcodeRepository,
    private val bookBatchRepository: BookBatchRepository,
    private val bookSearchRepository: BookSearchRepository,
    private val purgatoryBatchRepository: PurgatoryBatchRepository,
    private val storageService: StorageService,
    private val storageConfig: StorageConfig,
    private val redisService: RedisService,
) {
    fun list(
        pageable: Pageable,
        filter: String?,
        source: String?,
        verified: Boolean?,
    ): Page<BookDTO> {
        val sourceFilter = source?.takeIf { it.isNotBlank() }
        val query = filter?.trim()
        if (!query.isNullOrEmpty()) {
            searchByCode(query, sourceFilter, verified, pageable)?.let { return toDTOPage(it) }
            val isbns = bookSearchRepository.findIsbns(query, sourceFilter, verified, pageable)
            return PageableExecutionUtils.getPage(getByIsbns(isbns), pageable) {
                bookSearchRepository.count(query, sourceFilter, verified)
            }
        }

        return toDTOPage(
            bookRepository.findAll(
                { root, _, cb ->
                    cb.and(
                        *listOfNotNull(
                            sourceFilter?.let { cb.equal(root.get<String>("sourceName"), it) },
                            verified?.let { cb.equal(root.get<Boolean>("verified"), it) },
                        ).toTypedArray(),
                    )
                },
                pageable,
            ),
        )
    }

    private fun toDTOPage(books: Page<Book>): Page<BookDTO> {
        val barcodesByIsbn = barcodesByIsbn(books.content.map { it.isbn })
        return books.map { toDTO(it, barcodesByIsbn[it.isbn].orEmpty()) }
    }

    fun getByIsbns(isbns: List<String>): List<BookDTO> {
        val books = bookRepository.findAllById(isbns).associateBy { it.isbn }
        val barcodesByIsbn = barcodesByIsbn(isbns)
        return isbns.mapNotNull { isbn -> books[isbn]?.let { toDTO(it, barcodesByIsbn[isbn].orEmpty()) } }
    }

    private fun barcodesByIsbn(isbns: List<String>) = barcodeRepository.findAllByIsbnIn(isbns).groupBy { it.isbn }

    fun search(
        query: String,
        limit: Int,
    ): List<BookDTO> {
        val trimmed = query.trim()
        val pageable = PageRequest.of(0, limit)
        val byCode = searchByCode(trimmed, null, null, pageable)?.content?.map { it.isbn }
        return getByIsbns(byCode ?: bookSearchRepository.findIsbns(trimmed, null, null, pageable))
    }

    private fun searchByCode(
        query: String,
        source: String?,
        verified: Boolean?,
        pageable: Pageable,
    ): Page<Book>? {
        if (!CODE_QUERY.matches(query)) return null
        return bookRepository
            .searchByCode(query.replace("-", ""), source, verified, pageable)
            .takeIf { it.hasContent() }
    }

    fun getByCode(code: String): BookDTO? {
        val barcode = barcodeRepository.findBestByValue(code) ?: return null
        return bookRepository.findByIdOrNull(barcode.isbn)?.let { toDTO(it) }
    }

    fun seriesSuggestions(
        query: String,
        limit: Int,
    ) = bookRepository.findSeriesSuggestions(query, limit).map { SuggestionDTO(it.name, it.cnt.toInt()) }

    @Transactional
    fun upsertBatch(books: List<BookDTO>) {
        if (books.isEmpty()) return

        val (valid, invalidBooks) = books.partition { IsbnValidator.isValid(it.isbn) }
        val validBooks = valid.map { it.copy(isbn = IsbnValidator.toIsbn13(it.isbn)) }

        if (validBooks.isNotEmpty()) {
            upsertValidBooks(validBooks)
            redisService.addExistingUrls(validBooks.map { it.url })
        }
        if (invalidBooks.isNotEmpty()) upsertInvalidBooks(invalidBooks)
    }

    @Transactional
    fun updateBook(
        isbn: String,
        newBook: BookDTO,
        image: MultipartFile?,
        extraImages: Map<ImageSide, MultipartFile> = emptyMap(),
        removeImages: Set<ImageSide> = emptySet(),
    ): BookDTO? {
        require(ImageSide.FRONT !in removeImages) { "The front cover cannot be removed" }
        val existing = bookRepository.findByIdOrNull(isbn) ?: return null
        val newIsbn = if (newBook.isbn == isbn) isbn else validIsbn(newBook.isbn)
        var book = newBook.copy(isbn = newIsbn)
        requireUnusedUrl(book, isbn)

        if (newIsbn != isbn) {
            if (bookRepository.existsById(newIsbn)) {
                throw ResponseStatusException(HttpStatus.CONFLICT, "Another book already has ISBN $newIsbn")
            }
            bookRepository.changeIsbn(isbn, newIsbn)
            storageService.moveTransactional(isbn, newIsbn)
            book = book.copy(barcodes = book.barcodes + BarcodeDTO(isbn, "isbn"))
        }

        if (image != null && !image.isEmpty) {
            storageService.storeTransactional(newIsbn, image)
        }
        storageService.deleteTransactional(newIsbn, removeImages - extraImages.keys)
        storeExtraImages(newIsbn, extraImages)

        val saved = bookRepository.save(book.toEntity(existing.verified))

        barcodeRepository.deleteAllByIsbn(newIsbn)
        saveBarcodes(book)

        return toDTO(saved)
    }

    @Transactional
    fun createBook(
        newBook: BookDTO,
        image: MultipartFile?,
        extraImages: Map<ImageSide, MultipartFile> = emptyMap(),
    ): BookDTO? {
        val book = newBook.copy(isbn = validIsbn(newBook.isbn))
        requireUnusedUrl(book)
        if (bookRepository.existsById(book.isbn)) {
            return null
        }

        if (image != null && !image.isEmpty) {
            storageService.storeTransactional(book.isbn, image)
        }
        storeExtraImages(book.isbn, extraImages)
        val saved = bookRepository.save(book.toEntity())
        saveBarcodes(book)
        return toDTO(saved)
    }

    private fun requireUnusedUrl(
        book: BookDTO,
        currentIsbn: String = book.isbn,
    ) {
        if (bookRepository.findAllByUrlIn(listOf(book.url)).any { it.isbn != book.isbn && it.isbn != currentIsbn }) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Another book already has this URL")
        }
    }

    private fun validIsbn(input: String): String {
        val isbn = IsbnValidator.normalize(input)
        require(IsbnValidator.isValid(isbn)) { "Invalid ISBN: $input" }
        return IsbnValidator.toIsbn13(isbn)
    }

    private fun saveBarcodes(book: BookDTO) = barcodeRepository.saveAll(book.withOwnIsbns().map { it.toEntity(book.isbn) })

    private fun storeExtraImages(
        isbn: String,
        images: Map<ImageSide, MultipartFile>,
    ) = images.forEach { (side, file) ->
        if (!file.isEmpty) storageService.storeTransactional(isbn, file, side)
    }

    @Transactional
    fun deleteBook(isbn: String): Boolean {
        if (!bookRepository.existsById(isbn)) {
            return false
        }

        storageService.deleteTransactional(isbn)
        bookRepository.deleteById(isbn)
        return true
    }

    @Transactional
    fun deleteBooks(isbns: List<String>): Boolean {
        if (isbns.isEmpty()) return true

        val existingBooks = bookRepository.findAllById(isbns)
        if (existingBooks.isEmpty()) return false

        val trashDir = File(storageConfig.imagesDir, ".trash/${System.currentTimeMillis()}")
        trashDir.mkdirs()

        val movedFiles = mutableMapOf<File, File>()
        isbns.forEach { isbn ->
            ImageSide.entries.forEach { side ->
                val file = storageConfig.resolveImagePath(isbn, side)
                if (file.exists()) {
                    val target = File(trashDir, file.name)
                    val success = file.renameTo(target)
                    if (success) movedFiles[file] = target
                }
            }
        }

        bookRepository.deleteAllByIdInBatch(isbns)

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                object : TransactionSynchronization {
                    override fun afterCompletion(status: Int) {
                        when (status) {
                            TransactionSynchronization.STATUS_ROLLED_BACK -> {
                                movedFiles.forEach { (original, fileInTrash) ->
                                    original.parentFile.mkdirs()
                                    fileInTrash.renameTo(original)
                                }

                                trashDir.deleteRecursively()
                            }

                            else -> {
                                trashDir.deleteRecursively()
                            }
                        }
                    }
                },
            )
        }

        return true
    }

    private fun toDTO(
        book: Book,
        cachedBarcodes: List<Barcode>? = null,
    ): BookDTO {
        val barcodes = (cachedBarcodes ?: barcodeRepository.findAllByIsbn(book.isbn)).map { it.toDTO() }
        return book.toDTO(barcodes)
    }

    private fun upsertValidBooks(books: List<BookDTO>) {
        val keyByUrl = bookRepository.findAllByUrlIn(books.map { it.url }).associate { it.url to it.isbn }
        val deduped = bookBatchRepository.deduplicateByPriority(mergeByUrl(books, keyByUrl))
        bookBatchRepository.upsertBooks(deduped.map { it.toEntity() })
        bookBatchRepository.insertBarcodes(deduped.flatMap { it.toBookBarcodeRows() })
    }

    private fun upsertInvalidBooks(books: List<BookDTO>) {
        val keyByUrl = purgatoryBatchRepository.findInvalidIsbnsByUrl(books.map { it.url })
        val deduped = mergeByUrl(books, keyByUrl).distinctBy { it.isbn to it.sourceName }
        purgatoryBatchRepository.upsertBooks(deduped.map { it.toPurgatoryEntity() })

        val purgatoryByKey = purgatoryBatchRepository.findStatesByInvalidIsbn(deduped.map { it.isbn })
        val resolvedBooks =
            deduped.mapNotNull { book ->
                val purgatory = purgatoryByKey[book.isbn to book.sourceName] ?: return@mapNotNull null
                val resolvedIsbn = purgatory.resolvedIsbn ?: return@mapNotNull null
                book.copy(isbn = resolvedIsbn)
            }

        upsertValidBooks(resolvedBooks)

        val purgatoryBarcodeRows =
            deduped.flatMap { book ->
                val p = purgatoryByKey[book.isbn to book.sourceName] ?: return@flatMap emptyList()
                book.barcodes.map { PurgatoryBarcodeRow(p.id, it.value, it.type) }
            }
        purgatoryBatchRepository.insertBarcodes(purgatoryBarcodeRows)
    }

    private fun BookDTO.toBookBarcodeRows() = withOwnIsbns().map { BookBarcodeRow(isbn, it.value, it.type) }

    private fun BookDTO.withOwnIsbns(): List<BarcodeDTO> {
        val listed = barcodes.map { if (it.type == "isbn") it.copy(value = IsbnValidator.normalize(it.value)) else it }
        return (listed + ownIsbns(isbn)).distinctBy { it.value }
    }

    private fun ownIsbns(isbn: String) = listOfNotNull(isbn, IsbnValidator.otherForm(isbn)).map { BarcodeDTO(it, "isbn") }

    private fun mergeByUrl(
        books: List<BookDTO>,
        keyByUrl: Map<String, String>,
    ): List<BookDTO> =
        books.groupBy { it.url }.flatMap { (url, group) ->
            val key =
                keyByUrl[url] ?: group.map { it.isbn }.minWith(compareBy({ !it.startsWith("978") && !it.startsWith("979") }, { it }))
            group.map { if (it.isbn == key) it else it.copy(isbn = key, barcodes = it.barcodes + ownIsbns(it.isbn)) }
        }
}

private val CODE_QUERY = Regex("[0-9Xx-]{4,}")
