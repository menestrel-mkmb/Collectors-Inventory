package com.collector.inventory.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.collector.inventory.data.db.dao.CollectionTypeDao
import com.collector.inventory.data.db.dao.ItemDao
import com.collector.inventory.data.db.dao.TagDao
import com.collector.inventory.data.db.entity.CollectionImageViewEntity
import com.collector.inventory.data.db.entity.CollectionTypeEntity
import com.collector.inventory.data.db.entity.FieldDefinitionEntity
import com.collector.inventory.data.db.entity.ItemEntity
import com.collector.inventory.data.db.entity.ItemImageEntity
import com.collector.inventory.data.db.entity.ItemTagEntity
import com.collector.inventory.data.db.entity.ItemValueEntity
import com.collector.inventory.data.db.entity.TagEntity

@Database(
    entities = [
        CollectionTypeEntity::class,
        FieldDefinitionEntity::class,
        CollectionImageViewEntity::class,
        ItemEntity::class,
        ItemValueEntity::class,
        ItemImageEntity::class,
        TagEntity::class,
        ItemTagEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun collectionTypeDao(): CollectionTypeDao
    abstract fun itemDao(): ItemDao
    abstract fun tagDao(): TagDao

    companion object {
        const val NAME = "collector_inventory.db"
    }
}

val TRIGGERS_SQL: List<String> = listOf(
    "CREATE TRIGGER IF NOT EXISTS trg_items_quantity_insert BEFORE INSERT ON items WHEN NEW.quantity < 1 BEGIN SELECT RAISE(ABORT, 'CHECK_QUANTITY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_items_quantity_update BEFORE UPDATE ON items WHEN NEW.quantity < 1 BEGIN SELECT RAISE(ABORT, 'CHECK_QUANTITY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_items_json_insert BEFORE INSERT ON items WHEN json_valid(NEW.custom_data) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_CUSTOM_DATA'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_items_json_update BEFORE UPDATE ON items WHEN json_valid(NEW.custom_data) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_CUSTOM_DATA'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_items_name_insert BEFORE INSERT ON items WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_items_name_update BEFORE UPDATE ON items WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_type_insert BEFORE INSERT ON field_definitions WHEN NEW.field_type NOT IN ('text','textarea','integer','decimal','date','boolean','select','tags','url') BEGIN SELECT RAISE(ABORT, 'CHECK_FIELD_TYPE'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_type_update BEFORE UPDATE ON field_definitions WHEN NEW.field_type NOT IN ('text','textarea','integer','decimal','date','boolean','select','tags','url') BEGIN SELECT RAISE(ABORT, 'CHECK_FIELD_TYPE'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_system_insert BEFORE INSERT ON field_definitions WHEN NEW.system_key IS NOT NULL AND NEW.system_key NOT IN ('name','conservation') BEGIN SELECT RAISE(ABORT, 'CHECK_SYSTEM_KEY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_system_update BEFORE UPDATE ON field_definitions WHEN NEW.system_key IS NOT NULL AND NEW.system_key NOT IN ('name','conservation') BEGIN SELECT RAISE(ABORT, 'CHECK_SYSTEM_KEY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_json_options_insert BEFORE INSERT ON field_definitions WHEN NEW.options IS NOT NULL AND json_valid(NEW.options) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_OPTIONS'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_json_options_update BEFORE UPDATE ON field_definitions WHEN NEW.options IS NOT NULL AND json_valid(NEW.options) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_OPTIONS'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_json_default_insert BEFORE INSERT ON field_definitions WHEN NEW.default_value IS NOT NULL AND json_valid(NEW.default_value) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_DEFAULT'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_json_default_update BEFORE UPDATE ON field_definitions WHEN NEW.default_value IS NOT NULL AND json_valid(NEW.default_value) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_JSON_DEFAULT'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_name_insert BEFORE INSERT ON field_definitions WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_fields_name_update BEFORE UPDATE ON field_definitions WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_types_name_insert BEFORE INSERT ON collection_types WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_types_name_update BEFORE UPDATE ON collection_types WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_views_name_insert BEFORE INSERT ON collection_image_views WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_views_name_update BEFORE UPDATE ON collection_image_views WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_tags_name_insert BEFORE INSERT ON tags WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
    "CREATE TRIGGER IF NOT EXISTS trg_tags_name_update BEFORE UPDATE ON tags WHEN length(trim(NEW.name)) = 0 BEGIN SELECT RAISE(ABORT, 'CHECK_NAME_EMPTY'); END",
)

fun createTriggers(connection: SQLiteConnection) {
    for (sql in TRIGGERS_SQL) connection.execSQL(sql)
}

fun buildDatabase(
    context: Context,
    name: String = AppDatabase.NAME,
    inMemory: Boolean = false,
    useBundledDriver: Boolean = true,
): AppDatabase {
    val builder = if (inMemory) {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
    } else {
        Room.databaseBuilder(context, AppDatabase::class.java, name)
    }
    builder.setJournalMode(if (inMemory) RoomDatabase.JournalMode.TRUNCATE else RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
    if (useBundledDriver) {
        builder.addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(connection: SQLiteConnection) {
                createTriggers(connection)
            }

            override fun onOpen(connection: SQLiteConnection) {
                connection.execSQL("PRAGMA foreign_keys = ON")
            }
        })
        builder.setDriver(BundledSQLiteDriver())
    } else {
        // Host/Robolectric tests use the framework SQLite driver; production always bundles SQLite.
        builder.addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                TRIGGERS_SQL.filterNot { it.contains("json_valid") }.forEach { db.execSQL(it) }
            }

            override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("PRAGMA foreign_keys = ON")
            }
        })
    }
    return builder.build()
}
