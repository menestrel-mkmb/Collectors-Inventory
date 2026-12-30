package com.collector.inventory

import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.data.db.buildDatabase
import com.collector.inventory.data.image.LocalImageStore
import com.collector.inventory.data.repo.RoomCollectionTypeRepository
import com.collector.inventory.data.repo.RoomItemRepository
import com.collector.inventory.data.repo.RoomTagRepository
import com.collector.inventory.data.repo.RoomTransactionRunner
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.service.CollectionTypeService
import com.collector.inventory.domain.service.FieldCreateInput
import com.collector.inventory.domain.service.FieldUpdateInput
import com.collector.inventory.domain.service.ItemCreateInput
import com.collector.inventory.domain.service.ItemService
import com.collector.inventory.domain.service.ItemUpdateInput
import com.collector.inventory.domain.service.TagService
import com.collector.inventory.domain.validation.FieldValueValidator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ServiceDomainTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var db: com.collector.inventory.data.db.AppDatabase
    private lateinit var typesRepo: RoomCollectionTypeRepository
    private lateinit var itemRepo: RoomItemRepository
    private lateinit var tagRepo: RoomTagRepository
    private lateinit var imageStore: LocalImageStore
    private lateinit var tags: TagService
    private lateinit var typeService: CollectionTypeService
    private lateinit var itemService: ItemService

    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = buildDatabase(context, inMemory = true, useBundledDriver = false)
        typesRepo = RoomCollectionTypeRepository(db.collectionTypeDao())
        itemRepo = RoomItemRepository(db.itemDao())
        tagRepo = RoomTagRepository(db.tagDao())
        val tx = RoomTransactionRunner(db)
        imageStore = LocalImageStore(File(temp.root, "files"))
        val validator = FieldValueValidator(tagRepo)
        tags = TagService(tagRepo)
        typeService = CollectionTypeService(typesRepo, itemRepo, tx, validator, imageStore)
        itemService = ItemService(itemRepo, typesRepo, validator, imageStore = imageStore, tx = tx)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun stage(): String = imageStore.stageStream(ByteArrayInputStream(pngBytes)).key

    @Test
    fun typeSeedsSystemFieldsAndViewAndRespectsRules() = runBlocking {
        val detail = typeService.createType("  HQ  ", "Heróis")
        assertEquals("HQ", detail.type.name)
        assertEquals(listOf("Nome", "Estado de Conservação"), detail.fields.map { it.name })
        assertEquals(listOf(FieldType.TEXT, FieldType.SELECT), detail.fields.map { it.fieldType })
        assertEquals(listOf(true, true), detail.fields.map { it.required })
        assertEquals(listOf(0, 1), detail.fields.map { it.position })
        assertEquals("name", detail.fields[0].systemKey)
        assertEquals("conservation", detail.fields[1].systemKey)
        assertEquals(JsonPrimitive("good"), detail.fields[1].defaultValue)
        assertEquals(listOf("Principal"), detail.views.map { it.name })

        val dup = try {
            typeService.createType("hq", null); null
        } catch (e: DomainError) { e }
        assertEquals("COLLECTION_TYPE_EXISTS", dup?.code)

        // custom field create + type immutable
        val field = typeService.createField(detail.type.id, FieldCreateInput("Ano", FieldType.INTEGER))
        assertEquals(2, field.position)
        val immutable = try {
            typeService.updateField(detail.type.id, field.id, FieldUpdateInput(fieldType = FieldType.TEXT)); null
        } catch (e: DomainError) { e }
        assertEquals("FIELD_TYPE_IMMUTABLE", immutable?.code)

        // system field locked
        val locked = try {
            typeService.updateField(detail.type.id, detail.fields[0].id, FieldUpdateInput(required = false)); null
        } catch (e: DomainError) { e }
        assertEquals("SYSTEM_FIELD_LOCKED", locked?.code)
        val lockedDelete = try {
            typeService.deleteField(detail.type.id, detail.fields[0].id); null
        } catch (e: DomainError) { e }
        assertEquals("SYSTEM_FIELD_LOCKED", lockedDelete?.code)

        // select field and option in use
        val select = typeService.createField(
            detail.type.id,
            FieldCreateInput("Raridade", FieldType.SELECT, options = listOf(SelectOption("common", "Comum"), SelectOption("rare", "Rara")), defaultValue = JsonPrimitive("common")),
        )
        val views = typeService.listViews(detail.type.id)
        val item = itemService.createItem(
            ItemCreateInput(
                collectionTypeId = detail.type.id,
                name = "Item 1",
                quantity = 2,
                customData = buildJsonObject {
                    put("${detail.fields[1].id}", "good")
                    put("${select.id}", "rare")
                    put("${field.id}", 1990)
                },
                images = mapOf(views.first().id to stage()),
            ),
        )
        val inUse = try {
            typeService.updateField(detail.type.id, select.id, FieldUpdateInput(options = listOf(SelectOption("common", "Comum")), optionsProvided = true)); null
        } catch (e: DomainError) { e }
        assertEquals("SELECT_OPTION_IN_USE", inUse?.code)
        assertEquals(1, inUse?.details?.single()?.meta?.get("usageCount"))
        assertEquals(item.images.size, 1)
        // default removal blocked even when unused
        val select2 = typeService.createField(
            detail.type.id,
            FieldCreateInput("Tipo2", FieldType.SELECT, options = listOf(SelectOption("common", "Comum"), SelectOption("rare", "Rara")), defaultValue = JsonPrimitive("common")),
        )
        val defaultBlocked = try {
            typeService.updateField(detail.type.id, select2.id, FieldUpdateInput(options = listOf(SelectOption("rare", "Rara")), optionsProvided = true)); null
        } catch (e: DomainError) { e }
        assertEquals("SELECT_OPTION_IN_USE", defaultBlocked?.code)
        assertEquals("common", defaultBlocked?.details?.single()?.meta?.get("optionId"))

        // view rules
        val lastBlocked = try {
            typeService.deleteView(detail.type.id, views.first().id); null
        } catch (e: DomainError) { e }
        assertEquals("LAST_IMAGE_VIEW", lastBlocked?.code)
        val second = typeService.createView(detail.type.id, "Verso")
        // view with image blocked
        val item2 = itemService.createItem(
            ItemCreateInput(
                collectionTypeId = detail.type.id,
                name = "Item 2",
                customData = buildJsonObject {
                    put("${detail.fields[1].id}", "good")
                    put("${select.id}", "common")
                },
                images = mapOf(
                    views.first().id to stage(),
                    second.id to stage(),
                ),
            ),
        )
        val viewBlocked = try {
            typeService.deleteView(detail.type.id, second.id); null
        } catch (e: DomainError) { e }
        assertEquals("VIEW_HAS_IMAGES", viewBlocked?.code)
        assertEquals(1, viewBlocked?.details?.single()?.meta?.get("imageCount"))

        // delete type blocked with items, forced removes files
        val blockedType = try {
            typeService.deleteType(detail.type.id, force = false); null
        } catch (e: DomainError) { e }
        assertEquals("COLLECTION_TYPE_HAS_ITEMS", blockedType?.code)
        val keys = (item.images + item2.images).map { it.filePath }
        assertTrue(keys.all { imageStore.resolve(it) != null })
        val forced = typeService.deleteType(detail.type.id, force = true)
        assertEquals(2, forced.deletedItems)
        assertTrue(keys.all { imageStore.resolve(it) == null })
        assertNull(typesRepo.getType(detail.type.id))

        // last view on new type
        val t2 = typeService.createType("Moedas", null)
        val v2 = typeService.listViews(t2.type.id).single()
        val last2 = try {
            typeService.deleteView(t2.type.id, v2.id); null
        } catch (e: DomainError) { e }
        assertEquals("LAST_IMAGE_VIEW", last2?.code)
        val limited = (1..9).map { typeService.createView(t2.type.id, "View $it") }
        assertEquals(9, limited.size)
        val limitErr = try {
            typeService.createView(t2.type.id, "View 10"); null
        } catch (e: DomainError) { e }
        assertEquals("VIEW_LIMIT_REACHED", limitErr?.code)
    }

    @Test
    fun itemFlowFiltersTagsImagesUpdateAndDelete() = runBlocking {
        val detail = typeService.createType("Moedas", null)
        val typeId = detail.type.id
        val conservation = detail.fields[1]
        val view1 = detail.views.single()
        val view2 = typeService.createView(typeId, "Verso")
        val peso = typeService.createField(typeId, FieldCreateInput("Peso", FieldType.DECIMAL))
        val ano = typeService.createField(typeId, FieldCreateInput("Ano", FieldType.INTEGER))
        val tagsField = typeService.createField(typeId, FieldCreateInput("Tags", FieldType.TAGS))
        val tagsField2 = typeService.createField(typeId, FieldCreateInput("Outras", FieldType.TAGS))
        val t1 = tags.create("Herói")
        val t2 = tags.create("Raro")
        val reused = tags.getOrCreate("herói")
        assertEquals(t1.id, reused.id)
        val tagDup = try {
            tags.create("HERÓI"); null
        } catch (e: DomainError) { e }
        assertEquals("TAG_EXISTS", tagDup?.code)
        assertEquals(t1.id, (tagDup?.details?.single()?.meta?.get("existing") as? Map<*, *>)?.get("id"))

        // missing images rejected per view
        val missing = try {
            itemService.createItem(
                ItemCreateInput(
                    collectionTypeId = typeId, name = "Moeda A", quantity = 3,
                    customData = buildJsonObject {
                        put("${conservation.id}", "good")
                        put("${peso.id}", 9.8)
                        put("${ano.id}", -1)
                        put("${tagsField.id}", buildJsonArray { add(JsonPrimitive(t1.id)) })
                    },
                    images = mapOf(view1.id to stage()),
                ),
            )
            null
        } catch (e: DomainError) { e }
        assertEquals("VALIDATION_ERROR", missing?.code)
        assertEquals("image_${view2.id}", missing?.details?.single()?.field)
        assertEquals("IMAGE_REQUIRED", missing?.details?.single()?.code)

        val created = itemService.createItem(
            ItemCreateInput(
                collectionTypeId = typeId, name = "Moeda Águia", quantity = 3,
                customData = buildJsonObject {
                    put("${conservation.id}", "good")
                    put("${peso.id}", 9.8)
                    put("${ano.id}", -1)
                    put("${tagsField.id}", buildJsonArray { add(JsonPrimitive(t1.id)) })
                },
                images = mapOf(view1.id to stage(), view2.id to stage()),
            ),
        )
        assertEquals(2, created.images.size)
        assertEquals(listOf("Herói"), created.tags.map { it.name })
        assertNotNull(created.thumbnailKey)
        assertTrue(imageStore.resolve(created.thumbnailKey!!)!!.exists())

        // filters: decimal exact, negative int, accent search, specific tag field
        assertEquals(1, itemService.listItems(typeId, "águia", emptyList(), 1).meta.totalItems)
        assertEquals(1, itemService.listItems(typeId, null, listOf(FilterSpec(peso.id, "eq", JsonPrimitive(9.8))), 1).meta.totalItems)
        assertEquals(1, itemService.listItems(typeId, null, listOf(FilterSpec(ano.id, "lte", JsonPrimitive(-1))), 1).meta.totalItems)
        assertEquals(1, itemService.listItems(typeId, null, listOf(FilterSpec(tagsField.id, "contains", JsonPrimitive(t1.id))), 1).meta.totalItems)
        assertEquals(0, itemService.listItems(typeId, null, listOf(FilterSpec(tagsField2.id, "contains", JsonPrimitive(t1.id))), 1).meta.totalItems)
        // tags union: ta in field1 only; adding t2 to field2 via update
        val oldImageKey = created.images.first { it.imageViewId == view1.id }.filePath
        val updated = itemService.updateItem(
            created.item.id,
            ItemUpdateInput(
                name = "Moeda Águia 2", quantity = 4,
                customData = buildJsonObject {
                    put("${conservation.id}", "fair")
                    put("${peso.id}", 10.0)
                    put("${ano.id}", 2000)
                    put("${tagsField.id}", JsonArray(emptyList()))
                    put("${tagsField2.id}", buildJsonArray { add(JsonPrimitive(t2.id)) })
                },
                images = mapOf(view1.id to stage()),
            ),
        )
        assertEquals(2, updated.tags.single().id)
        assertEquals(4, updated.item.quantity)
        assertNull(imageStore.resolve(oldImageKey))
        assertTrue(imageStore.resolve(updated.images.first { it.imageViewId == view1.id }.filePath)!!.exists())
        assertEquals(0, itemService.listItems(typeId, null, listOf(FilterSpec(tagsField.id, "contains", JsonPrimitive(t1.id))), 1).meta.totalItems)
        assertEquals(1, itemService.listItems(typeId, null, listOf(FilterSpec(tagsField2.id, "contains", JsonPrimitive(t2.id))), 1).meta.totalItems)

        // update requires missing image if file deleted
        val view2Key = updated.images.first { it.imageViewId == view2.id }.filePath
        imageStore.delete(view2Key)
        val pending = try {
            itemService.updateItem(created.item.id, ItemUpdateInput(name = "X", quantity = 1, customData = buildJsonObject {
                put("${conservation.id}", "good")
                put("${peso.id}", 1)
                put("${ano.id}", 1)
            }))
            null
        } catch (e: DomainError) { e }
        assertEquals("image_${view2.id}", pending?.details?.single()?.field)

        // failed save preserves staging (unknown? simulate copy failure by deleting staging mid? Test retry after invalid staging)
        val keysBefore = updated.images.map { it.filePath }
        val deleted = itemService.deleteItem(created.item.id)
        assertEquals(1, deleted.deletedObjects)
        assertTrue(keysBefore.none { imageStore.resolve(it) != null })
        assertEquals(0, itemService.listItems(typeId, null, emptyList(), 1).meta.totalItems)
    }

    @Test
    fun itemDefaultsAndTotalReplacementAndPagination() = runBlocking {
        val detail = typeService.createType("Libros", null)
        val typeId = detail.type.id
        val view = detail.views.single()
        val optional = typeService.createField(typeId, FieldCreateInput("Obs", FieldType.TEXT, defaultValue = JsonPrimitive("opt-default")))
        val tagsField = typeService.createField(typeId, FieldCreateInput("Tags", FieldType.TAGS, required = true))
        val t = tags.create("Saga")
        // required tags default applied
        typeService.updateField(typeId, tagsField.id, FieldUpdateInput(defaultValue = buildJsonArray { add(JsonPrimitive(t.id)) }, defaultValueProvided = true))
        val item = itemService.createItem(
            ItemCreateInput(
                collectionTypeId = typeId, name = "Livro", quantity = 1,
                customData = buildJsonObject { put("${detail.fields[1].id}", "good") },
                images = mapOf(view.id to stage()),
            ),
        )
        assertEquals(JsonPrimitive(t.id), (item.item.customData["${tagsField.id}"] as JsonArray)[0])
        assertFalse(item.item.customData.containsKey("${optional.id}"))

        val ids = (2..6).map { i ->
            itemService.createItem(
                ItemCreateInput(
                    collectionTypeId = typeId, name = "Livro $i", quantity = i,
                    customData = buildJsonObject { put("${detail.fields[1].id}", "good") },
                    images = mapOf(view.id to stage()),
                ),
            ).item.id
        }
        val page1 = itemService.listItems(typeId, null, emptyList(), 1, 2)
        assertEquals(2, page1.items.size)
        assertEquals(6, page1.meta.totalItems.toInt())
        assertEquals(21, page1.meta.totalQuantity.toInt())
        assertEquals(3, page1.meta.totalPages)
        val paged = itemService.listItems(typeId, null, emptyList(), 99, 2)
        assertEquals(3, paged.meta.page)
        assertEquals(2, paged.items.size)
        assertEquals(5, ids.size)

        // PUT total replacement removes optional absent key; false/0 preserved via fields
        val boolF = typeService.createField(typeId, FieldCreateInput("B", FieldType.BOOLEAN))
        val updated = itemService.updateItem(
            item.item.id,
            ItemUpdateInput(
                name = "Livro novo", quantity = 2,
                customData = buildJsonObject {
                    put("${detail.fields[1].id}", "good")
                    put("${boolF.id}", false)
                },
                images = emptyMap(),
            ),
        )
        assertFalse(updated.item.customData.containsKey("${optional.id}"))
        // required tags field absent without default? It has default applied on update too (required default)
        assertEquals(JsonPrimitive(t.id), (updated.item.customData["${tagsField.id}"] as JsonArray)[0])
        // boolean false preserved (optional field)
        assertEquals(JsonPrimitive(false), updated.item.customData["${boolF.id}"])
        // collectionTypeId immutable
        val immutable = try {
            itemService.updateItem(item.item.id, ItemUpdateInput(collectionTypeId = typeId + 999, name = "X", quantity = 1, customData = buildJsonObject { put("${detail.fields[1].id}", "good") }))
            null
        } catch (e: DomainError) { e }
        assertEquals("IMMUTABLE", immutable?.details?.single()?.code)
    }
}
