package com.collector.inventory.domain.service

import android.database.sqlite.SQLiteConstraintException
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.error.detail
import com.collector.inventory.domain.error.validationError
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.repo.TagRepository
import com.collector.inventory.domain.validation.Limits
import com.collector.inventory.domain.validation.Normalization

class TagService(
    private val tags: TagRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun list(q: String? = null): List<Tag> {
        if (q != null && q.length > Limits.q) {
            throw validationError("Busca inválida.", listOf(detail("q", "TOO_LONG", "A busca deve ter até ${Limits.q} caracteres.")))
        }
        return tags.list(q)
    }

    private fun normalizeName(raw: String?): String {
        if (raw == null) {
            throw validationError("Dados inválidos.", listOf(detail("name", "INVALID_NAME", "Informe o nome da tag.")))
        }
        val name = Normalization.collapseTrim(raw)
        if (name.length < 1 || name.length > Limits.tagName) {
            throw DomainError(
                ErrorCodes.VALIDATION_ERROR,
                "Nome de tag inválido.",
                listOf(detail("name", "INVALID_NAME", "Use entre 1 e ${Limits.tagName} caracteres.")),
            )
        }
        return name
    }

    private fun existsError(existing: Tag): DomainError = DomainError(
        ErrorCodes.TAG_EXISTS,
        "A tag \"${existing.name}\" já existe.",
        listOf(
            detail(
                "name", ErrorCodes.TAG_EXISTS,
                "A tag \"${existing.name}\" já existe.",
                mapOf("existing" to mapOf("id" to existing.id, "name" to existing.name)),
            )
        ),
    )

    suspend fun create(name: String?): Tag {
        val normalized = normalizeName(name)
        val key = Normalization.key(normalized)
        tags.findByNameKey(key)?.let { throw existsError(it) }
        val id = try {
            tags.insert(normalized, key, clock())
        } catch (_: SQLiteConstraintException) {
            tags.findByNameKey(key)?.let { throw existsError(it) }
            throw DomainError(ErrorCodes.TAG_EXISTS, "Já existe uma tag com este nome.")
        }
        return Tag(id, normalized)
    }

    suspend fun getOrCreate(name: String?): Tag {
        val normalized = normalizeName(name)
        val key = Normalization.key(normalized)
        tags.findByNameKey(key)?.let { return it }
        return try {
            val id = tags.insert(normalized, key, clock())
            Tag(id, normalized)
        } catch (_: SQLiteConstraintException) {
            tags.findByNameKey(key) ?: throw DomainError(ErrorCodes.TAG_EXISTS, "Já existe uma tag com este nome.")
        }
    }
}
