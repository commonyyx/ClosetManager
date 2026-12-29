package com.familywardrobe.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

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
    version = 1,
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
}
