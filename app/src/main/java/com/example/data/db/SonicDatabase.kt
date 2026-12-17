package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        MediaTagEntity::class,
        DuplicateGroupEntity::class,
        DuplicateMemberEntity::class,
        FaceGroupEntity::class,
        FaceAssignmentEntity::class,
        ScanSessionEntity::class,
        ScanCheckpointEntity::class,
        ScanErrorEntity::class,
        UserCorrectionEntity::class,
        FavouriteMediaEntity::class,
        ProtectedMediaEntity::class,
        ThumbnailCacheEntity::class,
        StorageHistoryEntity::class,
        SafFolderEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SonicDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun mediaTagDao(): MediaTagDao
    abstract fun duplicateDao(): DuplicateDao
    abstract fun faceGroupDao(): FaceGroupDao
    abstract fun scanStateDao(): ScanStateDao
    abstract fun vaultMetaDao(): VaultMetaDao

    companion object {
        @Volatile
        private var INSTANCE: SonicDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved additive migration path to preserve user scan history & corrections
            }
        }

        fun getInstance(context: Context): SonicDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SonicDatabase::class.java,
                    "sonic_ai_storage.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
