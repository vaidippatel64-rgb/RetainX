package com.curveguard.app.sync

import androidx.room.withTransaction
import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.CurveGuardDatabase
import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PyqDocumentEntity
import com.curveguard.app.data.local.ReviewLogEntity
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
data class CloudSyncEnvelope(
    val updatedAtMillis: Long,
    val sourceDeviceId: String,
    val dailyStudyHoursTarget: Float,
    val defaultRevisionTimerMinutes: Int,
    val survivalMode8020: Boolean,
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

/**
 * Optional Firebase Realtime Database REST sync enabling anywhere-over-5G
 * bidirectional syncing between Phone and Laptop Web Companion when not on the same Wi-Fi/USB.
 */
class CloudSyncManager(
    private val database: CurveGuardDatabase,
    private val settingsRepository: SettingsRepository,
    private val onRemoteApplied: suspend () -> Unit
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val localDeviceId = "android_${UUID.randomUUID().toString().take(8)}"
    private var lastAppliedRemoteTs = 0L
    private var debouncePushJob: Job? = null
    private var pollJob: Job? = null

    fun startPollingLoop() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                delay(6_000L)
                val s = settingsRepository.getSettings()
                if (s.cloudSyncEnabled && s.cloudSyncUrl.isNotBlank()) {
                    pullIfNewer(s.cloudSyncUrl, s.cloudSyncCode)
                }
            }
        }
    }

    fun schedulePush() {
        debouncePushJob?.cancel()
        debouncePushJob = scope.launch {
            delay(500L)
            val s = settingsRepository.getSettings()
            if (s.cloudSyncEnabled && s.cloudSyncUrl.isNotBlank()) {
                pushNow(s.cloudSyncUrl, s.cloudSyncCode)
            }
        }
    }

    suspend fun pushNow(baseUrl: String, roomCode: String): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val s = settingsRepository.getSettings()
            val envelope = CloudSyncEnvelope(
                updatedAtMillis = now,
                sourceDeviceId = localDeviceId,
                dailyStudyHoursTarget = s.dailyStudyHoursTarget,
                defaultRevisionTimerMinutes = s.defaultRevisionTimerMinutes,
                survivalMode8020 = s.survivalMode8020,
                subjects = database.subjectDao().getAll(),
                chapters = database.chapterDao().getAll(),
                reviewLogs = database.reviewLogDao().getAll(),
                impQuestions = database.impQuestionDao().getAll(),
                pyqDocuments = database.pyqDocumentDao().getAll(),
                plannedTasks = database.plannedTaskDao().getAll(),
                weeklyQuietSlots = database.quietHoursDao().getWeeklySlots(),
                dailyQuietOverrides = database.quietHoursDao().getDailyOverrides(),
                deadlines = database.academicDeadlineDao().getAll()
            )
            val endpoint = buildFirebaseUrl(baseUrl, roomCode)
            val req = Request.Builder()
                .url(endpoint)
                .put(json.encodeToString(envelope).toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Cloud push failed (${resp.code})")
            }
            lastAppliedRemoteTs = now
            now
        }
    }

    suspend fun pullIfNewer(baseUrl: String, roomCode: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = buildFirebaseUrl(baseUrl, roomCode)
            val req = Request.Builder().url(endpoint).get().build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Cloud pull failed (${resp.code})")
                resp.body?.string().orEmpty()
            }
            if (body.isBlank() || body == "null") return@runCatching false

            val remote = json.decodeFromString<CloudSyncEnvelope>(body)
            if (remote.sourceDeviceId == localDeviceId || remote.updatedAtMillis <= lastAppliedRemoteTs) {
                return@runCatching false
            }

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

                database.subjectDao().insertAll(remote.subjects)
                database.chapterDao().insertAll(remote.chapters)
                database.reviewLogDao().insertAll(remote.reviewLogs)
                database.impQuestionDao().insertAll(remote.impQuestions)
                database.pyqDocumentDao().insertAll(remote.pyqDocuments)
                database.plannedTaskDao().insertAll(remote.plannedTasks)
                database.academicDeadlineDao().insertAll(remote.deadlines)
                if (remote.weeklyQuietSlots.isNotEmpty()) {
                    database.quietHoursDao().upsertWeeklySlots(remote.weeklyQuietSlots)
                }
                database.quietHoursDao().upsertDailyOverrides(remote.dailyQuietOverrides)
            }
            lastAppliedRemoteTs = remote.updatedAtMillis
            onRemoteApplied()
            true
        }
    }

    suspend fun testConnectionAndSync(baseUrl: String, roomCode: String): Result<String> {
        return pushNow(baseUrl, roomCode).map { "Connected & pushed live state cleanly!" }
    }

    private fun buildFirebaseUrl(baseUrl: String, roomCode: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val cleanRoom = roomCode.trim().replace(Regex("""[^a-zA-Z0-9_-]"""), "").ifBlank { "curveguard-main" }
        return "$cleanBase/curveguard/$cleanRoom.json"
    }
}
