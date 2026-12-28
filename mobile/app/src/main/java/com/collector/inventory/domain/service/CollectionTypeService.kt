package com.collector.inventory.domain.service

import com.collector.inventory.core.AppLogger
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.error.detail
import com.collector.inventory.domain.error.notFound
import com.collector.inventory.domain.error.validationError
import com.collector.inventory.domain.model.CollectionTypeDetail
import com.collector.inventory.domain.model.CollectionTypeSummary
import com.collector.inventory.domain.model.Defaults
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.repo.CollectionTypeRepository
import com.collector.inventory.domain.repo.ImageStore
import com.collector.inventory.domain.repo.ItemRepository
import com.collector.inventory.domain.repo.TransactionRunner
import com.collector.inventory.domain.validation.FieldValueValidator
import com.collector.inventory.domain.validation.Limits
import com.collector.inventory.domain.validation.Normalization
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

data class FieldCreateInput(
    val name: String,
    val fieldType: FieldType,
    val required: Boolean = false,
    val options: List<SelectOption>? = null,
    val defaultValue: JsonElement? = null,
    val position: Int? = null,
)

data class FieldUpdateInput(
    val name: String? = null,
    val fieldType: FieldType? = null,
    val required: Boolean? = null,
    val options: List<SelectOption>? = null,
    val optionsProvided: Boolean = false,
    val defaultValue: JsonElement? = null,
    val defaultValueProvided: Boolean = false,
    val position: Int? = null,
    val isSystem: Boolean? = null,
)

data class DeleteTypeResult(
    val deleted: Boolean = true,
    val deletedItems: Int,
    val deletedObjects: Int,
    val failedObjects: Int,
    val failedKeys: List<String> = emptyList(),
)

data class DeleteFieldResult(val deleted: Boolean = true, val affectedItems: Int)

