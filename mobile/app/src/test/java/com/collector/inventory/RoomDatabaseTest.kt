package com.collector.inventory

import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.data.db.AppDatabase
import com.collector.inventory.data.db.buildDatabase
import com.collector.inventory.data.db.entity.CollectionTypeEntity
import com.collector.inventory.data.db.entity.ItemEntity
import com.collector.inventory.data.db.entity.ItemValueEntity
import com.collector.inventory.data.repo.RoomCollectionTypeRepository
import com.collector.inventory.data.repo.RoomItemRepository
import com.collector.inventory.data.repo.RoomTagRepository
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.repo.ItemValueRow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomDatabaseTest {
    private lateinit var db: AppDatabase
    private lateinit var types: RoomCollectionTypeRepository
    private lateinit var items: RoomItemRepository
    private lateinit var tags: RoomTagRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = buildDatabase(context, inMemory = true, useBundledDriver = false)
        types = RoomCollectionTypeRepository(db.collectionTypeDao())
        items = RoomItemRepository(db.itemDao())
        tags = RoomTagRepository(db.tagDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun foreignKeysTriggersAndJson1Work() = runBlocking {
        val typeId = types.insertType("HQ", "hq", null, 1L)
        val fieldId = types.insertField(
            typeId, "Ano", "ano", FieldType.INTEGER, false, null, null, 0, false, null, 1L
        )
        val viewId = types.insertView(typeId, "Capa", "capa", 0, 1L)
        assertNotNull(viewId)

        // trigger rejects invalid JSON and quantity < 1
        var failed = false
        try {
            db.itemDao().insertItem(
                ItemEntity(
                    collectionTypeId = typeId, name = "X", nameSearch = "x", quantity = 0,
                    customData = "{}", createdAt = 1L, updatedAt = 1L,
                )
            )
        } catch (_: SQLiteConstraintException) {
            failed = true
        }
        assertTrue(failed)

        val itemId = items.insertItem(typeId, "Águia", "águia", 2, """{"$fieldId":1990}""", 10L)
        assertTrue(itemId > 0)

        items.updateItem(itemId, "Águia", "águia", 2, """{"$fieldId":1990,"other":"x"}""", 11L)
        val raw = items.getRawItem(itemId)!!
        assertEquals(mapOf("other" to kotlinx.serialization.json.JsonPrimitive("x"), "$fieldId" to kotlinx.serialization.json.JsonPrimitive(1990)), raw.customData)

        // FK ON: item with unknown type fails
        failed = false
        try {
            db.itemDao().insertItem(
                ItemEntity(
                    collectionTypeId = 9999, name = "Y", nameSearch = "y", quantity = 1,
                    customData = "{}", createdAt = 1L, updatedAt = 1L,
                )
            )
        } catch (_: SQLiteConstraintException) {
            failed = true
        }
        assertTrue(failed)

        // item_values based filter via raw SQL works
        val typeId2 = types.insertType("Moedas", "moedas", null, 2L)
        val f2 = types.insertField(typeId2, "Peso", "peso", FieldType.DECIMAL, false, null, null, 0, false, null, 2L)
        val item2 = items.insertItem(typeId2, "Moeda", "moeda", 3, """{"$f2":9.8}""", 20L)
        items.replaceItemValues(item2, listOf(ItemValueRow(fieldId = f2, valueNum = 9_800_000L)))
        val page = items.queryPage(
            "collection_type_id = ? AND EXISTS (SELECT 1 FROM item_values iv WHERE iv.item_id = items.id AND iv.field_id = ? AND iv.value_num = ?)",
            listOf(typeId2, f2, 9_800_000L), 1, 24,
        )
        assertEquals(listOf(item2), page.ids)
        assertEquals(1L, page.totalItems)
        assertEquals(3L, page.totalQuantity)
    }

    @Test
    fun cascadesAndUniquesAndItemValues() = runBlocking {
        val typeId = types.insertType("Cédulas", "cedulas", null, 1L)
        val f1 = types.insertField(typeId, "TagField", "tagfield", FieldType.TAGS, false, null, null, 0, false, null, 1L)
        val viewId = types.insertView(typeId, "Frente", "frente", 0, 1L)
        val t1 = tags.insert("Herói", "herói", 1L)
        val t2 = tags.insert("Raro", "raro", 1L)
        assertEquals(t1, tags.getById(t1)!!.id)
        assertNotNull(tags.findByNameKey("herói"))

        var duplicate = false
        try {
            tags.insert("herói", "herói", 2L)
        } catch (_: SQLiteConstraintException) {
            duplicate = true
        }
        assertTrue(duplicate)

        val itemId = items.insertItem(typeId, "Item 1", "item 1", 5, """{"$f1":[$t1]}""", 10L)
        items.replaceItemValues(itemId, listOf(ItemValueRow(fieldId = f1, valueNum = t1.toLong())))
        items.replaceItemTags(itemId, setOf(t1))
        assertEquals(t1, items.getItem(itemId)!!.tags.single().id)

        items.upsertImage(itemId, viewId, "images/items/$itemId/$viewId/00000000-0000-0000-0000-000000000001.jpg", "image/jpeg", 100, 11L)
        assertEquals(1, types.countImagesForView(viewId))

        // deleting item cascades values, tags and images
        items.deleteItem(itemId)
        assertNull(items.getItem(itemId))
        assertEquals(0, db.itemDao().listTagsForItems(listOf(itemId)).size)
        assertEquals(0, types.countFieldUsage(f1))

        // delete field cascades its item_values
        val item3 = items.insertItem(typeId, "Item 2", "item 2", 1, "{}", 12L)
        items.replaceItemValues(item3, listOf(ItemValueRow(fieldId = f1, valueNum = t2.toLong())))
        assertEquals(1, types.countFieldUsage(f1))
        types.deleteField(f1)
        assertEquals(0, types.countFieldUsage(f1))

        // type with no items deletes and cascades views
        items.deleteItem(item3)
        types.deleteType(typeId)
        assertNull(types.getType(typeId))
        assertTrue(types.listViews(typeId).isEmpty())
    }

    @Test
    fun paginationClampsAndOrdersDeterministically() = runBlocking {
        val typeId = types.insertType("Teste", "teste", null, 1L)
        val ids = (1..5).map { i -> items.insertItem(typeId, "Item $i", "item $i", i, "{}", 100L + i) }
        val p1 = items.queryPage("collection_type_id = ?", listOf(typeId), 1, 2)
        assertEquals(listOf(ids[4], ids[3]), p1.ids)
        assertEquals(5L, p1.totalItems)
        assertEquals(15L, p1.totalQuantity)
        assertEquals(3, p1.totalPages)
        val far = items.queryPage("collection_type_id = ?", listOf(typeId), 99, 2)
        assertEquals(3, far.page)
        assertEquals(listOf(ids[0]), far.ids)
    }
}
