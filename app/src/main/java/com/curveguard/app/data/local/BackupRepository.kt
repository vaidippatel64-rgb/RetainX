package com.curveguard.app.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CurveGuardBackupPayload(
    val version: Int = 1,
    val exportedAtMillis: Long,
    val dailyStudyHoursTarget: Float,
    val defaultRevisionTimerMinutes: Int,
    val nagIntervalMinutes: Int,
    val survivalMode8020: Boolean,
    val geminiModelId: String,
    val subjects: List<SubjectEntity>,
    val chapters: List<ChapterEntity>,
    val reviewLogs: List<ReviewLogEntity>,
    val impQuestions: List<ImpQuestionEntity>,
    val pyqDocuments: List<PyqDocumentEntity>,
    val plannedTasks: List<PlannedTaskEntity>,
    val weeklyQuietSlots: List<WeeklyQuietSlotEntity>,
    val dailyQuietOverrides: List<DailyQuietOverrideEntity>,
    val deadlines: List<AcademicDeadlineEntity> = emptyList()
)

class BackupRepository(
    private val context: Context,
    private val database: CurveGuardDatabase,
    private val settingsRepository: SettingsRepository
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    suspend fun exportToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsRepository.getSettings()
            val subjects = database.subjectDao().getAll()
            val chapters = database.chapterDao().getAll()
            val payload = CurveGuardBackupPayload(
                exportedAtMillis = System.currentTimeMillis(),
                dailyStudyHoursTarget = settings.dailyStudyHoursTarget,
                defaultRevisionTimerMinutes = settings.defaultRevisionTimerMinutes,
                nagIntervalMinutes = settings.nagIntervalMinutes,
                survivalMode8020 = settings.survivalMode8020,
                geminiModelId = settings.geminiModelId,
                subjects = subjects,
                chapters = chapters,
                reviewLogs = database.reviewLogDao().getAll(),
                impQuestions = database.impQuestionDao().getAll(),
                pyqDocuments = database.pyqDocumentDao().getAll(),
                plannedTasks = database.plannedTaskDao().getAll(),
                weeklyQuietSlots = database.quietHoursDao().getWeeklySlots(),
                dailyQuietOverrides = database.quietHoursDao().getDailyOverrides(),
                deadlines = database.academicDeadlineDao().getAll()
            )
            val serialized = json.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(serialized.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: error("Unable to open destination backup file")
            chapters.size
        }
    }

    suspend fun importFromUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to read backup file")
            val payload = json.decodeFromString<CurveGuardBackupPayload>(raw)

            database.withTransaction {
                database.academicDeadlineDao().deleteAll()
                database.plannedTaskDao().deleteAll()
                database.impQuestionDao().deleteAll()
                database.pyqDocumentDao().deleteAll()
                database.reviewLogDao().deleteAll()
                database.chapterDao().deleteAll()
                database.subjectDao().deleteAll()
                database.quietHoursDao().deleteAllWeekly()
                database.quietHoursDao().deleteAllDaily()

                database.subjectDao().insertAll(payload.subjects)
                database.chapterDao().insertAll(payload.chapters)
                database.reviewLogDao().insertAll(payload.reviewLogs)
                database.impQuestionDao().insertAll(payload.impQuestions)
                database.pyqDocumentDao().insertAll(payload.pyqDocuments)
                database.plannedTaskDao().insertAll(payload.plannedTasks)
                database.academicDeadlineDao().insertAll(payload.deadlines)
                database.quietHoursDao().upsertWeeklySlots(
                    payload.weeklyQuietSlots.ifEmpty { CurveGuardDatabase.defaultWeeklyQuietSlots() }
                )
                database.quietHoursDao().upsertDailyOverrides(payload.dailyQuietOverrides)
            }

            settingsRepository.setDailyStudyHoursTarget(payload.dailyStudyHoursTarget)
            settingsRepository.setDefaultRevisionTimerMinutes(payload.defaultRevisionTimerMinutes)
            settingsRepository.setNagIntervalMinutes(payload.nagIntervalMinutes)
            settingsRepository.setSurvivalMode8020(payload.survivalMode8020)
            settingsRepository.setGeminiModelId(payload.geminiModelId)

            payload.chapters.size
        }
    }
}
