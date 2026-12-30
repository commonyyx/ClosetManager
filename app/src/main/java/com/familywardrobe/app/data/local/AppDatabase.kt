package com.familywardrobe.app.data.local

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MemberEntity::class,
        ItemEntity::class,
        ItemPhotoEntity::class,
        OutfitEntity::class,
        OutfitItemEntity::class,
        WearLogEntity::class,
        WearLogItemEntity::class,
        CaptureEntity::class,
        ChatMessageEntity::class,
        ToolInvocationEntity::class,
        MemberFactEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun memberDao(): MemberDao
    abstract fun itemDao(): ItemDao
    abstract fun itemPhotoDao(): ItemPhotoDao
    abstract fun outfitDao(): OutfitDao
    abstract fun wearLogDao(): WearLogDao
    abstract fun captureDao(): CaptureDao
    abstract fun chatDao(): ChatDao
    abstract fun toolInvocationDao(): ToolInvocationDao
    abstract fun memberFactDao(): MemberFactDao

    companion object {
        /** v2: structured size on items (e.g. M / XL / 42 / 90cm). Additive only, no data loss. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN size TEXT")
            }
        }
    }
}
