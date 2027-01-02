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
    entities = [
        TaskListEntity::class,
        TaskEntity::class,
        SubtaskEntity::class,
        FocusPresetEntity::class,
        FocusSessionRecordEntity::class,
    ],
    version = 10,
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

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isNagging INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN naggingMode TEXT NOT NULL DEFAULT 'ACCELERATING'")
                db.execSQL("ALTER TABLE tasks ADD COLUMN expirationTimeMillis INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN streakCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN lastStreakDateKey TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isRenotifyOverdue INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN renotifyIntervalMinutes INTEGER NOT NULL DEFAULT 30")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagResetHour INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagWeekResetDay INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tasks_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        listId INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        priorityLevel INTEGER NOT NULL,
                        isStarred INTEGER NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        completedAt INTEGER,
                        dueTimeMillis INTEGER,
                        hasExactTime INTEGER NOT NULL,
                        deliveryModeName TEXT NOT NULL,
                        preRemindersCsv TEXT NOT NULL,
                        soundKey TEXT NOT NULL,
                        customSoundUri TEXT,
                        customSoundLabel TEXT,
                        alarmVolumePercent INTEGER NOT NULL,
                        customAlarmTimeoutSec INTEGER,
                        customDismissModeName TEXT,
                        recurrenceName TEXT NOT NULL,
                        recurrenceIntervalDays INTEGER NOT NULL,
                        snoozedUntilMillis INTEGER,
                        snoozeCount INTEGER NOT NULL,
                        isNagging INTEGER NOT NULL,
                        naggingMode TEXT NOT NULL,
                        expirationTimeMillis INTEGER,
                        nagWindowStartMillis INTEGER,
                        nextNagAtMillis INTEGER,
                        nagMissed INTEGER NOT NULL,
                        streakCount INTEGER NOT NULL,
                        lastStreakDateKey TEXT NOT NULL,
                        isRenotifyOverdue INTEGER NOT NULL,
                        renotifyIntervalMinutes INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(listId) REFERENCES task_lists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO tasks_new (
                        id, listId, title, notes, priorityLevel, isStarred, isCompleted, completedAt,
                        dueTimeMillis, hasExactTime, deliveryModeName, preRemindersCsv, soundKey,
                        customSoundUri, customSoundLabel, alarmVolumePercent, customAlarmTimeoutSec,
                        customDismissModeName, recurrenceName, recurrenceIntervalDays, snoozedUntilMillis,
                        snoozeCount, isNagging, naggingMode, expirationTimeMillis, nagWindowStartMillis,
                        nextNagAtMillis, nagMissed, streakCount, lastStreakDateKey, isRenotifyOverdue,
                        renotifyIntervalMinutes, createdAt, updatedAt
                    )
                    SELECT
                        id, listId, title, notes, priorityLevel, isStarred, isCompleted, completedAt,
                        dueTimeMillis, hasExactTime, deliveryModeName, preRemindersCsv, soundKey,
                        customSoundUri, customSoundLabel, alarmVolumePercent, customAlarmTimeoutSec,
                        customDismissModeName, recurrenceName, recurrenceIntervalDays, snoozedUntilMillis,
                        snoozeCount, isNagging, naggingMode, expirationTimeMillis, createdAt,
                        NULL, 0, streakCount, lastStreakDateKey, isRenotifyOverdue,
                        renotifyIntervalMinutes, createdAt, updatedAt
                    FROM tasks
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE tasks")
                db.execSQL("ALTER TABLE tasks_new RENAME TO tasks")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_listId ON tasks(listId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_dueTimeMillis ON tasks(dueTimeMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_isCompleted ON tasks(isCompleted)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagTotalCount INTEGER NOT NULL DEFAULT 8")
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagSimpleEnd INTEGER NOT NULL DEFAULT 5")
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagPinnedEnd INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE tasks ADD COLUMN nagNextIndex INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN customNagScheduleJson TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS focus_presets (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        colorHex INTEGER NOT NULL,
                        durationMinutes INTEGER NOT NULL,
                        focusModeName TEXT NOT NULL,
                        blockedPackagesCsv TEXT NOT NULL,
                        blockSettingsDuringFocus INTEGER NOT NULL,
                        challengeTypeName TEXT NOT NULL,
                        stepTarget INTEGER NOT NULL,
                        mathProblemCount INTEGER NOT NULL,
                        mathDifficultyName TEXT NOT NULL,
                        photoCountTarget INTEGER NOT NULL,
                        photoMinBrightnessPct INTEGER NOT NULL,
                        photoMinDetailPct INTEGER NOT NULL,
                        pledgeSentenceCount INTEGER NOT NULL,
                        customPledgeText TEXT NOT NULL,
                        strictPledgeResetOnTypo INTEGER NOT NULL,
                        pinScreen INTEGER NOT NULL,
                        strictGuard INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS focus_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        presetId INTEGER,
                        label TEXT NOT NULL,
                        durationMinutes INTEGER NOT NULL,
                        plannedMinutes INTEGER NOT NULL,
                        completedNaturally INTEGER NOT NULL,
                        focusModeName TEXT NOT NULL,
                        challengeTypeName TEXT NOT NULL,
                        startedAtMillis INTEGER NOT NULL,
                        endedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_sessions_startedAtMillis ON focus_sessions(startedAtMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_focus_sessions_presetId ON focus_sessions(presetId)")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isReminder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN iconKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE tasks ADD COLUMN iconColorHex INTEGER")
            }
        }

        fun getInstance(context: Context): VigilDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VigilDatabase::class.java,
                    "vigil_tasks.db",
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                    )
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
