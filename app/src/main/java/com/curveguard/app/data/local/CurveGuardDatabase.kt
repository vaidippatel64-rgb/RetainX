package com.curveguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SubjectEntity::class,
        ChapterEntity::class,
        ReviewLogEntity::class,
        ImpQuestionEntity::class,
        PyqDocumentEntity::class,
        PlannedTaskEntity::class,
        WeeklyQuietSlotEntity::class,
        DailyQuietOverrideEntity::class,
        AcademicDeadlineEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CurveGuardDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun chapterDao(): ChapterDao
    abstract fun reviewLogDao(): ReviewLogDao
    abstract fun impQuestionDao(): ImpQuestionDao
    abstract fun pyqDocumentDao(): PyqDocumentDao
    abstract fun plannedTaskDao(): PlannedTaskDao
    abstract fun quietHoursDao(): QuietHoursDao
    abstract fun academicDeadlineDao(): AcademicDeadlineDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `academic_deadlines` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `dueEpochDay` INTEGER NOT NULL,
                        `estimatedPrepHours` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): CurveGuardDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CurveGuardDatabase::class.java,
                "curveguard.db"
            ).addMigrations(MIGRATION_1_2).build()
        }

        /**
         * Builds default weekly Quiet / Class slots:
         * Sleep: 23:00 - 05:59 every day.
         * Classes: 09:00 - 15:59 Monday to Friday.
         */
        fun defaultWeeklyQuietSlots(): List<WeeklyQuietSlotEntity> {
            val slots = ArrayList<WeeklyQuietSlotEntity>(7 * 24)
            for (day in 1..7) {
                for (hour in 0..23) {
                    val isSleep = hour == 23 || hour in 0..5
                    val isCollegeClass = day in 1..5 && hour in 9..15
                    slots.add(WeeklyQuietSlotEntity(dayOfWeek = day, hour = hour, isQuiet = isSleep || isCollegeClass))
                }
            }
            return slots
        }
    }
}
