package com.collector.inventory

import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.data.db.buildDatabase
import com.collector.inventory.data.image.LocalImageStore
import com.collector.inventory.data.repo.RoomCollectionTypeRepository
import com.collector.inventory.data.repo.RoomItemRepository
import com.collector.inventory.data.repo.RoomTagRepository
import com.collector.inventory.data.repo.RoomTransactionRunner
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.service.CollectionTypeService
import com.collector.inventory.domain.service.FieldCreateInput
import com.collector.inventory.domain.service.ItemCreateInput
import com.collector.inventory.domain.service.ItemService
import com.collector.inventory.domain.service.TagService
import com.collector.inventory.domain.validation.FieldValueValidator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BundledDriverTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var context: android.content.Context
    private var db: com.collector.inventory.data.db.AppDatabase? = null

    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun fullFlowWorksOnBundledSqliteWithWalAndJson1() = runBlocking {
        db = buildDatabase(context, name = DB_NAME, inMemory = false, useBundledDriver = true)
        val typesRepo = RoomCollectionTypeRepository(db!!.collectionTypeDao())
        val itemRepo = RoomItemRepository(db!!.itemDao())
        val tagRepo = RoomTagRepository(db!!.tagDao())
        val tx = RoomTransactionRunner(db!!)
        val imageStore = LocalImageStore(File(temp.root, "files"))
        val validator = FieldValueValidator(tagRepo)
        val tagService = TagService(tagRepo)
        val typeService = CollectionTypeService(typesRepo, itemRepo, tx, validator, imageStore)
        val itemService = ItemService(itemRepo, typesRepo, validator, imageStore = imageStore, tx = tx)

        val detail = typeService.createType("moeda", "Moedas antigas")
        assertEquals("moeda", detail.type.name)
        assertEquals(listOf("Nome", "Estado de Conservação"), detail.fields.map { it.name })
        val typeId = detail.type.id
        val conservation = detail.fields[1]
        val view = detail.views.single()
        val peso = typeService.createField(typeId, FieldCreateInput("Peso", FieldType.DECIMAL))
        val tagsField = typeService.createField(typeId, FieldCreateInput("Tags", FieldType.TAGS))
        val tag = tagService.create("Prata")

        val staged = imageStore.stageStream(ByteArrayInputStream(png))
        val item = itemService.createItem(
            ItemCreateInput(
                collectionTypeId = typeId,
                name = "Moeda Águia",
                quantity = 2,
                customData = buildJsonObject {
                    put("${conservation.id}", "good")
                    put("${peso.id}", 9.8)
                    put("${tagsField.id}", buildJsonArray { add(JsonPrimitive(tag.id)) })
                },
                images = mapOf(view.id to staged.key),
            ),
        )
        assertNotNull(item.thumbnailKey)
        assertNotNull(imageStore.resolve(item.thumbnailKey!!))
        assertEquals(1, itemService.listItems(typeId, "ÁGUIA", emptyList(), 1).meta.totalItems.toInt())
        assertEquals(
            1,
            itemService.listItems(typeId, null, listOf(FilterSpec(peso.id, "eq", JsonPrimitive(9.8))), 1).meta.totalItems.toInt(),
        )
        assertEquals(
            1,
            itemService.listItems(typeId, null, listOf(FilterSpec(tagsField.id, "contains", JsonPrimitive(tag.id))), 1).meta.totalItems.toInt(),
        )

        // JSON1 trigger rejects invalid JSON on bundled SQLite; json_remove works through the service transaction.
        var rejected = false
        try {
            db!!.itemDao().insertItem(
                com.collector.inventory.data.db.entity.ItemEntity(
                    collectionTypeId = typeId, name = "Bad", nameSearch = "bad", quantity = 1,
                    customData = "{invalid", createdAt = 1L, updatedAt = 1L,
                )
            )
        } catch (_: Exception) {
            rejected = true
        }
        assertTrue("invalid JSON must be rejected by trigger", rejected)

        val deleted = typeService.deleteField(typeId, peso.id)
        assertEquals(1, deleted.affectedItems)
        val reloaded = itemService.getItem(item.item.id)
        assertNull(reloaded.item.customData["${peso.id}"])
        assertEquals(1, itemService.listItems(typeId, null, emptyList(), 1).meta.totalItems.toInt())

        // Reopen the file DB (WAL) and verify persistence + foreign keys still enforced.
        db!!.close()
        db = buildDatabase(context, name = DB_NAME, inMemory = false, useBundledDriver = true)
        val reopenedTypes = RoomCollectionTypeRepository(db!!.collectionTypeDao())
        assertEquals("moeda", reopenedTypes.getType(typeId)?.name)

        var fkRejected = false
        try {
            db!!.itemDao().insertItem(
                com.collector.inventory.data.db.entity.ItemEntity(
                    collectionTypeId = 99999, name = "Orphan", nameSearch = "orphan", quantity = 1,
                    customData = "{}", createdAt = 1L, updatedAt = 1L,
                )
            )
        } catch (_: Exception) {
            fkRejected = true
        }
        assertTrue("foreign keys must be enabled", fkRejected)

        // Deleting the type with force removes items and files on bundled SQLite.
        val key = item.images.single().filePath
        val reopenedImageStore = LocalImageStore(File(temp.root, "files"))
        val reopenedItemRepo = RoomItemRepository(db!!.itemDao())
        val reopenedTagRepo = RoomTagRepository(db!!.tagDao())
        val reopenedService = CollectionTypeService(
            reopenedTypes,
            reopenedItemRepo,
            RoomTransactionRunner(db!!),
            FieldValueValidator(reopenedTagRepo),
            reopenedImageStore,
        )
        val forced = reopenedService.deleteType(typeId, force = true)
        assertEquals(1, forced.deletedItems)
        assertNull(reopenedImageStore.resolve(key))
        assertNull(reopenedTypes.getType(typeId))
    }

    companion object {
        private const val DB_NAME = "bundled_test.db"
    }
}
