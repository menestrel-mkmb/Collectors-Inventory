package com.collector.inventory

import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.filters.ItemFilterSql
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.SystemKeys
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ItemFilterSqlTest {
    private val sql = ItemFilterSql()
    private fun field(id: Int, type: FieldType, options: List<SelectOption>? = null, systemKey: String? = null, name: String = "F$id") =
        FieldDefinition(id, 1, name, type, false, options, null, 0, systemKey != null, systemKey, 1, 1)
    private val fields = listOf(
        field(1, FieldType.TEXT, name = "Nome", systemKey = SystemKeys.NAME),
        field(2, FieldType.TEXT),
        field(3, FieldType.TEXTAREA),
        field(4, FieldType.URL),
        field(5, FieldType.INTEGER),
        field(6, FieldType.DECIMAL),
        field(7, FieldType.DATE),
        field(8, FieldType.BOOLEAN),
        field(9, FieldType.SELECT, listOf(SelectOption("a", "A"), SelectOption("b", "B"))),
        field(10, FieldType.TAGS),
    )

    private fun build(filters: List<FilterSpec>, q: String? = null) = sql.build(1, fields, filters, q)

    private fun spec(id: Int, op: String, value: kotlinx.serialization.json.JsonElement) = FilterSpec(id, op, value)

    private fun errorOf(filters: List<FilterSpec>, q: String? = null): DomainError? = try {
        build(filters, q)
        null
    } catch (e: DomainError) { e }

    @Test
    fun buildsParameterizedConditionsForEveryType() {
        val eqText = build(listOf(spec(2, "eq", JsonPrimitive("x'y"))))
        assertTrue(eqText.whereSql.contains("iv.value_text = ?"))
        assertEquals(listOf(1, 2, "x'y"), eqText.args)
        assertFalse(eqText.whereSql.contains("x'y"))

        val contains = build(listOf(spec(2, "contains", JsonPrimitive("ÁGUIA"))))
        assertTrue(contains.whereSql.contains("instr(iv.value_search, ?) > 0"))
        assertEquals("águia", contains.args.last())

        val inText = build(listOf(spec(2, "in", JsonArray(listOf(JsonPrimitive("a,b"), JsonPrimitive("a,b"), JsonPrimitive("c"))))))
        assertTrue(inText.whereSql.contains("iv.value_text IN (?,?)"))
        assertEquals(listOf(1, 2, "a,b", "c"), inText.args)

        val intGte = build(listOf(spec(5, "gte", JsonPrimitive(-5))))
        assertTrue(intGte.whereSql.contains("iv.value_num >= ?"))
        assertEquals(listOf("1", "5", "-5"), intGte.args.map { it.toString() })

        val decimalEq = build(listOf(spec(6, "eq", JsonPrimitive(9.8))))
        assertTrue(decimalEq.whereSql.contains("iv.value_num = ?"))
        assertEquals(listOf("1", "6", "9800000"), decimalEq.args.map { it.toString() })

        val decimalGte = build(listOf(spec(6, "gte", JsonPrimitive(0.0000015))))
        assertEquals(2L, decimalGte.args.last())

        val dateEq = build(listOf(spec(7, "eq", JsonPrimitive("2024-02-29"))))
        assertTrue(dateEq.whereSql.contains("iv.value_text = ?"))
        assertEquals("2024-02-29", dateEq.args.last())

        val bool = build(listOf(spec(8, "eq", JsonPrimitive(true))))
        assertEquals(1L, bool.args.last())

        val selectIn = build(listOf(spec(9, "in", JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive("b"), JsonPrimitive("a"))))))
        assertTrue(selectIn.whereSql.contains("iv.value_text IN (?,?)"))
        assertEquals(listOf(1, 9, "a", "b"), selectIn.args)

        val tags = build(listOf(spec(10, "contains", JsonPrimitive(42))))
        assertTrue(tags.whereSql.contains("iv.value_num = ?"))
        assertEquals(listOf("1", "10", "42"), tags.args.map { it.toString() })

        val name = build(listOf(spec(1, "contains", JsonPrimitive("Herói"))))
        assertTrue(name.whereSql.contains("instr(items.name_search, ?) > 0"))
        assertEquals("herói", name.args.last())
    }

    @Test
    fun combinesQAndFiltersWithAnd() {
        val prepared = build(listOf(spec(8, "eq", JsonPrimitive(false)), spec(2, "eq", JsonPrimitive("v"))), q = "  Águia  ")
        assertEquals(2, Regex("EXISTS \\(").findAll(prepared.whereSql).count())
        assertTrue(prepared.whereSql.contains("items.collection_type_id = ?"))
        assertTrue(prepared.whereSql.contains("instr(items.name_search, ?) > 0"))
        assertEquals(6, prepared.args.size)
        assertEquals("águia", prepared.args[1])
        assertEquals("v", prepared.args.last())
    }

    @Test
    fun rejectsInvalidFiltersAndInjectionAttempts() {
        val badField = errorOf(listOf(spec(999, "eq", JsonPrimitive("x"))))
        assertEquals("INVALID_FILTERS", badField?.code)
        assertEquals("filters[0].fieldId", badField?.details?.single()?.field)

        val badOp = errorOf(listOf(spec(8, "contains", JsonPrimitive("true"))))
        assertEquals("filters[0].op", badOp?.details?.single()?.field)

        assertEquals("filters[0].value", errorOf(listOf(spec(2, "in", JsonArray(emptyList()))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(5, "eq", JsonPrimitive(1.5))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(5, "eq", JsonPrimitive(2147483648L))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(6, "eq", JsonPrimitive(1_000_000_000_001.0))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(7, "gte", JsonPrimitive("2023-02-29"))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(9, "eq", JsonPrimitive("z"))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(10, "contains", JsonPrimitive(0))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(2, "contains", JsonPrimitive("   "))))?.details?.single()?.field)
        assertEquals("filters[0].value", errorOf(listOf(spec(2, "in", JsonArray((1..101).map { JsonPrimitive("x$it") }))))?.details?.single()?.field)
        assertEquals("INVALID_FILTERS", errorOf((1..21).map { spec(2, "eq", JsonPrimitive("x")) })?.code)
        assertEquals("filters", errorOf((1..21).map { spec(2, "eq", JsonPrimitive("x")) })?.details?.single()?.field)
        assertEquals("VALIDATION_ERROR", errorOf(emptyList(), q = "x".repeat(201))?.code)
    }

    @Test
    fun decimalRangeEdgesAreExact() {
        val lte = build(listOf(spec(6, "lte", kotlinx.serialization.json.Json.parseToJsonElement("9.8000001"))))
        assertEquals(9_800_000L, lte.args.last())
        val eqImpossible = build(listOf(spec(6, "eq", kotlinx.serialization.json.Json.parseToJsonElement("0.0000001"))))
        assertTrue(eqImpossible.whereSql.endsWith("1 = 0"))
    }
}