class CollectionTypeService(
    private val types: CollectionTypeRepository,
    private val items: ItemRepository,
    private val tx: TransactionRunner,
    private val validator: FieldValueValidator,
    private val imageStore: ImageStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json

    fun observeTypeSummaries(): Flow<List<CollectionTypeSummary>> = types.observeTypeSummaries()

    suspend fun listTypeSummaries(): List<CollectionTypeSummary> = types.listTypeSummaries()

    private suspend fun requireType(id: Int) = types.getType(id) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Tipo de coleção não encontrado.")

    suspend fun getTypeDetail(id: Int): CollectionTypeDetail {
        val type = requireType(id)
        val fields = types.listFields(id)
        val views = types.listViews(id)
        val (itemCount, totalQuantity) = types.getTypeCounts(id)
        return CollectionTypeDetail(type, fields, views, itemCount, totalQuantity)
    }

    private fun validateTypeName(raw: String?): String {
        if (raw == null) throw validationError("Dados inválidos.", listOf(detail("name", "INVALID_NAME", "Informe um texto válido.")))
        val name = Normalization.collapseTrim(raw)
        if (name.length < 1 || name.length > Limits.collectionTypeName) {
            throw validationError("Dados inválidos.", listOf(detail("name", "INVALID_NAME", "Use entre 1 e ${Limits.collectionTypeName} caracteres.")))
        }
        return name
    }

    private fun validateDescription(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.length > Limits.description) {
            throw validationError("Dados inválidos.", listOf(detail("description", "TOO_LONG", "Descrição excede ${Limits.description} caracteres.")))
        }
        return trimmed.ifEmpty { null }
    }

    private fun typeExistsError(): DomainError = DomainError(
        ErrorCodes.COLLECTION_TYPE_EXISTS,
        "Já existe um tipo de coleção com este nome.",
        listOf(detail("name", ErrorCodes.COLLECTION_TYPE_EXISTS, "Já existe um tipo de coleção com este nome.")),
    )

    suspend fun createType(name: String?, description: String?): CollectionTypeDetail {
        val normalizedName = validateTypeName(name)
        val normalizedDescription = validateDescription(description)
        val key = Normalization.key(normalizedName)
        types.findTypeByNameKey(key)?.let { throw typeExistsError() }
        val now = clock()
        val id = try {
            tx.run {
                val typeId = types.insertType(normalizedName, key, normalizedDescription, now)
                types.insertField(
                    typeId, "Nome", "nome", FieldType.TEXT, true, null, null, 0, true, SystemKeys.NAME, now,
                )
                types.insertField(
                    typeId, "Estado de Conservação", "estado de conservação", FieldType.SELECT, true,
                    Defaults.conservationOptionsJson.toString(), "\"${Defaults.CONSERVATION_DEFAULT}\"", 1, true,
                    SystemKeys.CONSERVATION, now,
                )
                types.insertView(typeId, "Principal", "principal", 0, now)
                typeId
            }
        } catch (e: Exception) {
            if (types.findTypeByNameKey(key) != null) throw typeExistsError()
            throw e
        }
        return getTypeDetail(id)
    }

    suspend fun updateType(id: Int, name: String?, description: String?, updateDescription: Boolean = true): CollectionTypeDetail {
        val existing = requireType(id)
        var newName = existing.name
        var newKey = Normalization.key(existing.name)
        if (name != null) {
            newName = validateTypeName(name)
            newKey = Normalization.key(newName)
            if (types.findTypeByNameKey(newKey, excludeId = id) != null) throw typeExistsError()
        }
        val newDescription = if (updateDescription) validateDescription(description) else existing.description
        val now = clock()
        types.updateType(id, newName, newKey, newDescription, now)
        return getTypeDetail(id)
    }

    suspend fun deleteType(id: Int, force: Boolean): DeleteTypeResult {
        val type = requireType(id)
        val (itemCount, _) = types.getTypeCounts(id)
        if (itemCount > 0 && !force) {
            throw DomainError(
                ErrorCodes.COLLECTION_TYPE_HAS_ITEMS,
                "Este tipo possui $itemCount item(ns). Exclua-os antes ou use a exclusão forçada.",
                listOf(
                    detail(
                        "force", ErrorCodes.COLLECTION_TYPE_HAS_ITEMS,
                        "Este tipo possui $itemCount item(ns).",
                        mapOf("itemCount" to itemCount),
                    )
                ),
            )
        }
        val keys = types.listFileKeysForType(id)
        val opId = AppLogger.newOpId()
        tx.run {
            items.deleteItemsForType(id)
            types.deleteType(id)
        }
        var deleted = 0
        var failed = 0
        val failedKeys = mutableListOf<String>()
        for (key in keys) {
            val file = imageStore.resolve(key)
            if (file != null) {
                if (file.delete()) deleted++ else {
                    failed++
                    failedKeys += key
                }
            }
        }
        AppLogger.event(opId, "type.delete", if (failed > 0) "warn" else "success", typeId = type.id, count = itemCount.toLong())
        return DeleteTypeResult(true, itemCount, deleted, failed, failedKeys)
    }

    suspend fun listFields(typeId: Int): List<FieldDefinition> {
        requireType(typeId)
        return types.listFields(typeId)
    }

    private fun encodeOptions(options: List<SelectOption>?): String? =
        options?.let { json.encodeToString(ListSerializer(SelectOption.serializer()), it) }

    suspend fun createField(typeId: Int, input: FieldCreateInput): FieldDefinition {
        requireType(typeId)
        if (types.countFields(typeId) >= Limits.maxFieldsPerType) {
            throw validationError("Limite de campos atingido.", listOf(detail("name", "LIMIT_REACHED", "Máximo de ${Limits.maxFieldsPerType} campos por tipo.")))
        }
        val name = parseFieldName(input.name)
        val key = Normalization.key(name)
        if (types.findFieldByNameKey(typeId, key) != null) {
            throw DomainError(ErrorCodes.FIELD_EXISTS, "Já existe um campo com este nome neste tipo.", listOf(detail("name", ErrorCodes.FIELD_EXISTS, "Já existe um campo com este nome neste tipo.")))
        }
        val options: List<SelectOption>?
        if (input.fieldType == FieldType.SELECT) {
            if (input.options == null) {
                throw DomainError(ErrorCodes.VALIDATION_ERROR, "Options inválidas.", listOf(detail("options", "INVALID_OPTIONS", "Informe as opções do campo select.")))
            }
            options = validator.normalizeSelectOptionsOrThrow(input.options)
        } else {
            if (input.options != null) {
                throw DomainError(ErrorCodes.VALIDATION_ERROR, "Options inválidas.", listOf(detail("options", "INVALID_OPTIONS", "Options só se aplicam a campos do tipo select.")))
            }
            options = null
        }
        val defaultValue = if (input.defaultValue != null) {
            validator.validateDefaultValue(input.fieldType, options, input.defaultValue)
        } else null
        val position = if (input.position != null) {
            if (input.position < 0) throw validationError("Campo obrigatório.", listOf(detail("position", "OUT_OF_RANGE", "Valor mínimo: 0.")))
            input.position
        } else ((types.maxFieldPosition(typeId) ?: -1) + 1)
        val now = clock()
        val id = types.insertField(
            typeId, name, key, input.fieldType, input.required,
            if (input.fieldType == FieldType.SELECT) encodeOptions(options) else null,
            defaultValue?.toString(), position, false, null, now,
        )
        return types.getField(typeId, id)!!
    }

    private fun parseFieldName(raw: String?): String {
        if (raw == null) throw validationError("Texto inválido.", listOf(detail("name", "INVALID_FIELD_NAME", "Informe um texto válido.")))
        val name = Normalization.collapseTrim(raw)
        if (name.length < 1 || name.length > Limits.fieldName) {
            throw validationError("Texto inválido.", listOf(detail("name", "INVALID_FIELD_NAME", "Use entre 1 e ${Limits.fieldName} caracteres.")))
        }
        return name
    }

    suspend fun updateField(typeId: Int, fieldId: Int, input: FieldUpdateInput): FieldDefinition {
        requireType(typeId)
        val existing = types.getField(typeId, fieldId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Campo não encontrado.")
        if (input.fieldType != null && input.fieldType != existing.fieldType) {
            throw DomainError(ErrorCodes.FIELD_TYPE_IMMUTABLE, "O tipo do campo não pode ser alterado.", listOf(detail("fieldType", ErrorCodes.FIELD_TYPE_IMMUTABLE, "O tipo do campo não pode ser alterado.")))
        }
        if (input.isSystem != null && input.isSystem != existing.isSystem) {
            throw DomainError(ErrorCodes.SYSTEM_FIELD_LOCKED, "Campo de sistema não pode ser alterado.", listOf(detail("isSystem", ErrorCodes.SYSTEM_FIELD_LOCKED, "Campo de sistema não pode ser alterado.")))
        }
        var newName = existing.name
        if (input.name != null) {
            val name = parseFieldName(input.name)
            if (name != existing.name) {
                if (existing.isSystem) {
                    throw DomainError(ErrorCodes.SYSTEM_FIELD_LOCKED, "O nome de um campo de sistema não pode ser alterado.", listOf(detail("name", ErrorCodes.SYSTEM_FIELD_LOCKED, "O nome de um campo de sistema não pode ser alterado.")))
                }
                if (types.findFieldByNameKey(typeId, Normalization.key(name), excludeId = existing.id) != null) {
                    throw DomainError(ErrorCodes.FIELD_EXISTS, "Já existe um campo com este nome neste tipo.", listOf(detail("name", ErrorCodes.FIELD_EXISTS, "Já existe um campo com este nome neste tipo.")))
                }
                newName = name
            }
        }
        var newRequired = existing.required
        if (input.required != null) {
            if (existing.isSystem && input.required != existing.required) {
                throw DomainError(ErrorCodes.SYSTEM_FIELD_LOCKED, "A obrigatoriedade de um campo de sistema não pode ser alterada.", listOf(detail("required", ErrorCodes.SYSTEM_FIELD_LOCKED, "A obrigatoriedade de um campo de sistema não pode ser alterada.")))
            }
            newRequired = input.required
        }
        val newPosition = if (input.position != null) {
            if (input.position < 0) throw validationError("Campo obrigatório.", listOf(detail("position", "OUT_OF_RANGE", "Valor mínimo: 0.")))
            input.position
        } else existing.position

        var effectiveOptions: List<SelectOption>? = null
        var optionsJsonOut: String? = null
        if (existing.fieldType == FieldType.SELECT) {
            val normalized = validator.normalizeSelectOptionsOrThrow(if (input.optionsProvided) input.options else existing.options)
            effectiveOptions = normalized
            if (input.optionsProvided) {
                val oldIds = validator.extractOptionIds(FieldType.SELECT, existing.options)
                val newIds = normalized.map { it.id }.toSet()
                val removed = oldIds.filter { it !in newIds }
                if (removed.isNotEmpty()) {
                    val count = types.countItemsUsingOptions(typeId, existing.id, removed)
                    if (count > 0) {
                        throw DomainError(
                            ErrorCodes.SELECT_OPTION_IN_USE,
                            "A opção \"${removed[0]}\" está em uso em $count item(ns) e não pode ser removida.",
                            listOf(
                                detail(
                                    "options", ErrorCodes.SELECT_OPTION_IN_USE,
                                    "A opção \"${removed[0]}\" está em uso em $count item(ns).",
                                    mapOf("optionId" to removed[0], "usageCount" to count),
                                )
                            ),
                        )
                    }
                    val existingDefault = (existing.defaultValue as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                    if (!input.defaultValueProvided && existingDefault != null && existingDefault in removed) {
                        throw DomainError(
                            ErrorCodes.SELECT_OPTION_IN_USE,
                            "A opção \"$existingDefault\" é o valor padrão do campo e não pode ser removida.",
                            listOf(
                                detail(
                                    "options", ErrorCodes.SELECT_OPTION_IN_USE,
                                    "A opção \"$existingDefault\" é o valor padrão do campo.",
                                    mapOf("optionId" to existingDefault, "usageCount" to 0),
                                )
                            ),
                        )
                    }
                }
            }
            optionsJsonOut = encodeOptions(effectiveOptions)
        } else if (input.optionsProvided && input.options != null) {
            throw DomainError(ErrorCodes.VALIDATION_ERROR, "Options inválidas.", listOf(detail("options", "INVALID_OPTIONS", "Options só se aplicam a campos do tipo select.")))
        }

        val effectiveDefault: JsonElement? = if (input.defaultValueProvided) {
            validator.validateDefaultValue(existing.fieldType, effectiveOptions, input.defaultValue)
        } else existing.defaultValue
        val defaultJsonOut: String? = effectiveDefault?.toString()

        val newField = existing.copy(
            name = newName,
            required = newRequired,
            position = newPosition,
            options = if (existing.fieldType == FieldType.SELECT) effectiveOptions else null,
            defaultValue = effectiveDefault,
            updatedAt = clock(),
        )
        types.updateField(newField, optionsJsonOut, defaultJsonOut, newField.updatedAt)
        return types.listFields(typeId).firstOrNull { it.id == fieldId }
            ?: types.getField(typeId, fieldId)!!
    }

    suspend fun deleteField(typeId: Int, fieldId: Int): DeleteFieldResult {
        requireType(typeId)
        val existing = types.getField(typeId, fieldId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Campo não encontrado.")
        if (existing.isSystem) {
            throw DomainError(ErrorCodes.SYSTEM_FIELD_LOCKED, "Campos de sistema não podem ser excluídos.", listOf(detail("fieldId", ErrorCodes.SYSTEM_FIELD_LOCKED, "Campos de sistema não podem ser excluídos.")))
        }
        val now = clock()
        val affected = tx.run {
            val affectedItems = types.removeFieldKeyFromCustomData(typeId, fieldId, now)
            types.deleteField(fieldId)
            if (existing.fieldType == FieldType.TAGS) types.rebuildItemTagsForType(typeId)
            affectedItems
        }
        return DeleteFieldResult(true, affected)
    }

    suspend fun reorderFields(typeId: Int, firstId: Int, secondId: Int) {
        requireType(typeId)
        if (firstId == secondId) return
        val a = types.getField(typeId, firstId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Campo não encontrado.")
        val b = types.getField(typeId, secondId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Campo não encontrado.")
        val now = clock()
        tx.run {
            types.updateFieldPosition(a.id, b.position, now)
            types.updateFieldPosition(b.id, a.position, now)
        }
    }

    suspend fun listViews(typeId: Int): List<ImageView> {
        requireType(typeId)
        return types.listViews(typeId)
    }

    private fun parseViewName(raw: String?): String {
        if (raw == null) throw validationError("Texto inválido.", listOf(detail("name", "INVALID_VIEW_NAME", "Informe um texto válido.")))
        val name = Normalization.collapseTrim(raw)
        if (name.length < 1 || name.length > Limits.viewName) {
            throw validationError("Texto inválido.", listOf(detail("name", "INVALID_VIEW_NAME", "Use entre 1 e ${Limits.viewName} caracteres.")))
        }
        return name
    }

    private fun viewExistsError(): DomainError = DomainError(
        ErrorCodes.IMAGE_VIEW_EXISTS, "Já existe uma view com este nome neste tipo.",
        listOf(detail("name", ErrorCodes.IMAGE_VIEW_EXISTS, "Já existe uma view com este nome neste tipo.")),
    )

    suspend fun createView(typeId: Int, name: String?, position: Int? = null): ImageView {
        requireType(typeId)
        if (types.countViews(typeId) >= Limits.maxViewsPerType) {
            throw DomainError(ErrorCodes.VIEW_LIMIT_REACHED, "Máximo de ${Limits.maxViewsPerType} views de imagem por tipo.")
        }
        val normalized = parseViewName(name)
        val key = Normalization.key(normalized)
        if (types.findViewByNameKey(typeId, key) != null) throw viewExistsError()
        val pos = if (position != null) {
            if (position < 0) throw validationError("Campo obrigatório.", listOf(detail("position", "OUT_OF_RANGE", "Valor mínimo: 0.")))
            position
        } else ((types.maxViewPosition(typeId) ?: -1) + 1)
        val id = types.insertView(typeId, normalized, key, pos, clock())
        return types.listViews(typeId).first { it.id == id }
    }

    suspend fun updateView(typeId: Int, viewId: Int, name: String? = null, position: Int? = null): ImageView {
        requireType(typeId)
        val existing = types.getView(typeId, viewId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "View de imagem não encontrada.")
        var newName = existing.name
        if (name != null) {
            val normalized = parseViewName(name)
            if (normalized != existing.name) {
                if (types.findViewByNameKey(typeId, Normalization.key(normalized), excludeId = existing.id) != null) throw viewExistsError()
                newName = normalized
            }
        }
        val newPosition = if (position != null) {
            if (position < 0) throw validationError("Campo obrigatório.", listOf(detail("position", "OUT_OF_RANGE", "Valor mínimo: 0.")))
            position
        } else existing.position
        types.updateView(existing, newName, Normalization.key(newName), newPosition)
        return types.listViews(typeId).first { it.id == viewId }
    }

    suspend fun deleteView(typeId: Int, viewId: Int) {
        requireType(typeId)
        val existing = types.getView(typeId, viewId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "View de imagem não encontrada.")
        if (types.countViews(typeId) <= 1) {
            throw DomainError(ErrorCodes.LAST_IMAGE_VIEW, "O tipo precisa ter ao menos uma view de imagem.", listOf(detail("viewId", ErrorCodes.LAST_IMAGE_VIEW, "O tipo precisa ter ao menos uma view de imagem.")))
        }
        val imageCount = types.countImagesForView(existing.id)
        if (imageCount > 0) {
            throw DomainError(
                ErrorCodes.VIEW_HAS_IMAGES,
                "Esta view possui $imageCount imagem(ns) vinculada(s) e não pode ser excluída.",
                listOf(detail("viewId", ErrorCodes.VIEW_HAS_IMAGES, "Esta view possui $imageCount imagem(ns).", mapOf("imageCount" to imageCount))),
            )
        }
        types.deleteView(existing.id)
    }

    suspend fun reorderViews(typeId: Int, firstId: Int, secondId: Int) {
        requireType(typeId)
        if (firstId == secondId) return
        val a = types.getView(typeId, firstId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "View de imagem não encontrada.")
        val b = types.getView(typeId, secondId) ?: throw DomainError(ErrorCodes.NOT_FOUND, "View de imagem não encontrada.")
        tx.run {
            types.updateView(a, a.name, Normalization.key(a.name), b.position)
            types.updateView(b, b.name, Normalization.key(b.name), a.position)
        }
    }
}
