package com.libri.api.dto

data class UnapprovedAuthorDTO(
    val name: String,
    val count: Long,
)

data class ApprovedAuthorDTO(
    val name: String,
    val count: Long,
    val aliases: List<String>,
)

data class AuthorNameRequest(
    val name: String,
)

data class MergeAuthorsRequest(
    val target: String,
    val names: List<String>,
)

data class MergeAuthorsResponse(
    val books: Int,
)

data class RenameAuthorRequest(
    val name: String,
    val newName: String,
)

data class RenameAuthorResponse(
    val books: Int,
)

data class DetachAuthorResponse(
    val restored: Int,
    val skipped: Int,
)

data class AuthorAliasDTO(
    val approved: String?,
)
