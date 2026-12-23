package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [TaskListEntity::class, TaskEntity::class, SubtaskEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class VigilDatabase : RoomDatabase() {
    abstract fun vigilDao(): VigilDao

    companion object {
        @Volatile
        private var INSTANCE: VigilDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN alarmVolumePercent INTEGER NOT NULL DEFAULT 60")
            }
        }

        fun getInstance(context: Context): VigilDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VigilDatabase::class.java,
                    "vigil_tasks.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Seed starter empty task lists (no fake user tasks)
                            CoroutineScope(Dispatchers.IO).launch {
                                val dao = getInstance(context).vigilDao()
                                seedDefaultListsIfEmpty(dao)
                            }
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }

        suspend fun seedDefaultListsIfEmpty(dao: VigilDao) {
            if (dao.countLists() == 0) {
                dao.insertList(
                    TaskListEntity(
                        name = "My Tasks",
                        colorHex = 0xFF14213DL,
                        iconName = "inbox",
                        sortOrder = 0,
                        isDefault = true,
                    )
                )
                dao.insertList(
                    TaskListEntity(
                        name = "Work",
                        colorHex = 0xFFD94E28L,
                        iconName = "work",
                        sortOrder = 1,
                    )
                )
                dao.insertList(
                    TaskListEntity(
                        name = "Personal",
                        colorHex = 0xFF0E7C7BL,
                        iconName = "home",
                        sortOrder = 2,
                    )
                )
            }
        }
    }
}
