package com.familywardrobe.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.familywardrobe.app.core.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a real version-1 database from the exported v1 schema, then opens it with the v2 Room
 * database + MIGRATION_1_2. This avoids MigrationTestHelper's known Windows/Robolectric driver
 * path issue while still validating the schema and preserving existing rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppDatabaseMigrationTest {
    @Test
    fun migrate1To2AddsItemSizeColumnAndPreservesExistingRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration-1-2-test.db"
        context.deleteDatabase(dbName)
        val schemaFile = listOf(
            File("schemas/com.familywardrobe.app.data.local.AppDatabase/1.json"),
            File("app/schemas/com.familywardrobe.app.data.local.AppDatabase/1.json")
        ).firstOrNull { it.isFile } ?: error("找不到导出的 v1 schema 文件")
        val database = AppJson.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject

        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            for (entityElement in database["entities"]!!.jsonArray) {
                val entity = entityElement.jsonObject
                val table = entity["tableName"]!!.jsonPrimitive.content
                raw.execSQL(
                    entity["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table)
                )
                for (indexElement in entity["indices"]?.jsonArray ?: emptyList()) {
                    raw.execSQL(
                        indexElement.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table)
                    )
                }
            }
            for (query in database["setupQueries"]!!.jsonArray) {
                raw.execSQL(query.jsonPrimitive.content)
            }
            raw.execSQL(
                "INSERT INTO members (id, name, relation, avatarColor, sortOrder, createdAt, updatedAt) " +
                    "VALUES ('m1','测试成员','妈妈','#B45638',1,1000,1000)"
            )
            raw.execSQL(
                "INSERT INTO items (id, memberId, name, category, colorsJson, seasonsJson, warmth, formality, brand, " +
                    "priceFen, purchasedAt, location, status, notes, wearCount, createdAt, updatedAt) VALUES " +
                    "('i1','m1','旧衣物','OUTERWEAR','[\"黑色\"]','[\"WINTER\"]',5,2,'示例品牌',19900,1700000000000," +
                    "'主卧','IN_USE','订单指纹:abcdef12345678901234',0,1000,1000)"
            )
            raw.version = 1
        } finally {
            raw.close()
        }

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val item = roomDb.itemDao().getById("i1")
            assertNotNull(item)
            assertEquals("旧衣物", item!!.name)
            assertEquals("OUTERWEAR", item.category)
            assertEquals("示例品牌", item.brand)
            assertEquals("订单指纹:abcdef12345678901234", item.notes)
            assertNull("new size column starts empty for migrated rows", item.size)

            roomDb.itemDao().update(item.copy(size = "XL"))
            assertEquals("XL", roomDb.itemDao().getById("i1")!!.size)
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
