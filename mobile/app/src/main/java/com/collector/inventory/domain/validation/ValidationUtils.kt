package com.collector.inventory.domain.validation

import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

object Limits {
    const val collectionTypeName = 100
    const val description = 2000
    const val fieldName = 100
    const val viewName = 100
    const val tagName = 60
    const val itemName = 200
    const val text = 5000
    const val textarea = 20000
    const val url = 2048
    const val optionLabel = 120
    const val maxOptions = 200
    const val maxFieldsPerType = 50
    const val maxViewsPerType = 10
    const val maxTagsPerItem = 100
    const val maxFilters = 20
    const val maxInValues = 100
    const val q = 200
    const val maxInt = 2147483647
    const val maxDecimalAbs = 1_000_000_000_000L
    const val maxDecimalPlaces = 6
    const val defaultPageSize = 24
    const val maxPageSize = 100
}

val OPTION_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$")

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)

fun isValidDateString(value: String): Boolean {
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(value)) return false
    val year = value.substring(0, 4).toIntOrNull() ?: return false
    if (year < 1000 || year > 9999) return false
    return try {
        LocalDate.parse(value, DATE_FORMAT)
        true
    } catch (_: DateTimeParseException) {
        false
    }
}

fun isValidHttpUrl(value: String): Boolean {
    return try {
        val uri = URI(value)
        val scheme = uri.scheme?.lowercase()
        (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }
}

fun parseDecimal(raw: String): BigDecimal? = try {
    BigDecimal(raw)
} catch (_: Exception) {
    null
}

fun normalizeDecimal(value: BigDecimal): BigDecimal? {
    if (value.abs() > BigDecimal(Limits.maxDecimalAbs)) return null
    val stripped = value.stripTrailingZeros()
    val scale = maxOf(stripped.scale(), 0)
    if (scale > Limits.maxDecimalPlaces) return null
    return if (stripped.scale() < 0) stripped.setScale(0) else stripped
}

fun decimalToMicros(value: BigDecimal): Long = value.movePointRight(6).setScale(0, RoundingMode.UNNECESSARY).longValueExact()

fun microsCeil(value: BigDecimal): Long = value.movePointRight(6).setScale(0, RoundingMode.CEILING).longValueExact()

fun microsFloor(value: BigDecimal): Long = value.movePointRight(6).setScale(0, RoundingMode.FLOOR).longValueExact()

data class NormalizedOptions(val options: List<SelectOption>)

fun normalizeSelectOptions(raw: List<SelectOption>?): Result<List<SelectOption>> {
    if (raw == null || raw.isEmpty()) return Result.failure(IllegalArgumentException("O campo select precisa de ao menos uma opção."))
    if (raw.size > Limits.maxOptions) return Result.failure(IllegalArgumentException("Máximo de ${Limits.maxOptions} opções por campo."))
    val seen = mutableSetOf<String>()
    val normalized = mutableListOf<SelectOption>()
    for (option in raw) {
        val id = option.id.trim()
        val label = option.label.trim()
        if (!OPTION_ID_PATTERN.matches(id)) {
            return Result.failure(IllegalArgumentException("Cada opção precisa de um id de 1 a 64 caracteres (letras, números, _ ou -)."))
        }
        if (label.length < 1 || label.length > Limits.optionLabel) {
            return Result.failure(IllegalArgumentException("Cada label deve ter entre 1 e ${Limits.optionLabel} caracteres."))
        }
        if (!seen.add(id)) return Result.failure(IllegalArgumentException("Id de opção duplicado: $id."))
        normalized += SelectOption(id, label)
    }
    return Result.success(normalized)
}

fun defaultTextValue(fieldType: FieldType): String = when (fieldType) {
    FieldType.TEXT -> ""
    FieldType.TEXTAREA -> ""
    FieldType.URL -> ""
    FieldType.INTEGER, FieldType.DECIMAL -> ""
    FieldType.DATE -> ""
    FieldType.SELECT -> ""
    FieldType.BOOLEAN -> ""
    FieldType.TAGS -> ""
}

fun JsonArray.toJsonElement(): JsonArray = this
