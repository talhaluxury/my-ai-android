package com.myai.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        AttachmentEntity::class,
        ModelEntity::class,
        ProviderEntity::class,
        MemoryFactEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun modelDao(): ModelDao
    abstract fun providerDao(): ProviderDao
    abstract fun memoryFactDao(): MemoryFactDao
}

/**
 * v1 -> v2 (Agent 5): conversation summaries and memory-fact edit timestamps.
 * Pure `ALTER TABLE ... ADD COLUMN`, so all existing chats and facts are kept. There is deliberately no
 * destructive fallback: a failed migration must never silently delete the user's chats.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_1_2_SQL.forEach { db.execSQL(it) }
    }
}

/** Kept as plain strings so scripts/test-memory-sql.py can run exactly these statements against SQLite. */
val MIGRATION_1_2_SQL: List<String> = listOf(
    "ALTER TABLE conversations ADD COLUMN summary TEXT",
    "ALTER TABLE conversations ADD COLUMN summarizedUpTo INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE memory_facts ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0",
)

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "myai.db")
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides fun conversationDao(db: AppDatabase): ConversationDao = db.conversationDao()
    @Provides fun messageDao(db: AppDatabase): MessageDao = db.messageDao()
    @Provides fun modelDao(db: AppDatabase): ModelDao = db.modelDao()
    @Provides fun providerDao(db: AppDatabase): ProviderDao = db.providerDao()
    @Provides fun memoryFactDao(db: AppDatabase): MemoryFactDao = db.memoryFactDao()
}
