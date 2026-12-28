package com.collector.inventory.domain.filters

import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.error.detail
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.validation.Limits
import com.collector.inventory.domain.validation.Normalization
import com.collector.inventory.domain.validation.isValidDateString
import com.collector.inventory.domain.validation.microsCeil
import com.collector.inventory.domain.validation.microsFloor
import com.collector.inventory.domain.validation.parseDecimal
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal

@Serializable
data class FilterSpec(
    val fieldId: Int,
    val op: String,
    val value: JsonElement,
)

data class PreparedFilter(
    val whereSql: String,
    val args: List<Any>,
)

class ItemFilterSql {
    private val allowedOps = mapOf(
        FieldType.TEXT to setOf("eq", "contains", "in"),
        FieldType.TEXTAREA to setOf("eq", "contains", "in"),
        FieldType.URL to setOf("eq", "contains", "in"),
        FieldType.INTEGER to setOf("eq", "gte", "lte", "in"),
        FieldType.DECIMAL to setOf("eq", "gte", "lte", "in"),
        FieldType.DATE to setOf("eq", "gte", "lte", "in"),
        FieldType.BOOLEAN to setOf("eq"),
        FieldType.SELECT to setOf("eq", "in"),
        FieldType.TAGS to setOf("contains"),
    )

    fun build(typeId: Int, fields: List<FieldDefinition>, filters: List<FilterSpec>, q: String?): PreparedFilter {
        val conditions = mutableListOf("items.collection_type_id = ?")
        val args = mutableListOf<Any>(typeId)

        if (q != null) {
            if (q.length > Limits.q) {
                throw DomainError(
                    ErrorCodes.VALIDATION_ERROR,
                    "Busca inválida.",
                    listOf(detail("q", "TOO_LONG", "A busca deve ter até ${Limits.q} caracteres.")),
                )
            }
            val term = q.trim()
            if (term.isNotEmpty()) {
                conditions += "instr(items.name_search, ?) > 0"
                args.add(Normalization.search(term))
            }
        }

        if (filters.size > Limits.maxFilters) {
            throw DomainError(
                ErrorCodes.INVALID_FILTERS,
                "Filtros inválidos.",
                listOf(detail("filters", "TOO_MANY_FILTERS", "Máximo de ${Limits.maxFilters} filtros.")),
            )
        }

        val fieldById = fields.associateBy { it.id }
        filters.forEachIndexed { index, filter ->
            fun fail(part: String, code: String, message: String): Nothing {
                val field = if (part.isEmpty()) "filters[$index]" else "filters[$index].$part"
                throw DomainError(ErrorCodes.INVALID_FILTERS, "Filtros inválidos.", listOf(detail(field, code, message)))
            }

            val field = fieldById[filter.fieldId]
                ?: fail("fieldId", "INVALID_FILTER_FIELD", "Campo não pertence ao tipo de coleção.")
            val isNameField = field.systemKey == SystemKeys.NAME ||
                (field.isSystem && field.systemKey == null && field.fieldType == FieldType.TEXT && field.name == "Nome")
            val type = if (isNameField) FieldType.TEXT else field.fieldType
            val ops = allowedOps[type].orEmpty()
            if (filter.op !in ops) {
                fail("op", "INVALID_FILTER_OPERATOR", "Operador \"${filter.op}\" não é permitido para o tipo ${type.wire}.")
            }
            val value = filter.value
            val fieldIdArg = field.id

            if (isNameField) {
                when (filter.op) {
                    "eq" -> {
                        val text = validateScalarString(type, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um texto.")
                        conditions += "items.name = ?"
                        args.add(text)
                    }
                    "contains" -> {
                        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                        if (text == null || text.trim().isEmpty() || text.length > Limits.text) {
                            fail("value", "INVALID_FILTER_VALUE", "Informe um texto não vazio.")
                        }
                        conditions += "instr(items.name_search, ?) > 0"
                        args.add(Normalization.search(text))
                    }
                    "in" -> {
                        val strings = validateStringIn(type, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe uma lista não vazia.")
                        if (strings.isEmpty()) {
                            conditions += "1 = 0"
                        } else {
                            conditions += "items.name IN (${strings.joinToString(",") { "?" }})"
                            args.addAll(strings)
                        }
                    }
                }
                return@forEachIndexed
            }

            when (filter.op) {
                "eq" -> {
                    when (type) {
                        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> {
                            val text = validateScalarString(type, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um texto.")
                            conditions += existsCondition("iv.value_text = ?")
                            args.addAll(listOf(fieldIdArg, text))
                        }
                        FieldType.SELECT -> {
                            val id = validateSelectId(field, value) ?: fail("value", "INVALID_FILTER_VALUE", "Selecione uma opção válida.")
                            conditions += existsCondition("iv.value_text = ?")
                            args.addAll(listOf(fieldIdArg, id))
                        }
                        FieldType.DATE -> {
                            val date = validateDate(value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe uma data YYYY-MM-DD válida.")
                            conditions += existsCondition("iv.value_text = ?")
                            args.addAll(listOf(fieldIdArg, date))
                        }
                        FieldType.BOOLEAN -> {
                            val bool = validateBoolean(value) ?: fail("value", "INVALID_FILTER_VALUE", "Use true ou false.")
                            conditions += existsCondition("iv.value_num = ?")
                            args.addAll(listOf(fieldIdArg, if (bool) 1L else 0L))
                        }
                        FieldType.INTEGER -> {
                            val num = validateNumber(FieldType.INTEGER, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um inteiro dentro do limite.")
                            conditions += existsCondition("iv.value_num = ?")
                            args.addAll(listOf(fieldIdArg, num.longValueExact()))
                        }
                        FieldType.DECIMAL -> {
                            val num = validateNumber(FieldType.DECIMAL, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um número válido.")
                            val scaled = num.movePointRight(Limits.maxDecimalPlaces).stripTrailingZeros()
                            if (scaled.scale() > 0) {
                                conditions += "1 = 0"
                            } else {
                                conditions += existsCondition("iv.value_num = ?")
                                args.addAll(listOf(fieldIdArg, scaled.longValueExact()))
                            }
                        }
                        FieldType.TAGS -> fail("op", "INVALID_FILTER_OPERATOR", "Operador \"eq\" não é permitido para o tipo tags.")
                    }
                }
                "contains" -> {
                    if (type == FieldType.TAGS) {
                        val tagId = validateTagId(value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um id inteiro de tag válido.")
                        conditions += existsCondition("iv.value_num = ?")
                        args.addAll(listOf(fieldIdArg, tagId))
                    } else {
                        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                        val max = when (type) {
                            FieldType.TEXTAREA -> Limits.textarea
                            FieldType.URL -> Limits.url
                            else -> Limits.text
                        }
                        if (text == null || text.trim().isEmpty() || text.length > max) {
                            fail("value", "INVALID_FILTER_VALUE", "Informe um texto não vazio.")
                        }
                        conditions += existsCondition("instr(iv.value_search, ?) > 0")
                        args.addAll(listOf(fieldIdArg, Normalization.search(text)))
                    }
                }
                "in" -> {
                    when (type) {
                        FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> {
                            val strings = validateStringIn(type, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe uma lista não vazia.")
                            if (strings.isEmpty()) conditions += "1 = 0" else {
                                conditions += existsCondition("iv.value_text IN (${strings.joinToString(",") { "?" }})")
                                args.add(fieldIdArg)
                                args.addAll(strings)
                            }
                        }
                        FieldType.SELECT -> {
                            val raw = value as? JsonArray
                            if (raw == null || raw.isEmpty() || raw.size > Limits.maxInValues) {
                                fail("value", "INVALID_FILTER_VALUE", "Informe uma lista não vazia.")
                            }
                            val ids = raw.map { validateSelectId(field, it) ?: fail("value", "INVALID_FILTER_VALUE", "Selecione uma opção válida.") }.distinct()
                            conditions += existsCondition("iv.value_text IN (${ids.joinToString(",") { "?" }})")
                            args.add(fieldIdArg)
                            args.addAll(ids)
                        }
                        FieldType.DATE -> {
                            val raw = value as? JsonArray
                            if (raw == null || raw.isEmpty() || raw.size > Limits.maxInValues) {
                                fail("value", "INVALID_FILTER_VALUE", "Informe uma lista não vazia.")
                            }
                            val dates = raw.map { validateDate(it) ?: fail("value", "INVALID_FILTER_VALUE", "Informe uma data YYYY-MM-DD válida.") }.distinct()
                            conditions += existsCondition("iv.value_text IN (${dates.joinToString(",") { "?" }})")
                            args.add(fieldIdArg)
                            args.addAll(dates)
                        }
                        FieldType.INTEGER, FieldType.DECIMAL -> {
                            val raw = value as? JsonArray
                            if (raw == null || raw.isEmpty() || raw.size > Limits.maxInValues) {
                                fail("value", "INVALID_FILTER_VALUE", "Informe uma lista não vazia.")
                            }
                            val nums = raw.map { validateNumber(type, it) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um número válido.") }
                            val longs = if (type == FieldType.INTEGER) {
                                nums.map { it.longValueExact() }
                            } else {
                                nums.mapNotNull { n ->
                                    val scaled = n.movePointRight(Limits.maxDecimalPlaces).stripTrailingZeros()
                                    if (scaled.scale() > 0) null else scaled.longValueExact()
                                }
                            }.distinct()
                            if (longs.isEmpty()) conditions += "1 = 0" else {
                                conditions += existsCondition("iv.value_num IN (${longs.joinToString(",") { "?" }})")
                                args.add(fieldIdArg)
                                args.addAll(longs)
                            }
                        }
                        else -> fail("op", "INVALID_FILTER_OPERATOR", "Operador \"in\" não é permitido para o tipo ${type.wire}.")
                    }
                }
                "gte", "lte" -> {
                    val comparator = if (filter.op == "gte") ">=" else "<="
                    when (type) {
                        FieldType.DATE -> {
                            val date = validateDate(value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe uma data YYYY-MM-DD válida.")
                            conditions += existsCondition("iv.value_text $comparator ?")
                            args.addAll(listOf(fieldIdArg, date))
                        }
                        FieldType.INTEGER -> {
                            val num = validateNumber(FieldType.INTEGER, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um inteiro dentro do limite.")
                            conditions += existsCondition("iv.value_num $comparator ?")
                            args.addAll(listOf(fieldIdArg, num.longValueExact()))
                        }
                        FieldType.DECIMAL -> {
                            val num = validateNumber(FieldType.DECIMAL, value) ?: fail("value", "INVALID_FILTER_VALUE", "Informe um número válido.")
                            val micros = if (filter.op == "gte") microsCeil(num) else microsFloor(num)
                            conditions += existsCondition("iv.value_num $comparator ?")
                            args.addAll(listOf(fieldIdArg, micros))
                        }
                        else -> fail("op", "INVALID_FILTER_OPERATOR", "Operador \"${filter.op}\" não é permitido para o tipo ${type.wire}.")
                    }
                }
            }
        }
        return PreparedFilter(conditions.joinToString(" AND "), args)
    }

    private fun existsCondition(condition: String): String =
        "EXISTS (SELECT 1 FROM item_values iv WHERE iv.item_id = items.id AND iv.field_id = ? AND $condition)"

    private fun validateScalarString(type: FieldType, value: JsonElement): String? {
        val primitive = value as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        val text = primitive.content
        val max = when (type) {
            FieldType.TEXTAREA -> Limits.textarea
            FieldType.URL -> Limits.url
            else -> Limits.text
        }
        if (text.length > max) return null
        return text
    }

    private fun validateStringIn(type: FieldType, value: JsonElement): List<String>? {
        val raw = value as? JsonArray ?: return null
        if (raw.isEmpty() || raw.size > Limits.maxInValues) return null
        val out = mutableListOf<String>()
        for (item in raw) {
            val text = validateScalarString(type, item) ?: return null
            if (text !in out) out += text
        }
        return out
    }

    private fun validateSelectId(field: FieldDefinition, value: JsonElement): String? {
        val primitive = value as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        val id = primitive.content
        return id.takeIf { field.options?.any { option -> option.id == id } == true }
    }

    private fun validateDate(value: JsonElement): String? {
        val primitive = value as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content.takeIf { isValidDateString(it) }
    }

    private fun validateBoolean(value: JsonElement): Boolean? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.content.toBooleanStrictOrNull()
    }

    private fun validateNumber(type: FieldType, value: JsonElement): BigDecimal? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val number = parseDecimal(primitive.content) ?: return null
        if (type == FieldType.INTEGER) {
            val stripped = number.stripTrailingZeros()
            if (stripped.scale() > 0) return null
            if (stripped.abs() > BigDecimal(Limits.maxInt)) return null
            return stripped
        }
        if (number.abs() > BigDecimal(Limits.maxDecimalAbs)) return null
        return number
    }

    private fun validateTagId(value: JsonElement): Long? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val number = parseDecimal(primitive.content) ?: return null
        val stripped = number.stripTrailingZeros()
        if (stripped.scale() > 0) return null
        if (stripped < BigDecimal.ONE || stripped > BigDecimal(Limits.maxInt)) return null
        return stripped.longValueExact()
    }
}
