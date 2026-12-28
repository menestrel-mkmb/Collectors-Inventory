package com.collector.inventory

import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.repo.TagRepository
import com.collector.inventory.domain.validation.FieldValueValidator
import com.collector.inventory.domain.validation.ValueCheck
import com.collector.inventory.domain.validation.isValidDateString
import com.collector.inventory.domain.validation.isValidHttpUrl
import com.collector.inventory.domain.validation.normalizeDecimal
import com.collector.inventory.domain.validation.normalizeSelectOptions
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FieldValueValidatorTest {
    private class FakeTagRepo(vararg initial: Tag) : TagRepository {
        val tags = initial.associateBy { it.id }.toMutableMap()
        var existingIdsCalls = 0
        override suspend fun list(q: String?): List<Tag> = tags.values.toList()
        override suspend fun getById(id: Int): Tag? = tags[id]
        override suspend fun findByNameKey(nameKey: String): Tag? = tags.values.firstOrNull { it.name.lowercase() == nameKey }
        override suspend fun insert(name: String, nameKey: String, now: Long): Int {
            val id = (tags.keys.maxOrNull() ?: 0) + 1
            tags[id] = Tag(id, name, now)
            return id
        }
        override suspend fun existingIds(ids: Set<Int>): Set<Int> {
            existingIdsCalls++
            return ids.filter { it in tags }.toSet()
        }
    }

    private fun field(
        id: Int,
        name: String,
        type: FieldType,
        required: Boolean = false,
        options: List<SelectOption>? = null,
        defaultValue: kotlinx.serialization.json.JsonElement? = null,
        isSystem: Boolean = false,
        systemKey: String? = null,
        position: Int = 0,
    ) = FieldDefinition(id, 1, name, type, required, options, defaultValue, position, isSystem, systemKey, 1, 1)

    @Test
    fun validatesSelectOptions() {
        val ok = normalizeSelectOptions(listOf(SelectOption("a", "A"), SelectOption("b_1", "B")))
        assertTrue(ok.isSuccess)
        assertEquals(2, ok.getOrThrow().size)
        assertTrue(normalizeSelectOptions(emptyList()).isFailure)
        assertTrue(normalizeSelectOptions(listOf(SelectOption("-bad", "X"))).isFailure)
        assertTrue(normalizeSelectOptions(listOf(SelectOption("a", "A"), SelectOption("a", "B"))).isFailure)
        assertTrue(normalizeSelectOptions(listOf(SelectOption("a", " "))).isFailure)
    }

    @Test
    fun preservesFalseAndZeroAndRejectsBadTypes() {
        val validator = FieldValueValidator(FakeTagRepo())
        val boolField = field(1, "Bool", FieldType.BOOLEAN)
        val intField = field(2, "Int", FieldType.INTEGER)
        val decimalField = field(3, "Dec", FieldType.DECIMAL)
        assertEquals(ValueCheck.Ok(JsonPrimitive(false)), validator.checkValueShape(FieldType.BOOLEAN, null, JsonPrimitive(false)))
        assertEquals(ValueCheck.Ok(JsonPrimitive(0)), validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive(0)))
        assertEquals(ValueCheck.Ok(JsonPrimitive(0)), validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive(-0)))
        assertTrue(validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive("1")) is ValueCheck.Fail)
        assertTrue(validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive(1.5)) is ValueCheck.Fail)
        assertTrue(validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive(2147483648L)) is ValueCheck.Fail)
        assertTrue(validator.checkValueShape(FieldType.INTEGER, null, JsonPrimitive(-2147483647)) is ValueCheck.Ok)
        assertTrue(validator.checkValueShape(FieldType.DECIMAL, null, JsonPrimitive("9.8")) is ValueCheck.Fail)
        assertEquals(
            ValueCheck.Ok(JsonPrimitive(BigDecimal("9.8"))),
            validator.checkValueShape(FieldType.DECIMAL, null, kotlinx.serialization.json.Json.parseToJsonElement("9.8")),
        )
        assertTrue(validator.checkValueShape(FieldType.DECIMAL, null, kotlinx.serialization.json.Json.parseToJsonElement("1000000000000.000001")) is ValueCheck.Fail)
        assertTrue(validator.checkValueShape(FieldType.DECIMAL, null, kotlinx.serialization.json.Json.parseToJsonElement("0.0000001")) is ValueCheck.Fail)
        assertTrue(validator.checkValueShape(FieldType.BOOLEAN, null, JsonPrimitive("true")) is ValueCheck.Fail)
        assertEquals(3, listOf(boolField, intField, decimalField).size)
    }

    @Test
    fun decimalValidationAndDatesAndUrls() {
        assertTrue(normalizeDecimal(BigDecimal("0.000001")) != null)
        assertTrue(normalizeDecimal(BigDecimal("0.0000001")) == null)
        assertTrue(normalizeDecimal(BigDecimal("999999999999.999999")) == BigDecimal("999999999999.999999"))
        assertTrue(normalizeDecimal(BigDecimal("1000000000000")) != null)
        assertTrue(normalizeDecimal(BigDecimal("-1000000000000")) != null)
        assertTrue(normalizeDecimal(BigDecimal("9.8000000")) == BigDecimal("9.8"))

        assertTrue(isValidDateString("2024-02-29"))
        assertFalse(isValidDateString("2023-02-29"))
        assertFalse(isValidDateString("2024-13-01"))
        assertFalse(isValidDateString("0001-01-01"))
        assertTrue(isValidDateString("1000-01-01"))
        assertTrue(isValidHttpUrl("https://example.com/a"))
        assertTrue(isValidHttpUrl("http://example.com"))
        assertFalse(isValidHttpUrl("javascript:alert(1)"))
        assertFalse(isValidHttpUrl("ftp://example.com"))
        assertFalse(isValidHttpUrl("not a url"))
    }

    @Test
    fun appliesRequiredDefaultsAndDoesNotMaterializeOptionalDefaults() = runBlocking {
        val repo = FakeTagRepo(Tag(10, "Herói"))
        val validator = FieldValueValidator(repo)
        val name = field(1, "Nome", FieldType.TEXT, true, isSystem = true, systemKey = SystemKeys.NAME, position = 0)
        val conserv = field(2, "Estado", FieldType.SELECT, true, options = listOf(SelectOption("good", "Good")), defaultValue = JsonPrimitive("good"), isSystem = true, systemKey = SystemKeys.CONSERVATION, position = 1)
        val optional = field(3, "Obs", FieldType.TEXT, false, defaultValue = JsonPrimitive("default"))
        val result = validator.validateCustomData(listOf(name, conserv, optional), JsonObject(emptyMap()))
        assertEquals(setOf("2"), result.keys)
        assertEquals(JsonPrimitive("good"), result["2"])
        assertFalse(result.containsKey("3"))

        // false and 0 preserved
        val boolF = field(4, "B", FieldType.BOOLEAN)
        val intF = field(5, "I", FieldType.INTEGER)
        val r2 = validator.validateCustomData(listOf(name, boolF, intF), JsonObject(mapOf("4" to JsonPrimitive(false), "5" to JsonPrimitive(0))))
        assertEquals(JsonPrimitive(false), r2["4"])
        assertEquals(JsonPrimitive(0), r2["5"])

        // empty string/array/null absent -> optional omitted
        val tagsF = field(6, "Tags", FieldType.TAGS)
        val r3 = validator.validateCustomData(listOf(name, optional, tagsF), JsonObject(mapOf("3" to JsonPrimitive(""), "6" to JsonArray(emptyList()))))
        assertTrue(r3.isEmpty())

        val err = try {
            validator.validateCustomData(listOf(name, field(7, "Outro", FieldType.TEXT, true)), JsonObject(mapOf("999" to JsonPrimitive("x"), "1" to JsonPrimitive("x"))))
            null
        } catch (e: DomainError) { e }
        assertEquals("VALIDATION_ERROR", err?.code)
        val codes = err!!.details.map { it.field to it.code }.toSet()
        assertTrue(codes.contains("customData.999" to "UNKNOWN_FIELD"))
        assertTrue(codes.contains("customData.1" to "NAME_NOT_IN_CUSTOM_DATA"))
        assertTrue(codes.contains("customData.7" to "REQUIRED"))
    }

    @Test
    fun validatesTemplateWhenCustomDataOmittedAndBoundsTags() = runBlocking {
        val repo = FakeTagRepo(Tag(5, "A"), Tag(3, "B"))
        val validator = FieldValueValidator(repo)
        val required = field(2, "Obrig", FieldType.TEXT, required = true)
        val err = try {
            validator.validateCustomData(listOf(required), null)
            null
        } catch (e: DomainError) { e }
        assertEquals("REQUIRED", err?.details?.single()?.code)

        val tagsField = field(4, "Tags", FieldType.TAGS)
        val ok = validator.validateCustomData(listOf(tagsField), JsonObject(mapOf("4" to JsonArray(listOf(JsonPrimitive(5), JsonPrimitive(5), JsonPrimitive(3))))))
        assertEquals(JsonArray(listOf(JsonPrimitive(5), JsonPrimitive(3))), ok["4"])

        val tagErr = try {
            validator.validateCustomData(listOf(tagsField), JsonObject(mapOf("4" to JsonArray(listOf(JsonPrimitive(5), JsonPrimitive(77))))))
            null
        } catch (e: DomainError) { e }
        assertEquals("customData.4", tagErr?.details?.single()?.field)
        assertEquals("TAG_NOT_FOUND", tagErr?.details?.single()?.code)

        val tooMany = try {
            validator.validateCustomData(listOf(tagsField), JsonObject(mapOf("4" to JsonArray((1..101).map { JsonPrimitive(it) }))))
            null
        } catch (e: DomainError) { e }
        assertEquals("TOO_MANY_TAGS", tooMany?.details?.first { it.field == "customData.4" }?.code)

        val badTag = try {
            validator.validateCustomData(listOf(tagsField), JsonObject(mapOf("4" to JsonArray(listOf(JsonPrimitive(0))))))
            null
        } catch (e: DomainError) { e }
        assertEquals("INVALID_TAGS", badTag?.details?.single()?.code)
    }

    @Test
    fun validatesDefaultsWithOptionsAndTags() = runBlocking {
        val validator = FieldValueValidator(FakeTagRepo(Tag(1, "A")))
        val options = listOf(SelectOption("ok", "OK"))
        assertEquals(JsonPrimitive("ok"), validator.validateDefaultValue(FieldType.SELECT, options, JsonPrimitive("ok")))
        val err = try {
            validator.validateDefaultValue(FieldType.SELECT, options, JsonPrimitive("nope"))
            null
        } catch (e: DomainError) { e }
        assertEquals("defaultValue", err?.details?.single()?.field)
        assertEquals("INVALID_OPTION", err?.details?.single()?.code)
        assertNull(validator.validateDefaultValue(FieldType.TEXT, null, JsonPrimitive("")))
        assertNull(validator.validateDefaultValue(FieldType.TEXT, null, JsonNull))
        val tagDefault = validator.validateDefaultValue(FieldType.TAGS, null, JsonArray(listOf(JsonPrimitive(1))))
        assertEquals(JsonArray(listOf(JsonPrimitive(1))), tagDefault)
        val missing = try {
            validator.validateDefaultValue(FieldType.TAGS, null, JsonArray(listOf(JsonPrimitive(99))))
            null
        } catch (e: DomainError) { e }
        assertEquals("TAG_NOT_FOUND", missing?.details?.single()?.code)
    }
}
