package com.curveguard.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY CASE WHEN examDateEpochDay IS NULL THEN 1 ELSE 0 END, examDateEpochDay ASC, name ASC")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY CASE WHEN examDateEpochDay IS NULL THEN 1 ELSE 0 END, examDateEpochDay ASC, name ASC")
    suspend fun getAll(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id")
    fun observeById(id: Long): Flow<SubjectEntity?>

    @Query("SELECT * FROM subjects WHERE id = :id")
    suspend fun getById(id: Long): SubjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(subject: SubjectEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(subjects: List<SubjectEntity>)

    @Update
    suspend fun update(subject: SubjectEntity)

    @Delete
    suspend fun delete(subject: SubjectEntity)

    @Query("UPDATE subjects SET examDateEpochDay = :examDateEpochDay, bufferDaysBeforeExam = :bufferDays, isExamModeActive = (:examDateEpochDay IS NOT NULL)")
    suspend fun applyExamDateToAll(examDateEpochDay: Long?, bufferDays: Int)

    @Query("DELETE FROM subjects")
    suspend fun deleteAll()
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters ORDER BY unitOrder ASC, weightageScore DESC, id ASC")
    fun observeAll(): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters ORDER BY unitOrder ASC, weightageScore DESC, id ASC")
    suspend fun getAll(): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE subjectId = :subjectId ORDER BY unitOrder ASC, weightageScore DESC, id ASC")
    fun observeBySubject(subjectId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE subjectId = :subjectId ORDER BY unitOrder ASC, weightageScore DESC, id ASC")
    suspend fun getBySubject(subjectId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :id")
    fun observeById(id: Long): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun getById(id: Long): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(chapter: ChapterEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterEntity>): List<Long>

    @Update
    suspend fun update(chapter: ChapterEntity)

    @Update
    suspend fun updateAll(chapters: List<ChapterEntity>)

    @Delete
    suspend fun delete(chapter: ChapterEntity)

    @Query("DELETE FROM chapters")
    suspend fun deleteAll()
}

@Dao
interface ReviewLogDao {
    @Query("SELECT * FROM review_logs WHERE chapterId = :chapterId ORDER BY reviewedAtMillis ASC")
    fun observeByChapter(chapterId: Long): Flow<List<ReviewLogEntity>>

    @Query("SELECT * FROM review_logs WHERE chapterId = :chapterId ORDER BY reviewedAtMillis ASC")
    suspend fun getByChapter(chapterId: Long): List<ReviewLogEntity>

    @Query("SELECT * FROM review_logs ORDER BY reviewedAtMillis ASC")
    suspend fun getAll(): List<ReviewLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ReviewLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<ReviewLogEntity>)

    @Query("DELETE FROM review_logs WHERE chapterId = :chapterId")
    suspend fun deleteByChapter(chapterId: Long)

    @Query("DELETE FROM review_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM review_logs")
    suspend fun deleteAll()
}

@Dao
interface ImpQuestionDao {
    @Query("SELECT * FROM imp_questions WHERE subjectId = :subjectId ORDER BY frequencyCount DESC, estimatedMarks DESC, id ASC")
    fun observeBySubject(subjectId: Long): Flow<List<ImpQuestionEntity>>

    @Query("SELECT * FROM imp_questions WHERE chapterId = :chapterId ORDER BY frequencyCount DESC, estimatedMarks DESC, id ASC")
    fun observeByChapter(chapterId: Long): Flow<List<ImpQuestionEntity>>

    @Query("SELECT * FROM imp_questions ORDER BY frequencyCount DESC, estimatedMarks DESC")
    suspend fun getAll(): List<ImpQuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(question: ImpQuestionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(questions: List<ImpQuestionEntity>)

    @Update
    suspend fun update(question: ImpQuestionEntity)

    @Query("DELETE FROM imp_questions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM imp_questions WHERE subjectId = :subjectId")
    suspend fun deleteBySubject(subjectId: Long)

    @Query("DELETE FROM imp_questions")
    suspend fun deleteAll()
}

@Dao
interface PyqDocumentDao {
    @Query("SELECT * FROM pyq_documents WHERE subjectId = :subjectId ORDER BY analyzedAtMillis DESC")
    fun observeBySubject(subjectId: Long): Flow<List<PyqDocumentEntity>>

    @Query("SELECT * FROM pyq_documents ORDER BY analyzedAtMillis DESC")
    suspend fun getAll(): List<PyqDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(docs: List<PyqDocumentEntity>)

    @Query("DELETE FROM pyq_documents WHERE subjectId = :subjectId")
    suspend fun deleteBySubject(subjectId: Long)

    @Query("DELETE FROM pyq_documents")
    suspend fun deleteAll()
}

@Dao
interface PlannedTaskDao {
    @Query("SELECT * FROM planned_tasks ORDER BY epochDay ASC, isImpTask DESC, scheduledAlarmMillis ASC")
    fun observeAll(): Flow<List<PlannedTaskEntity>>

    @Query("SELECT * FROM planned_tasks ORDER BY epochDay ASC, isImpTask DESC, scheduledAlarmMillis ASC")
    suspend fun getAll(): List<PlannedTaskEntity>

    @Query("SELECT * FROM planned_tasks WHERE epochDay = :epochDay ORDER BY isCompleted ASC, isImpTask DESC, scheduledAlarmMillis ASC")
    fun observeByDay(epochDay: Long): Flow<List<PlannedTaskEntity>>

    @Query("SELECT * FROM planned_tasks WHERE id = :id")
    suspend fun getById(id: Long): PlannedTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: PlannedTaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<PlannedTaskEntity>)

    @Update
    suspend fun update(task: PlannedTaskEntity)

    @Update
    suspend fun updateAll(tasks: List<PlannedTaskEntity>)

    @Delete
    suspend fun delete(task: PlannedTaskEntity)

    @Query("DELETE FROM planned_tasks WHERE epochDay >= :fromEpochDay AND isCompleted = 0")
    suspend fun deleteUncompletedFromDay(fromEpochDay: Long)

    @Transaction
    suspend fun replaceRoadmapTasksFrom(fromEpochDay: Long, tasks: List<PlannedTaskEntity>) {
        deleteUncompletedFromDay(fromEpochDay)
        insertAll(tasks)
    }

    @Query("DELETE FROM planned_tasks")
    suspend fun deleteAll()
}

@Dao
interface QuietHoursDao {
    @Query("SELECT * FROM weekly_quiet_slots ORDER BY dayOfWeek ASC, hour ASC")
    fun observeWeeklySlots(): Flow<List<WeeklyQuietSlotEntity>>

    @Query("SELECT * FROM weekly_quiet_slots ORDER BY dayOfWeek ASC, hour ASC")
    suspend fun getWeeklySlots(): List<WeeklyQuietSlotEntity>

    @Query("SELECT COUNT(*) FROM weekly_quiet_slots")
    suspend fun countWeeklySlots(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklySlot(slot: WeeklyQuietSlotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklySlots(slots: List<WeeklyQuietSlotEntity>)

    @Query("SELECT * FROM daily_quiet_overrides ORDER BY epochDay ASC, hour ASC")
    fun observeDailyOverrides(): Flow<List<DailyQuietOverrideEntity>>

    @Query("SELECT * FROM daily_quiet_overrides ORDER BY epochDay ASC, hour ASC")
    suspend fun getDailyOverrides(): List<DailyQuietOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyOverride(overrideSlot: DailyQuietOverrideEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyOverrides(overrideSlots: List<DailyQuietOverrideEntity>)

    @Query("DELETE FROM daily_quiet_overrides WHERE epochDay = :epochDay")
    suspend fun clearDayOverrides(epochDay: Long)

    @Query("DELETE FROM daily_quiet_overrides WHERE epochDay < :beforeEpochDay")
    suspend fun pruneOldOverrides(beforeEpochDay: Long)

    @Query("DELETE FROM weekly_quiet_slots")
    suspend fun deleteAllWeekly()

    @Query("DELETE FROM daily_quiet_overrides")
    suspend fun deleteAllDaily()
}

@Dao
interface AcademicDeadlineDao {
    @Query("SELECT * FROM academic_deadlines ORDER BY isCompleted ASC, dueEpochDay ASC, id ASC")
    fun observeAll(): Flow<List<AcademicDeadlineEntity>>

    @Query("SELECT * FROM academic_deadlines ORDER BY isCompleted ASC, dueEpochDay ASC, id ASC")
    suspend fun getAll(): List<AcademicDeadlineEntity>

    @Query("SELECT * FROM academic_deadlines WHERE id = :id")
    suspend fun getById(id: Long): AcademicDeadlineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(deadline: AcademicDeadlineEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(deadlines: List<AcademicDeadlineEntity>)

    @Update
    suspend fun update(deadline: AcademicDeadlineEntity)

    @Delete
    suspend fun delete(deadline: AcademicDeadlineEntity)

    @Query("DELETE FROM academic_deadlines")
    suspend fun deleteAll()
}
