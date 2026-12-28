package com.collector.inventory.domain.validation

import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.repo.ItemValueRow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

object ItemValuesBuilder {
    fun build(fields: List<FieldDefinition>, customData: Map<String, JsonElement>): List<ItemValueRow> {
        val rows = mutableListOf<ItemValueRow>()
        for (field in fields) {
            if (field.systemKey == SystemKeys.NAME) continue
            val value = customData[field.id.toString()] ?: continue
            when (field.fieldType) {
                FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> {
                    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                    if (text.isEmpty()) continue
                    rows += ItemValueRow(
                        fieldId = field.id,
                        valueText = text,
                        valueSearch = Normalization.search(text),
                    )
                }
                FieldType.DATE -> {
                    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                    rows += ItemValueRow(fieldId = field.id, valueText = text)
                }
                FieldType.SELECT -> {
                    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                    rows += ItemValueRow(fieldId = field.id, valueText = text)
                }
                FieldType.INTEGER -> {
                    val primitive = value as? JsonPrimitive ?: continue
                    if (primitive.isString) continue
                    val number = parseDecimal(primitive.content)?.stripTrailingZeros() ?: continue
                    if (number.scale() > 0) continue
                    rows += ItemValueRow(fieldId = field.id, valueNum = number.longValueExact())
                }
                FieldType.DECIMAL -> {
                    val primitive = value as? JsonPrimitive ?: continue
                    if (primitive.isString) continue
                    val number = parseDecimal(primitive.content) ?: continue
                    rows += ItemValueRow(fieldId = field.id, valueNum = decimalToMicros(number))
                }
                FieldType.BOOLEAN -> {
                    val primitive = value as? JsonPrimitive ?: continue
                    if (primitive.isString) continue
                    val bool = primitive.booleanOrNull ?: continue
                    rows += ItemValueRow(fieldId = field.id, valueNum = if (bool) 1L else 0L)
                }
                FieldType.TAGS -> {
                    val array = value as? JsonArray ?: continue
                    val ids = array.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toIntOrNull() }.distinct()
                    for (id in ids) rows += ItemValueRow(fieldId = field.id, valueNum = id.toLong())
                }
            }
        }
        return rows
    }

    fun tagIdsFromCustomData(fields: List<FieldDefinition>, customData: Map<String, JsonElement>): Set<Int> {
        val ids = mutableSetOf<Int>()
        for (field in fields) {
            if (field.fieldType != FieldType.TAGS) continue
            val value = customData[field.id.toString()] ?: continue
            val array = value as? JsonArray ?: continue
            for (element in array) {
                val id = (element as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()
                if (id != null && id > 0) ids += id
            }
        }
        return ids
    }
}
