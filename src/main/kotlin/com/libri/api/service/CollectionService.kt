package com.libri.api.service

import com.libri.api.dto.CollectionDTO
import com.libri.api.repository.CollectionRepository
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class CollectionService(
    private val collectionRepository: CollectionRepository,
) {
    fun list(userId: String): List<CollectionDTO> = collectionRepository.list(userId)

    @Transactional
    fun create(
        userId: String,
        name: String,
        parentId: Long?,
    ): CollectionDTO {
        val trimmed = checkName(name)
        if (parentId != null && !collectionRepository.exists(userId, parentId)) {
            fail(HttpStatus.NOT_FOUND, "Collection $parentId not found")
        }
        val id =
            try {
                collectionRepository.insert(userId, parentId, trimmed)
            } catch (_: DuplicateKeyException) {
                fail(HttpStatus.CONFLICT, "A collection called «$trimmed» already exists here")
            }
        return CollectionDTO(id = id, parentId = parentId, name = trimmed, bookCount = 0, totalCount = 0)
    }

    private fun checkName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_NAME) {
            fail(HttpStatus.BAD_REQUEST, "Name must be 1 to $MAX_NAME characters")
        }
        return trimmed
    }

    private fun fail(
        status: HttpStatus,
        message: String,
    ): Nothing = throw ResponseStatusException(status, message)

    private companion object {
        const val MAX_NAME = 100
    }
}
