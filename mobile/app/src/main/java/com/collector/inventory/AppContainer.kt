package com.collector.inventory

import android.content.Context
import android.content.SharedPreferences
import com.collector.inventory.data.db.AppDatabase
import com.collector.inventory.data.db.buildDatabase
import com.collector.inventory.data.draft.LocalDraftStore
import com.collector.inventory.data.image.LocalImageStore
import com.collector.inventory.data.repo.RoomCollectionTypeRepository
import com.collector.inventory.data.repo.RoomItemRepository
import com.collector.inventory.data.repo.RoomTagRepository
import com.collector.inventory.data.repo.RoomTransactionRunner
import com.collector.inventory.domain.repo.CollectionTypeRepository
import com.collector.inventory.domain.repo.DraftStore
import com.collector.inventory.domain.repo.ImageStore
import com.collector.inventory.domain.repo.ItemRepository
import com.collector.inventory.domain.repo.TagRepository
import com.collector.inventory.domain.service.CollectionTypeService
import com.collector.inventory.domain.service.ItemService
import com.collector.inventory.domain.service.MaintenanceService
import com.collector.inventory.domain.service.TagService
import com.collector.inventory.domain.validation.FieldValueValidator
import com.collector.inventory.ui.theme.ThemeMode

class AppContainer(
    context: Context,
    useBundledDriver: Boolean = true,
    inMemory: Boolean = false,
) {
    private val appContext = context.applicationContext
    val database: AppDatabase = buildDatabase(appContext, inMemory = inMemory, useBundledDriver = useBundledDriver)
    val imageStore: ImageStore = LocalImageStore(appContext.filesDir, appContext.contentResolver)
    val draftStore: DraftStore = LocalDraftStore(appContext.filesDir)
    val collectionTypeRepository: CollectionTypeRepository = RoomCollectionTypeRepository(database.collectionTypeDao())
    val itemRepository: ItemRepository = RoomItemRepository(database.itemDao())
    val tagRepository: TagRepository = RoomTagRepository(database.tagDao())
    private val transactionRunner = RoomTransactionRunner(database)
    val fieldValueValidator = FieldValueValidator(tagRepository)
    val collectionTypeService = CollectionTypeService(
        collectionTypeRepository,
        itemRepository,
        transactionRunner,
        fieldValueValidator,
        imageStore,
    )
    val itemService = ItemService(
        items = itemRepository,
        types = collectionTypeRepository,
        validator = fieldValueValidator,
        imageStore = imageStore,
        tx = transactionRunner,
    )
    val tagService = TagService(tagRepository)
    val maintenanceService = MaintenanceService(draftStore, imageStore, collectionTypeRepository)
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("collector_inventory_prefs", Context.MODE_PRIVATE)

    fun lastTypeId(): Int? = prefs.getInt(KEY_LAST_TYPE, 0).takeIf { it > 0 }

    fun setLastTypeId(typeId: Int?) {
        prefs.edit().apply {
            if (typeId == null) remove(KEY_LAST_TYPE) else putInt(KEY_LAST_TYPE, typeId)
        }.apply()
    }

    fun themeMode(): ThemeMode = ThemeMode.fromStorage(prefs.getString(KEY_THEME_MODE, null))

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storageValue).apply()
    }

    companion object {
        private const val KEY_LAST_TYPE = "last_type_id"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
