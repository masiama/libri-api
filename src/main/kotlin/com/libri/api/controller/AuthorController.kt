package com.libri.api.controller

import com.libri.api.dto.ApprovedAuthorDTO
import com.libri.api.dto.UnapprovedAuthorDTO
import com.libri.api.repository.AuthorRepository
import io.swagger.v3.oas.annotations.Operation
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.web.PageableDefault
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/authors", produces = [MediaType.APPLICATION_JSON_VALUE])
class AuthorController(
    private val authorRepository: AuthorRepository,
) {
    @Operation(operationId = "listUnapprovedAuthors")
    @GetMapping("/unapproved")
    fun listUnapproved(
        @RequestParam(required = false) filter: String?,
        @ParameterObject @PageableDefault(size = 50) pageable: Pageable,
    ): Page<UnapprovedAuthorDTO> = authorRepository.listUnapproved(filter, pageable)

    @Operation(operationId = "listApprovedAuthors")
    @GetMapping("/approved")
    fun listApproved(
        @RequestParam(required = false) filter: String?,
        @ParameterObject @PageableDefault(size = 50) pageable: Pageable,
    ): Page<ApprovedAuthorDTO> = authorRepository.listApproved(filter, pageable)
}
