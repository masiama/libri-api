package com.libri.api.controller

import com.libri.api.dto.ApprovedAuthorDTO
import com.libri.api.dto.AuthorAliasDTO
import com.libri.api.dto.AuthorNameRequest
import com.libri.api.dto.DetachAuthorResponse
import com.libri.api.dto.MergeAuthorsRequest
import com.libri.api.dto.MergeAuthorsResponse
import com.libri.api.dto.RenameAuthorRequest
import com.libri.api.dto.RenameAuthorResponse
import com.libri.api.dto.UnapprovedAuthorDTO
import com.libri.api.repository.AuthorRepository
import com.libri.api.service.AuthorService
import io.swagger.v3.oas.annotations.Operation
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.web.PageableDefault
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/admin/authors", produces = [MediaType.APPLICATION_JSON_VALUE])
class AuthorController(
    private val authorRepository: AuthorRepository,
    private val authorService: AuthorService,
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

    @Operation(operationId = "approveAuthor")
    @PostMapping("/approved")
    fun approve(
        @RequestBody request: AuthorNameRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ) = authorService.approve(request.name, requireNotNull(jwt.subject) { "Token has no subject" })

    @Operation(operationId = "unapproveAuthor")
    @DeleteMapping("/approved")
    fun unapprove(
        @RequestParam name: String,
    ) = authorService.unapprove(name)

    @Operation(operationId = "mergeAuthors")
    @PostMapping("/merge")
    fun merge(
        @RequestBody request: MergeAuthorsRequest,
        @AuthenticationPrincipal jwt: Jwt,
    ) = MergeAuthorsResponse(
        authorService.merge(request.target, request.names, requireNotNull(jwt.subject) { "Token has no subject" }),
    )

    @Operation(operationId = "detachAuthorAlias")
    @DeleteMapping("/aliases")
    fun detach(
        @RequestParam name: String,
    ): DetachAuthorResponse = authorService.detach(name)

    @Operation(operationId = "renameAuthor")
    @PatchMapping("/approved")
    fun rename(
        @RequestBody request: RenameAuthorRequest,
    ) = RenameAuthorResponse(authorService.rename(request.name, request.newName))

    @Operation(operationId = "getAuthorAlias")
    @GetMapping("/alias")
    fun alias(
        @RequestParam name: String,
    ) = AuthorAliasDTO(authorService.approvedNameFor(name.trim()))
}
