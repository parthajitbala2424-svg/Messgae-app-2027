package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CachedChatEntity::class, CachedMessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ChatLocalDatabase : RoomDatabase() {
    abstract fun chatCacheDao(): ChatCacheDao

    companion object {
        const val DB_NAME = "chatwave_offline_cache.db"

        @Volatile
        private var INSTANCE: ChatLocalDatabase? = null

        fun getInstance(context: Context): ChatLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ChatLocalDatabase::class.java,
                    DB_NAME
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
