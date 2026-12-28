package com.collector.inventory.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
enum class FieldType(val wire: String) {
    TEXT("text"),
    TEXTAREA("textarea"),
    INTEGER("integer"),
    DECIMAL("decimal"),
    DATE("date"),
    BOOLEAN("boolean"),
    SELECT("select"),
    TAGS("tags"),
    URL("url");

    companion object {
        fun fromWire(value: String): FieldType? = entries.firstOrNull { it.wire == value }
        val wires: Set<String> = entries.map { it.wire }.toSet()
    }
}

object SystemKeys {
    const val NAME = "name"
    const val CONSERVATION = "conservation"
}

object Defaults {
    const val CONSERVATION_DEFAULT = "good"
    val conservationOptionsJson: JsonElement = kotlinx.serialization.json.Json.parseToJsonElement(
        """[{"id":"mint","label":"Mint"},{"id":"near_mint","label":"Near Mint"},{"id":"excellent","label":"Excellent"},{"id":"good","label":"Good"},{"id":"fair","label":"Fair"},{"id":"poor","label":"Poor"}]"""
    )
}

@Serializable
data class SelectOption(val id: String, val label: String)

data class CollectionType(
    val id: Int,
    val name: String,
    val description: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class FieldDefinition(
    val id: Int,
    val collectionTypeId: Int,
    val name: String,
    val fieldType: FieldType,
    val required: Boolean,
    val options: List<SelectOption>?,
    val defaultValue: JsonElement?,
    val position: Int,
    val isSystem: Boolean,
    val systemKey: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val usageCount: Int = 0,
)

data class ImageView(
    val id: Int,
    val collectionTypeId: Int,
    val name: String,
    val position: Int,
    val createdAt: Long,
    val usageCount: Int = 0,
)

data class Item(
    val id: Int,
    val collectionTypeId: Int,
    val name: String,
    val quantity: Int,
    val customData: Map<String, JsonElement>,
    val createdAt: Long,
    val updatedAt: Long,
)

data class ItemImage(
    val id: Int,
    val itemId: Int,
    val imageViewId: Int,
    val filePath: String,
    val mimeType: String,
    val sizeBytes: Int,
    val createdAt: Long,
    val imageViewName: String = "",
    val viewPosition: Int = 0,
)

data class Tag(
    val id: Int,
    val name: String,
    val createdAt: Long = 0,
)

data class ItemSummary(
    val item: Item,
    val images: List<ItemImage>,
    val tags: List<Tag>,
    val thumbnailKey: String?,
)

data class ItemListMeta(
    val page: Int,
    val pageSize: Int,
    val totalItems: Long,
    val totalPages: Int,
    val totalQuantity: Long,
)

data class ItemListResult(
    val items: List<ItemSummary>,
    val meta: ItemListMeta,
)

data class CollectionTypeSummary(
    val type: CollectionType,
    val itemCount: Int,
    val totalQuantity: Long,
    val fieldCount: Int,
    val imageViewCount: Int,
)

data class CollectionTypeDetail(
    val type: CollectionType,
    val fields: List<FieldDefinition>,
    val views: List<ImageView>,
    val itemCount: Int,
    val totalQuantity: Long,
)

@Serializable
data class TagSelection(val id: Int, val name: String)

fun List<SelectOption>.labelFor(id: String): String? = firstOrNull { it.id == id }?.label

fun JsonElement?.asStringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

fun JsonElement?.asIntOrNull(): Int? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()

fun JsonElement?.asLongOrNull(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()

fun JsonElement?.asBooleanOrNull(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()

fun JsonElement?.asStringListOrNull(): List<String>? =
    this?.takeIf { it is kotlinx.serialization.json.JsonArray }?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.content }

fun JsonElement?.asObjectOrNull(): Map<String, JsonElement>? =
    this?.takeIf { it is kotlinx.serialization.json.JsonObject }?.jsonObject

fun JsonElement?.asJsonArray(): List<JsonElement>? =
    this?.takeIf { it is kotlinx.serialization.json.JsonArray }?.jsonArray

fun JsonElement?.asJsonPrimitiveOrNull(): JsonPrimitive? =
    this?.takeIf { it is JsonPrimitive }?.jsonPrimitive
