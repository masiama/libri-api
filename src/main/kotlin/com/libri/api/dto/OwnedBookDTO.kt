package com.libri.api.dto

data class OwnedBookDTO(
    val book: BookDTO,
    val owned: Boolean,
)
