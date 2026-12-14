package com.libri.api.dto

data class CollectionDTO(
    val id: Long,
    val parentId: Long?,
    val name: String,
    val bookCount: Int,
    val totalCount: Int,
)

data class CreateCollectionRequest(
    val name: String,
    val parentId: Long?,
)

data class RenameCollectionRequest(
    val name: String,
)

data class MoveCollectionRequest(
    val parentId: Long?,
)

data class AddCollectionBooksRequest(
    val isbns: List<String>,
)
