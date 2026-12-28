package com.collector.inventory.domain.validation

import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.error.detail
import com.collector.inventory.domain.error.validationError
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.repo.TagRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

sealed interface ValueCheck {
    data class Ok(val value: JsonElement) : ValueCheck
    data class Fail(val code: String, val message: String) : ValueCheck
}

class FieldValueValidator(private val tagRepository: TagRepository) {

    fun isAbsent(value: JsonElement?, fieldType: FieldType? = null): Boolean {
        if (value == null || value is JsonNull) return true
        if (value is JsonPrimitive) {
            if (value.isString && value.content.trim().isEmpty()) return true
            return false
        }
        if (value is JsonArray && fieldType == FieldType.TAGS && value.isEmpty()) return true
        return false
    }

    fun normalizeSelectOptionsOrThrow(options: List<SelectOption>?): List<SelectOption> {
        val result = normalizeSelectOptions(options)
        if (result.isFailure) {
            throw DomainError(
                ErrorCodes.VALIDATION_ERROR,
                "Options inválidas.",
                listOf(detail("options", "INVALID_OPTIONS", result.exceptionOrNull()?.message ?: "Options inválidas.")),
            )
        }
        return result.getOrThrow()
    }

    fun extractOptionIds(fieldType: FieldType, options: List<SelectOption>?): List<String> =
        if (fieldType != FieldType.SELECT) emptyList() else normalizeSelectOptions(options).getOrNull()?.map { it.id }.orEmpty()

