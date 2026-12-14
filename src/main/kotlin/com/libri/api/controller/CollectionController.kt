package com.libri.api.controller

import com.libri.api.dto.AddCollectionBooksRequest
import com.libri.api.dto.BookDTO
import com.libri.api.dto.CollectionDTO
import com.libri.api.dto.CreateCollectionRequest
import com.libri.api.dto.MoveCollectionRequest
import com.libri.api.dto.RenameCollectionRequest
import com.libri.api.service.CollectionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.security.Principal

@RestController
@RequestMapping("/api/v1/me/collections", produces = [MediaType.APPLICATION_JSON_VALUE])
class CollectionController(
    private val collectionService: CollectionService,
) {
    @Operation(operationId = "listMyCollections")
    @GetMapping
    fun list(principal: Principal): List<CollectionDTO> = collectionService.list(principal.name)

    @Operation(operationId = "listMyCollectionBooks")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @GetMapping("/{id}/books")
    fun books(
        principal: Principal,
        @PathVariable id: Long,
        @RequestParam(defaultValue = "false") includeSub: Boolean,
        @ParameterObject pageable: Pageable,
    ): Page<BookDTO> = collectionService.books(principal.name, id, includeSub, pageable)

    @Operation(operationId = "createMyCollection")
    @ApiResponses(
        ApiResponse(responseCode = "201"),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
        ApiResponse(responseCode = "409", content = [Content()]),
    )
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(
        principal: Principal,
        @RequestBody request: CreateCollectionRequest,
    ): CollectionDTO = collectionService.create(principal.name, request.name, request.parentId)

    @Operation(operationId = "renameMyCollection")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
        ApiResponse(responseCode = "409", content = [Content()]),
    )
    @PatchMapping("/{id}")
    fun rename(
        principal: Principal,
        @PathVariable id: Long,
        @RequestBody request: RenameCollectionRequest,
    ): CollectionDTO = collectionService.rename(principal.name, id, request.name)

    @Operation(operationId = "moveMyCollection")
    @ApiResponses(
        ApiResponse(responseCode = "200"),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
        ApiResponse(responseCode = "409", content = [Content()]),
    )
    @PutMapping("/{id}/parent")
    fun move(
        principal: Principal,
        @PathVariable id: Long,
        @RequestBody request: MoveCollectionRequest,
    ): CollectionDTO = collectionService.move(principal.name, id, request.parentId)

    @Operation(operationId = "deleteMyCollection")
    @ApiResponses(
        ApiResponse(responseCode = "204", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(
        principal: Principal,
        @PathVariable id: Long,
    ) = collectionService.delete(principal.name, id)

    @Operation(operationId = "addMyCollectionBooks")
    @ApiResponses(
        ApiResponse(responseCode = "204", content = [Content()]),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @PutMapping("/{id}/books")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun addBooks(
        principal: Principal,
        @PathVariable id: Long,
        @RequestBody request: AddCollectionBooksRequest,
    ) = collectionService.addBooks(principal.name, id, request.isbns)

    @Operation(operationId = "removeMyCollectionBook")
    @ApiResponses(
        ApiResponse(responseCode = "204", content = [Content()]),
        ApiResponse(responseCode = "400", content = [Content()]),
        ApiResponse(responseCode = "404", content = [Content()]),
    )
    @DeleteMapping("/{id}/books")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeBook(
        principal: Principal,
        @PathVariable id: Long,
        @RequestParam isbn: String,
    ) = collectionService.removeBook(principal.name, id, isbn)
}
