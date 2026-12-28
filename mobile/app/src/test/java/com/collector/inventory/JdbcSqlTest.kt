package com.collector.inventory

import com.collector.inventory.data.db.TRIGGERS_SQL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

class JdbcSqlTest {
    private fun openSchemaDb(): Connection {
        val schemaFile = listOf(
            File("schemas/com.collector.inventory.data.db.AppDatabase/1.json"),
            File("app/schemas/com.collector.inventory.data.db.AppDatabase/1.json"),
        ).firstOrNull { it.exists() } ?: error("Room schema not found; run ksp first")
        val root = Json.parseToJsonElement(schemaFile.readText()).jsonObject
        val entities = root["database"]!!.jsonObject["entities"]!!.jsonArray
        val connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        connection.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            for (entity in entities) {
                val obj = entity.jsonObject
                val tableName = obj["tableName"]!!.jsonPrimitive.content
                val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                st.execute(createSql)
            }
            for (trigger in TRIGGERS_SQL) st.execute(trigger)
        }
        return connection
    }

    @Test
    fun schemaTriggersAndJson1WorkOnRealSqlite() {
        val db = openSchemaDb()
        db.createStatement().use { st ->
            st.execute("INSERT INTO collection_types (id, name, name_key, description, created_at, updated_at) VALUES (1,'HQ','hq',NULL,1,1)")
            st.execute("INSERT INTO field_definitions (id, collection_type_id, name, name_key, field_type, required, options, default_value, position, is_system, system_key, created_at, updated_at) VALUES (1,1,'Ano','ano','integer',0,NULL,NULL,0,0,NULL,1,1)")
            st.execute("INSERT INTO items (id, collection_type_id, name, name_search, quantity, custom_data, created_at, updated_at) VALUES (1,1,'Águia','águia',2,'{\"1\":1990,\"other\":\"x\"}',1,1)")

            // json_valid trigger rejects invalid JSON
            try {
                st.execute("INSERT INTO items (collection_type_id, name, name_search, quantity, custom_data, created_at, updated_at) VALUES (1,'Bad','bad',1,'{bad',1,1)")
                fail("invalid JSON should be rejected")
            } catch (_: SQLException) {
            }
            try {
                st.execute("INSERT INTO items (collection_type_id, name, name_search, quantity, custom_data, created_at, updated_at) VALUES (1,'Zero','zero',0,'{}',1,1)")
                fail("quantity 0 should be rejected")
            } catch (_: SQLException) {
            }
            try {
                st.execute("INSERT INTO field_definitions (collection_type_id, name, name_key, field_type, required, position, is_system, created_at, updated_at) VALUES (1,'X','x','nope',0,0,0,1,1)")
                fail("invalid field type should be rejected")
            } catch (_: SQLException) {
            }
            try {
                st.execute("INSERT INTO field_definitions (collection_type_id, name, name_key, field_type, required, position, is_system, system_key, created_at, updated_at) VALUES (1,'Y','y','text',0,0,0,'other',1,1)")
                fail("invalid system_key should be rejected")
            } catch (_: SQLException) {
            }

            // JSON1 json_remove preserves other values / types (same expression used by field deletion)
            st.execute(
                "UPDATE items SET custom_data = json_remove(custom_data, '\$.\"' || 1 || '\"'), updated_at = 2 " +
                    "WHERE collection_type_id = 1 AND json_type(custom_data, '\$.\"' || 1 || '\"') IS NOT NULL"
            )
            st.executeQuery("SELECT custom_data, json_type(custom_data, '$.\"1\"'), updated_at FROM items WHERE id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals("{\"other\":\"x\"}", rs.getString(1))
                assertEquals(null, rs.getString(2))
                assertEquals(2, rs.getInt(3))
            }

            // RESTRICT blocks deleting type with items
            try {
                st.execute("DELETE FROM collection_types WHERE id = 1")
                fail("type with items must be restricted")
            } catch (_: SQLException) {
            }
            st.execute("DELETE FROM items WHERE id = 1")
            st.execute("DELETE FROM collection_types WHERE id = 1")
            st.executeQuery("SELECT COUNT(*) FROM field_definitions WHERE collection_type_id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals(0, rs.getInt(1))
            }
        }
        db.close()
    }
}
