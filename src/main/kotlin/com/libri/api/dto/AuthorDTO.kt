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
