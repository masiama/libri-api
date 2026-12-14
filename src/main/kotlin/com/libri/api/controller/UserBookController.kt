package com.libri.api.controller

import com.libri.api.dto.BookDTO
import com.libri.api.service.CollectionService
import com.libri.api.service.UserBookService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.security.Principal

@RestController
@RequestMapping("/api/v1/me/books", produces = [MediaType.APPLICATION_JSON_VALUE])
class UserBookController(
    private val userBookService: UserBookService,
    private val collectionService: CollectionService,
) {
    @Operation(operationId = "listMyBooks")
    @GetMapping
    fun list(
        principal: Principal,
        @RequestParam(defaultValue = "false") unsorted: Boolean,
        @ParameterObject pageable: Pageable,
    ): Page<BookDTO> = userBookService.list(principal.name, unsorted, pageable)

    @Operation(operationId = "listMyBookCollections")
    @GetMapping("/{isbn}/collections")
    fun collections(
        principal: Principal,
        @PathVariable isbn: String,
    ): List<Long> = collectionService.idsForBook(principal.name, isbn)

    @Operation(operationId = "addMyBook")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "201"),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @PutMapping("/{code}")
    fun add(
        principal: Principal,
        @PathVariable code: String,
    ): ResponseEntity<BookDTO> {
        val (book, added) = userBookService.add(principal.name, code) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.status(if (added) HttpStatus.CREATED else HttpStatus.OK).body(book)
    }

    @Operation(operationId = "removeMyBook")
    @ApiResponses(ApiResponse(responseCode = "204", content = [Content()]))
    @DeleteMapping("/{isbn}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun remove(
        principal: Principal,
        @PathVariable isbn: String,
    ) = userBookService.remove(principal.name, isbn)
}
