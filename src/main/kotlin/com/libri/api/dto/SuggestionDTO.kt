package com.libri.api.dto

data class SuggestionDTO(
    val name: String,
    val count: Int,
)

data class AuthorSuggestionDTO(
    val name: String,
    val count: Int,
    val approved: Boolean,
)
