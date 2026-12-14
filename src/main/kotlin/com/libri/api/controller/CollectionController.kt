package com.libri.api.controller

import com.libri.api.dto.CollectionDTO
import com.libri.api.dto.CreateCollectionRequest
import com.libri.api.service.CollectionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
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
}
