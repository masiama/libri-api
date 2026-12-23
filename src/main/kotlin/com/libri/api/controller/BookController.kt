package com.libri.api.controller

import com.libri.api.config.ImageSide
import com.libri.api.dto.AuthorSuggestionDTO
import com.libri.api.dto.BookDTO
import com.libri.api.dto.OwnedBookDTO
import com.libri.api.dto.SuggestionDTO
import com.libri.api.service.AuthorSuggestionService
import com.libri.api.service.BookService
import com.libri.api.service.UserBookService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.security.Principal

data class BookBatchDeleteRequest(
    val isbns: List<String>,
)

@RestController
@RequestMapping("/api/v1/books", produces = [MediaType.APPLICATION_JSON_VALUE])
class BookController(
    private val userBookService: UserBookService,
) {
    @Operation(operationId = "searchBooks")
    @GetMapping
    fun search(
        principal: Principal,
        @RequestParam q: String,
    ): List<OwnedBookDTO> = userBookService.search(principal.name, q)

    @Operation(operationId = "getBookByIsbn")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @GetMapping("/{code}")
    fun getByIsbn(
        principal: Principal,
        @PathVariable code: String,
    ): ResponseEntity<OwnedBookDTO> =
        userBookService.lookup(principal.name, code)?.let {
            ResponseEntity.ok(it)
        } ?: ResponseEntity.notFound().build()
}

private fun extraImages(
    back: MultipartFile?,
    spine: MultipartFile?,
): Map<ImageSide, MultipartFile> = listOfNotNull(back?.let { ImageSide.BACK to it }, spine?.let { ImageSide.SPINE to it }).toMap()

@RestController
@RequestMapping("/api/v1/admin/books", produces = [MediaType.APPLICATION_JSON_VALUE])
class AdminBookController(
    private val bookService: BookService,
    private val authorSuggestionService: AuthorSuggestionService,
) {
    @Operation(operationId = "listBooks")
    @GetMapping
    fun list(
        @RequestParam(required = false) filter: String?,
        @RequestParam(required = false) source: String?,
        @RequestParam(required = false) verified: Boolean?,
        @ParameterObject pageable: Pageable,
    ): Page<BookDTO> = bookService.list(pageable, filter, source, verified)

    @Operation(operationId = "listAuthorSuggestions")
    @GetMapping("/authors")
    fun listAuthors(
        @RequestParam(defaultValue = "") q: String,
        @RequestParam(defaultValue = "10") limit: Int,
    ): List<AuthorSuggestionDTO> = authorSuggestionService.search(q, limit.coerceIn(1, 50))

    @Operation(operationId = "listSeriesSuggestions")
    @GetMapping("/series")
    fun listSeries(
        @RequestParam(defaultValue = "") q: String,
        @RequestParam(defaultValue = "10") limit: Int,
    ): List<SuggestionDTO> = bookService.seriesSuggestions(q.trim(), limit.coerceIn(1, 50))

    @Operation(operationId = "createBook")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "404", content = [Content()]),
        ApiResponse(responseCode = "400", content = [Content()]),
    )
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun createBook(
        @RequestPart("book") newBook: BookDTO,
        @RequestPart("file", required = false) image: MultipartFile?,
        @RequestPart("back", required = false) back: MultipartFile?,
        @RequestPart("spine", required = false) spine: MultipartFile?,
    ): ResponseEntity<BookDTO> =
        bookService.createBook(newBook, image, extraImages(back, spine))?.let {
            ResponseEntity.ok(it)
        } ?: ResponseEntity.notFound().build()

    @Operation(operationId = "updateBook")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "404", content = [Content()]),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "409", content = [Content()]),
    )
    @PutMapping("/{isbn}", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun updateBook(
        @PathVariable isbn: String,
        @RequestPart("book") newBook: BookDTO,
        @RequestPart("file", required = false) image: MultipartFile?,
        @RequestPart("back", required = false) back: MultipartFile?,
        @RequestPart("spine", required = false) spine: MultipartFile?,
        @RequestParam(required = false) removeImages: Set<ImageSide>?,
    ): ResponseEntity<BookDTO> =
        bookService.updateBook(isbn, newBook, image, extraImages(back, spine), removeImages.orEmpty())?.let {
            ResponseEntity.ok(it)
        } ?: ResponseEntity.notFound().build()

    @Operation(operationId = "deleteBook")
    @ApiResponses(
        ApiResponse(responseCode = "204", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @DeleteMapping("/{isbn}")
    fun deleteBook(
        @PathVariable isbn: String,
    ): ResponseEntity<Void> =
        if (bookService.deleteBook(isbn)) {
            ResponseEntity.noContent().build()
        } else {
            ResponseEntity.notFound().build()
        }

    @Operation(operationId = "deleteBooksBulk")
    @ApiResponses(
        ApiResponse(responseCode = "204", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @DeleteMapping("/bulk")
    fun deleteBooks(
        @RequestBody request: BookBatchDeleteRequest,
    ): ResponseEntity<Void> =
        if (bookService.deleteBooks(request.isbns)) {
            ResponseEntity.noContent().build()
        } else {
            ResponseEntity.notFound().build()
        }
}