    fun checkValueShape(fieldType: FieldType, options: List<SelectOption>?, raw: JsonElement): ValueCheck {
        when (fieldType) {
            FieldType.TEXT, FieldType.TEXTAREA -> {
                if (raw !is JsonPrimitive || !raw.isString) return ValueCheck.Fail("INVALID_TYPE", "Informe um texto.")
                val max = if (fieldType == FieldType.TEXTAREA) Limits.textarea else Limits.text
                val value = if (fieldType == FieldType.TEXTAREA) raw.content else raw.content.trim()
                if (value.length > max) return ValueCheck.Fail("TOO_LONG", "Texto excede $max caracteres.")
                return ValueCheck.Ok(JsonPrimitive(value))
            }
            FieldType.INTEGER -> {
                if (raw !is JsonPrimitive || raw.isString) return ValueCheck.Fail("INVALID_INTEGER", "Informe um número inteiro.")
                val number = parseDecimal(raw.content) ?: return ValueCheck.Fail("INVALID_INTEGER", "Informe um número inteiro.")
                val normalized = number.stripTrailingZeros()
                if (normalized.scale() > 0) return ValueCheck.Fail("INVALID_INTEGER", "Informe um número inteiro.")
                if (normalized.abs() > BigDecimal(Limits.maxInt)) return ValueCheck.Fail("OUT_OF_RANGE", "Número inteiro fora do limite permitido.")
                return ValueCheck.Ok(JsonPrimitive(normalized.toInt()))
            }
            FieldType.DECIMAL -> {
                if (raw !is JsonPrimitive || raw.isString) return ValueCheck.Fail("INVALID_DECIMAL", "Informe um número decimal.")
                val number = parseDecimal(raw.content) ?: return ValueCheck.Fail("INVALID_DECIMAL", "Informe um número decimal.")
                val normalized = normalizeDecimal(number)
                    ?: return ValueCheck.Fail("OUT_OF_RANGE", "Decimal deve ter até ${Limits.maxDecimalPlaces} casas e magnitude máxima de ${Limits.maxDecimalAbs}.")
                return ValueCheck.Ok(JsonPrimitive(normalized))
            }
            FieldType.DATE -> {
                if (raw !is JsonPrimitive || !raw.isString || !isValidDateString(raw.content)) {
                    return ValueCheck.Fail("INVALID_DATE", "Informe uma data válida no formato YYYY-MM-DD.")
                }
                return ValueCheck.Ok(JsonPrimitive(raw.content))
            }
            FieldType.BOOLEAN -> {
                if (raw !is JsonPrimitive || raw.isString) return ValueCheck.Fail("INVALID_BOOLEAN", "Informe true ou false.")
                val bool = raw.content.toBooleanStrictOrNull() ?: return ValueCheck.Fail("INVALID_BOOLEAN", "Informe true ou false.")
                return ValueCheck.Ok(JsonPrimitive(bool))
            }
            FieldType.SELECT -> {
                val normalized = normalizeSelectOptions(options)
                if (normalized.isFailure) {
                    return ValueCheck.Fail("INVALID_OPTIONS", normalized.exceptionOrNull()?.message ?: "Options inválidas.")
                }
                val id = (raw as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (id == null || normalized.getOrThrow().none { it.id == id }) {
                    return ValueCheck.Fail("INVALID_OPTION", "Selecione uma opção válida.")
                }
                return ValueCheck.Ok(JsonPrimitive(id))
            }
            FieldType.TAGS -> {
                if (raw !is JsonArray) return ValueCheck.Fail("INVALID_TAGS", "Informe uma lista de ids de tag.")
                if (raw.size > Limits.maxTagsPerItem) return ValueCheck.Fail("TOO_MANY_TAGS", "Máximo de ${Limits.maxTagsPerItem} tags.")
                val ids = mutableListOf<Int>()
                val seen = mutableSetOf<Int>()
                for (element in raw) {
                    val primitive = element as? JsonPrimitive ?: return ValueCheck.Fail("INVALID_TAGS", "Cada tag deve ser um id inteiro positivo válido.")
                    if (primitive.isString) return ValueCheck.Fail("INVALID_TAGS", "Cada tag deve ser um id inteiro positivo válido.")
                    val number = parseDecimal(primitive.content) ?: return ValueCheck.Fail("INVALID_TAGS", "Cada tag deve ser um id inteiro positivo válido.")
                    val stripped = number.stripTrailingZeros()
                    if (stripped.scale() > 0 || stripped < BigDecimal.ONE || stripped > BigDecimal(Limits.maxInt)) {
                        return ValueCheck.Fail("INVALID_TAGS", "Cada tag deve ser um id inteiro positivo válido.")
                    }
                    val id = stripped.toInt()
                    if (seen.add(id)) ids += id
                }
                return ValueCheck.Ok(JsonArray(ids.map { JsonPrimitive(it) }))
            }
            FieldType.URL -> {
                if (raw !is JsonPrimitive || !raw.isString) return ValueCheck.Fail("INVALID_URL", "Informe uma URL.")
                val value = raw.content.trim()
                if (value.length > Limits.url || !isValidHttpUrl(value)) {
                    return ValueCheck.Fail("INVALID_URL", "Informe uma URL http(s) válida.")
                }
                return ValueCheck.Ok(JsonPrimitive(value))
            }
        }
    }

    suspend fun validateDefaultValue(
        fieldType: FieldType,
        options: List<SelectOption>?,
        raw: JsonElement?,
        field: String = "defaultValue",
    ): JsonElement? {
        if (raw == null || raw is JsonNull) return null
        if (isAbsent(raw, fieldType)) return null
        val check = checkValueShape(fieldType, options, raw)
        if (check is ValueCheck.Fail) {
            throw validationError("Valor padrão inválido.", listOf(detail(field, check.code, check.message)))
        }
        val value = (check as ValueCheck.Ok).value
        if (fieldType == FieldType.TAGS) {
            val ids = (value as JsonArray).map { it.jsonPrimitive.intContent() }
            val existing = tagRepository.existingIds(ids.toSet())
            val missing = ids.filter { it !in existing }
            if (missing.isNotEmpty()) {
                throw validationError(
                    "Valor padrão inválido.",
                    listOf(detail(field, "TAG_NOT_FOUND", "Tag(s) não encontrada(s): ${missing.joinToString(", ")}.")),
                )
            }
        }
        return value
    }

    suspend fun validateCustomData(fields: List<FieldDefinition>, rawCustomData: JsonElement?): Map<String, JsonElement> {
        val input: JsonObject = when {
            rawCustomData == null || rawCustomData is JsonNull -> JsonObject(emptyMap())
            rawCustomData is JsonObject -> rawCustomData
            else -> throw validationError(
                "Dados inválidos.",
                listOf(detail("customData", "INVALID_TYPE", "customData deve ser um objeto.")),
            )
        }
        val nameField = fields.firstOrNull { it.systemKey == SystemKeys.NAME }
        val fieldByKey = fields.associateBy { it.id.toString() }
        val errors = mutableListOf<com.collector.inventory.domain.error.ErrorDetail>()
        val normalized = linkedMapOf<String, JsonElement>()
        val tagFields = mutableListOf<Pair<FieldDefinition, List<Int>>>()

        for (key in input.keys) {
            if (nameField != null && key == nameField.id.toString()) {
                errors += detail("customData.$key", "NAME_NOT_IN_CUSTOM_DATA", "O nome do item deve ser enviado no campo name.")
            } else if (key !in fieldByKey) {
                errors += detail("customData.$key", "UNKNOWN_FIELD", "Campo desconhecido para este tipo.")
            }
        }

        for (field in fields) {
            if (field.systemKey == SystemKeys.NAME) continue
            val key = field.id.toString()
            val rawValue = input[key]
            if (isAbsent(rawValue, field.fieldType)) {
                if (field.required) {
                    val default = field.defaultValue
                    if (default != null && default !is JsonNull) {
                        val check = checkValueShape(field.fieldType, field.options, default)
                        if (check is ValueCheck.Ok) {
                            normalized[key] = check.value
                            if (field.fieldType == FieldType.TAGS) {
                                tagFields += field to (check.value as JsonArray).map { it.jsonPrimitive.intContent() }
                            }
                        } else {
                            errors += detail("customData.$key", "REQUIRED", "O campo \"${field.name}\" é obrigatório.")
                        }
                    } else {
                        errors += detail("customData.$key", "REQUIRED", "O campo \"${field.name}\" é obrigatório.")
                    }
                }
                continue
            }
            val check = checkValueShape(field.fieldType, field.options, rawValue!!)
            if (check is ValueCheck.Fail) {
                errors += detail("customData.$key", check.code, "\"${field.name}\": ${check.message}")
                continue
            }
            val value = (check as ValueCheck.Ok).value
            normalized[key] = value
            if (field.fieldType == FieldType.TAGS) {
                tagFields += field to (value as JsonArray).map { it.jsonPrimitive.intContent() }
            }
        }

        if (tagFields.isNotEmpty()) {
            val allIds = tagFields.flatMap { it.second }.toSet()
            if (allIds.isNotEmpty()) {
                val existing = tagRepository.existingIds(allIds)
                for ((field, ids) in tagFields) {
                    val missing = ids.filter { it !in existing }
                    if (missing.isNotEmpty()) {
                        errors += detail(
                            "customData.${field.id}",
                            "TAG_NOT_FOUND",
                            "Tag(s) não encontrada(s): ${missing.joinToString(", ")}.",
                        )
                    }
                }
            }
        }
        if (errors.isNotEmpty()) throw validationError("Dados inválidos.", errors)
        return normalized
    }
}

fun JsonPrimitive.intContent(): Int = content.toInt()
