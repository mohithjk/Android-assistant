package com.mohithjk.momoai.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        KvEntryEntity::class,
        ChatMessageEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        RoutineEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MomoDatabase : RoomDatabase() {
    abstract fun dao(): MomoDao

    companion object {
        @Volatile
        private var instance: MomoDatabase? = null

        fun getInstance(context: Context): MomoDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MomoDatabase::class.java,
                    "momo.sqlite",
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
