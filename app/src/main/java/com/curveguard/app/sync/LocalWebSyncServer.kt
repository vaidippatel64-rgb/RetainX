package com.curveguard.app.sync

import android.content.Context
import android.util.Log
import com.curveguard.app.ai.CoachActionType
import com.curveguard.app.ai.StudyCoachAgent
import com.curveguard.app.data.StudyRepository
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.domain.QuietHoursEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

/**
 * Lightweight embedded HTTP/1.1 + Server-Sent Events (SSE) server running inside the
 * Android app on port 8787 (with fallback 8788). Serves the 3D Creamy-White Luxury Web App
 * to the user's laptop over USB (`adb forward tcp:8787 tcp:8787`) or Wi-Fi / Mobile Hotspot,
 * enabling instant bidirectional <100 ms syncing between Phone and Laptop.
 */
class LocalWebSyncServer(
    private val context: Context,
    private val repository: StudyRepository,
    private val coachAgent: StudyCoachAgent
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val sseStreams = CopyOnWriteArrayList<OutputStream>()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _activePort = MutableStateFlow(DEFAULT_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    @Synchronized
    fun start() {
        if (_isRunning.value) return
        val candidatePorts = listOf(DEFAULT_PORT, FALLBACK_PORT)
        var boundSocket: ServerSocket? = null
        var boundPort = DEFAULT_PORT
        for (port in candidatePorts) {
            runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
            }.onSuccess { sock ->
                boundSocket = sock
                boundPort = port
            }
            if (boundSocket != null) break
        }

        val server = boundSocket ?: run {
            Log.e("CurveGuardSync", "Failed to bind LocalWebSyncServer on ports $candidatePorts")
            return
        }

        serverSocket = server
        _activePort.value = boundPort
        _isRunning.value = true
        Log.i("CurveGuardSync", "LocalWebSyncServer listening on port $boundPort")

        acceptJob = scope.launch {
            while (isActive && !server.isClosed) {
                try {
                    val client = server.accept()
                    launch { handleClient(client) }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        sseStreams.forEach { runCatching { it.close() } }
        sseStreams.clear()
        _connectedClients.value = 0
        _isRunning.value = false
    }

    fun broadcastChange() {
        if (!_isRunning.value || sseStreams.isEmpty()) return
        val payload = "event: sync\ndata: {\"ts\":${System.currentTimeMillis()}}\n\n".toByteArray(Charsets.UTF_8)
        scope.launch {
            for (out in sseStreams) {
                try {
                    synchronized(out) {
                        out.write(payload)
                        out.flush()
                    }
                } catch (_: Exception) {
                    sseStreams.remove(out)
                    _connectedClients.value = sseStreams.size
                    runCatching { out.close() }
                }
            }
        }
    }

    fun getLocalUrls(): List<String> {
        val port = _activePort.value
        val urls = mutableListOf("http://localhost:$port")
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        urls.add("http://${addr.hostAddress}:$port")
                    }
                }
            }
        }
        return urls.distinct()
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readAsciiLine(input) ?: run {
                socket.close()
                return
            }
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                socket.close()
                return
            }
            val method = parts[0].uppercase()
            val rawPath = parts[1].substringBefore("?")

            var contentLength = 0
            while (true) {
                val headerLine = readAsciiLine(input) ?: break
                if (headerLine.isEmpty()) break
                val colon = headerLine.indexOf(':')
                if (colon > 0) {
                    val name = headerLine.substring(0, colon).trim().lowercase()
                    val value = headerLine.substring(colon + 1).trim()
                    if (name == "content-length") {
                        contentLength = value.toIntOrNull() ?: 0
                    }
                }
            }

            if (method == "OPTIONS") {
                writeHttpResponse(output, 204, "text/plain", ByteArray(0))
                socket.close()
                return
            }

            if (method == "GET" && rawPath == "/api/events") {
                handleSseStream(socket, output)
                return
            }

            val bodyString = if (contentLength > 0) {
                val buf = ByteArray(contentLength.coerceAtMost(2_000_000))
                var offset = 0
                while (offset < buf.size) {
                    val read = input.read(buf, offset, buf.size - offset)
                    if (read <= 0) break
                    offset += read
                }
                String(buf, 0, offset, Charsets.UTF_8)
            } else ""

            when {
                method == "GET" && (rawPath == "/" || rawPath == "/vault" || rawPath == "/index.html") -> {
                    val html = loadWebHtml().toByteArray(Charsets.UTF_8)
                    writeHttpResponse(output, 200, "text/html; charset=utf-8", html)
                }
                method == "GET" && rawPath == "/api/state" -> {
                    val dto = buildWebState()
                    val jsonBytes = json.encodeToString(dto).toByteArray(Charsets.UTF_8)
                    writeHttpResponse(output, 200, "application/json; charset=utf-8", jsonBytes)
                }
                method == "POST" && rawPath.startsWith("/api/") -> {
                    val res = handlePostApi(rawPath, bodyString)
                    val jsonBytes = json.encodeToString(res).toByteArray(Charsets.UTF_8)
                    writeHttpResponse(output, 200, "application/json; charset=utf-8", jsonBytes)
                }
                else -> {
                    val err = """{"ok":false,"message":"Not found"}""".toByteArray(Charsets.UTF_8)
                    writeHttpResponse(output, 404, "application/json; charset=utf-8", err)
                }
            }
            socket.close()
        } catch (e: Exception) {
            Log.w("CurveGuardSync", "Client socket error: ${e.message}")
            runCatching { socket.close() }
        }
    }

    private suspend fun handleSseStream(socket: Socket, output: OutputStream) {
        socket.soTimeout = 0
        val headers = (
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/event-stream; charset=utf-8\r\n" +
                "Cache-Control: no-cache\r\n" +
                "Connection: keep-alive\r\n" +
                "Access-Control-Allow-Origin: *\r\n\r\n" +
                "event: sync\ndata: {\"ts\":${System.currentTimeMillis()}}\n\n"
            ).toByteArray(Charsets.UTF_8)

        synchronized(output) {
            output.write(headers)
            output.flush()
        }
        sseStreams.add(output)
        _connectedClients.value = sseStreams.size

        try {
            while (_isRunning.value && !socket.isClosed) {
                delay(18_000L)
                synchronized(output) {
                    output.write(": ping\n\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            }
        } catch (_: Exception) {
        } finally {
            sseStreams.remove(output)
            _connectedClients.value = sseStreams.size
            runCatching { socket.close() }
        }
    }

    private suspend fun handlePostApi(path: String, body: String): ApiActionResult {
        return try {
            when (path) {
                "/api/vault/log" -> {
                    val req = json.decodeFromString<VaultLogRequest>(body)
                    val targetDay = req.completedOnEpochDay ?: LocalDate.now().toEpochDay()
                    if (req.chapterId != null && req.chapterId > 0L) {
                        repository.logChapterCompletedInVault(req.chapterId, targetDay)
                        ApiActionResult(true, "Logged chapter in Vault", mutated = true)
                    } else if (req.subjectName.isNotBlank() && req.chapterTitle.isNotBlank()) {
                        repository.logNewChapterInVault(
                            subjectName = req.subjectName,
                            chapterTitle = req.chapterTitle,
                            unitName = req.unitName,
                            difficulty = req.difficulty,
                            completedOnEpochDay = targetDay
                        )
                        ApiActionResult(true, "Created & logged ${req.chapterTitle} in Vault", mutated = true)
                    } else {
                        ApiActionResult(false, "Missing chapterId or subject/title")
                    }
                }
                "/api/vault/revise" -> {
                    val req = json.decodeFromString<ReviseRequest>(body)
                    repository.completeChapterRevision(
                        chapterId = req.chapterId,
                        recallRating = req.recallRating.coerceIn(1, 4),
                        durationMinutes = req.durationMinutes.coerceAtLeast(1)
                    )
                    ApiActionResult(true, "Recorded revision & updated forgetting curve", mutated = true)
                }
                "/api/chapter/reset" -> {
                    val req = json.decodeFromString<ChapterIdRequest>(body)
                    repository.resetChapterToNotStarted(req.chapterId)
                    ApiActionResult(true, "Reset chapter to Not Started", mutated = true)
                }
                "/api/chapter/status" -> {
                    val req = json.decodeFromString<ChapterStatusRequest>(body)
                    repository.setChapterStatus(req.chapterId, req.status)
                    ApiActionResult(true, "Updated chapter status", mutated = true)
                }
                "/api/chapter/add" -> {
                    val req = json.decodeFromString<ChapterAddRequest>(body)
                    val existing = repository.db.chapterDao().getBySubject(req.subjectId).size
                    repository.addChapter(
                        subjectId = req.subjectId,
                        unitName = req.unitName,
                        unitOrder = existing + 1,
                        title = req.title,
                        difficulty = req.difficulty,
                        weightageScore = req.weightageScore,
                        estimatedHours = req.estimatedHours,
                        studiedToday = req.studiedToday
                    )
                    ApiActionResult(true, "Added chapter ${req.title}", mutated = true)
                }
                "/api/chapter/edit" -> {
                    val req = json.decodeFromString<ChapterEditRequest>(body)
                    val existing = repository.db.chapterDao().getById(req.chapterId)
                        ?: return ApiActionResult(false, "Chapter not found")
                    repository.updateChapter(
                        existing.copy(
                            title = req.title?.trim()?.ifBlank { existing.title } ?: existing.title,
                            unitName = req.unitName?.trim()?.ifBlank { existing.unitName } ?: existing.unitName,
                            unitOrder = req.unitOrder?.coerceAtLeast(1) ?: existing.unitOrder,
                            weightageScore = req.weightageScore?.coerceIn(10, 100) ?: existing.weightageScore,
                            estimatedHours = req.estimatedHours?.coerceIn(0.5f, 10f) ?: existing.estimatedHours,
                            difficulty = req.difficulty?.coerceIn(1, 3) ?: existing.difficulty,
                            inExamScope = req.inExamScope ?: existing.inExamScope,
                            isImpChapter = req.isImpChapter ?: existing.isImpChapter,
                            quickNotes = req.quickNotes ?: existing.quickNotes
                        )
                    )
                    ApiActionResult(true, "Updated chapter", mutated = true)
                }
                "/api/chapter/delete" -> {
                    val req = json.decodeFromString<ChapterIdRequest>(body)
                    val ch = repository.db.chapterDao().getById(req.chapterId)
                        ?: return ApiActionResult(false, "Chapter not found")
                    repository.deleteChapter(ch)
                    ApiActionResult(true, "Deleted ${ch.title}", mutated = true)
                }
                "/api/subject/add" -> {
                    val req = json.decodeFromString<SubjectAddRequest>(body)
                    repository.addSubject(req.name, req.code, req.colorHex)
                    ApiActionResult(true, "Created subject ${req.name}", mutated = true)
                }
                "/api/subject/edit" -> {
                    val req = json.decodeFromString<SubjectEditRequest>(body)
                    repository.updateSubjectDetails(req.subjectId, req.name, req.code, req.colorHex)
                    ApiActionResult(true, "Updated subject", mutated = true)
                }
                "/api/subject/exam-date" -> {
                    val req = json.decodeFromString<ExamDateRequest>(body)
                    repository.updateSubjectExamSettings(req.subjectId, req.examDateEpochDay, req.bufferDays)
                    ApiActionResult(true, "Updated exam date & rebuilt roadmap", mutated = true)
                }
                "/api/subject/delete" -> {
                    val req = json.decodeFromString<SubjectIdRequest>(body)
                    val subj = repository.db.subjectDao().getById(req.subjectId)
                        ?: return ApiActionResult(false, "Subject not found")
                    repository.deleteSubject(subj)
                    ApiActionResult(true, "Deleted ${subj.name}", mutated = true)
                }
                "/api/task/complete" -> {
                    val req = json.decodeFromString<TaskActionRequest>(body)
                    repository.markPlannedTaskCompleted(req.taskId)
                    ApiActionResult(true, "Marked task complete", mutated = true)
                }
                "/api/task/undo" -> {
                    val req = json.decodeFromString<TaskActionRequest>(body)
                    repository.unmarkPlannedTaskCompleted(req.taskId)
                    ApiActionResult(true, "Undid task completion", mutated = true)
                }
                "/api/task/replace" -> {
                    val req = json.decodeFromString<TaskReplaceRequest>(body)
                    val ok = repository.replaceTaskWithChapterAndRearrange(
                        targetTaskId = req.taskId,
                        replacementChapterId = req.replacementChapterId,
                        markOriginalDone = req.markOriginalDone,
                        markOriginalEasy = req.markOriginalEasy,
                        note = req.note
                    )
                    ApiActionResult(ok, if (ok) "Replaced & rearranged schedule" else "Task not found", mutated = ok)
                }
                "/api/roadmap/rebalance" -> {
                    repository.regenerateExamRoadmap()
                    ApiActionResult(true, "Rebalanced 0→100 roadmap", mutated = true)
                }
                "/api/quiet/toggle-today" -> {
                    val req = json.decodeFromString<QuietToggleRequest>(body)
                    repository.toggleTodayHourQuiet(LocalDate.now().toEpochDay(), req.hour.coerceIn(0, 23), req.isQuiet)
                    ApiActionResult(true, "Updated today's hour ${req.hour}", mutated = true)
                }
                "/api/quiet/mute" -> {
                    val req = json.decodeFromString<MuteRequest>(body)
                    repository.muteTemporarily(req.minutes)
                    ApiActionResult(true, "Muted ${req.minutes}m", mutated = true)
                }
                "/api/quiet/clear-mute" -> {
                    repository.clearTemporaryMute()
                    ApiActionResult(true, "Resumed alarms", mutated = true)
                }
                "/api/undo" -> {
                    val undone = repository.undo()
                    ApiActionResult(undone != null, undone ?: "Nothing to undo", mutated = undone != null)
                }
                "/api/redo" -> {
                    val redone = repository.redo()
                    ApiActionResult(redone != null, redone ?: "Nothing to redo", mutated = redone != null)
                }
                "/api/ai/chat" -> {
                    val req = json.decodeFromString<AiChatRequest>(body)
                    if (req.undoPreviousMutation) {
                        repository.undo()
                    }
                    val snap = repository.getLiveSnapshot()
                    val settings = repository.settingsRepository.getSettings()
                    val apiKey = repository.settingsRepository.getDecryptedApiKey()
                    val resp = coachAgent.askCoach(
                        userMessage = req.message,
                        snapshot = snap,
                        apiKey = apiKey,
                        preferredModel = settings.geminiModelId,
                        forceAlternative = req.forceAlternative
                    )
                    var mutated = false
                    when (resp.actionType) {
                        CoachActionType.LOG_CHAPTER_DONE -> {
                            resp.targetChapterId?.let {
                                repository.logChapterByFuzzyMatch(it)
                                mutated = true
                            }
                        }
                        CoachActionType.RECORD_REVISION -> {
                            resp.targetChapterId?.let {
                                repository.completeChapterRevision(it, resp.recallRating ?: 3, settings.defaultRevisionTimerMinutes)
                                mutated = true
                            }
                        }
                        CoachActionType.UNDO_CHAPTER_DONE -> {
                            resp.targetChapterId?.let {
                                repository.resetChapterToNotStarted(it)
                                mutated = true
                            }
                        }
                        CoachActionType.REPLACE_TODAY_CHAPTER -> {
                            resp.replacementChapterId?.let { repl ->
                                mutated = repository.addOrReplaceTodayStudyAndRearrange(
                                    replacementChapterId = repl,
                                    targetChapterId = resp.targetChapterId,
                                    markOriginalDone = !resp.keepOldInRoadmap,
                                    markOriginalEasy = req.message.contains("easy", ignoreCase = true),
                                    note = resp.reply
                                )
                            }
                        }
                        CoachActionType.SWAP_CHAPTER -> {
                            val t = resp.targetChapterId
                            val r = resp.replacementChapterId
                            if (t != null && r != null) {
                                mutated = repository.executeSwapByChapterId(t, r, resp.reply, true, req.message.contains("easy", true))
                            }
                        }
                        CoachActionType.EDIT_CHAPTER -> {
                            val ch = resp.targetChapterId?.let { repository.db.chapterDao().getById(it) }
                            if (ch != null) {
                                repository.updateChapter(
                                    ch.copy(
                                        title = resp.newTitle?.ifBlank { ch.title } ?: ch.title,
                                        weightageScore = resp.newWeightage ?: ch.weightageScore,
                                        difficulty = resp.newDifficulty ?: ch.difficulty,
                                        isImpChapter = resp.markImp ?: ch.isImpChapter
                                    )
                                )
                                mutated = true
                            }
                        }
                        CoachActionType.PAUSE_SUBJECT_DAYS -> {
                            val ids = resp.targetSubjectIds
                            val days = (resp.pauseDays ?: 3).coerceIn(1, 30)
                            if (ids.isNotEmpty()) {
                                repository.pauseSubjectsForDays(ids, days)
                                mutated = true
                            }
                        }
                        CoachActionType.RESUME_SUBJECT -> {
                            repository.resumeSubjects(resp.targetSubjectIds)
                            mutated = true
                        }
                        CoachActionType.UNDO_LAST -> mutated = repository.undo() != null
                        CoachActionType.REDO_LAST -> mutated = repository.redo() != null
                        CoachActionType.MUTE_HOURS -> repository.muteTemporarily(resp.muteMinutes ?: 60)
                        CoachActionType.SET_HOUR_QUIET -> {
                            val hr = resp.toggleHour
                            val q = resp.setQuiet
                            if (hr != null && q != null) {
                                repository.toggleTodayHourQuiet(LocalDate.now().toEpochDay(), hr.coerceIn(0, 23), q)
                            }
                        }
                        CoachActionType.REBALANCE_ROADMAP -> {
                            repository.regenerateExamRoadmap()
                            mutated = true
                        }
                        else -> {}
                    }
                    ApiActionResult(true, message = resp.modelUsed, mutated = mutated, reply = resp.reply)
                }
                "/api/energy/toggle-today" -> {
                    val req = json.decodeFromString<LowEnergyRequest>(body)
                    repository.toggleLowEnergyToday(req.enabled)
                    ApiActionResult(true, if (req.enabled) "Low-Energy Day enabled" else "Full Schedule restored", mutated = true)
                }
                "/api/deadline/add" -> {
                    val req = json.decodeFromString<DeadlineAddRequest>(body)
                    repository.addAcademicDeadline(
                        title = req.title,
                        category = req.category,
                        subjectId = req.subjectId,
                        dueEpochDay = req.dueEpochDay,
                        estimatedPrepHours = req.estimatedPrepHours,
                        notes = req.notes
                    )
                    ApiActionResult(true, "Added deadline ${req.title}", mutated = true)
                }
                "/api/deadline/toggle" -> {
                    val req = json.decodeFromString<DeadlineIdRequest>(body)
                    repository.toggleAcademicDeadlineCompleted(req.deadlineId)
                    ApiActionResult(true, "Updated deadline status", mutated = true)
                }
                "/api/deadline/delete" -> {
                    val req = json.decodeFromString<DeadlineIdRequest>(body)
                    repository.deleteAcademicDeadline(req.deadlineId)
                    ApiActionResult(true, "Deleted deadline", mutated = true)
                }
                "/api/vault/snooze" -> {
                    val req = json.decodeFromString<VaultSnoozeRequest>(body)
                    repository.snoozeChapterVault(req.chapterId, req.minutes)
                    ApiActionResult(true, "Snoozed chapter by ${req.minutes}m", mutated = true)
                }
                "/api/subject/resume" -> {
                    val req = if (body.isBlank()) SubjectResumeRequest() else json.decodeFromString<SubjectResumeRequest>(body)
                    val ids = req.subjectId?.let { listOf(it) } ?: emptyList()
                    repository.resumeSubjects(ids)
                    ApiActionResult(true, "Resumed paused subject(s) & rebalanced roadmap", mutated = true)
                }
                else -> ApiActionResult(false, "Unknown endpoint: $path")
            }
        } catch (e: Exception) {
            ApiActionResult(false, e.message ?: "Request failed")
        }
    }

    suspend fun buildWebState(): WebSyncStateDto {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()
        val settings = repository.settingsRepository.getSettings()
        val subjects = repository.db.subjectDao().getAll()
        val chapters = repository.db.chapterDao().getAll()
        val reviewLogs = repository.db.reviewLogDao().getAll()
        val impQuestions = repository.db.impQuestionDao().getAll()
        val plannedTasks = repository.db.plannedTaskDao().getAll()
        val deadlines = repository.db.academicDeadlineDao().getAll()
        val weeklySlots = repository.db.quietHoursDao().getWeeklySlots()
        val dailyOverrides = repository.db.quietHoursDao().getDailyOverrides()

        val window = QuietHoursEngine.describeCurrentWindow(
            nowMillis = now,
            weeklySlots = weeklySlots,
            dailyOverrides = dailyOverrides,
            muteUntilEpochMillis = settings.muteUntilEpochMillis,
            zoneId = zone
        )
        val todaySlots = QuietHoursEngine.getEffectiveDaySlots(today, weeklySlots, dailyOverrides, zone).map {
            WebHourSlotDto(it.hour, it.isQuiet, it.isOverride)
        }

        val webChapters = chapters.map { ch ->
            val isStudied = ch.status != ChapterStatus.NOT_STARTED && ch.lastReviewedMillis != null
            val ret = if (isStudied) ForgettingCurveEngine.currentRetention(ch, now) else 0.0
            val target = ForgettingCurveEngine.targetRetentionFor(ch.isImpChapter)
            val elapsed = ch.lastReviewedMillis?.let { maxOf(0.0, (now - it) / ForgettingCurveEngine.DAY_MS) } ?: 0.0
            val daysLeft = ForgettingCurveEngine.daysUntilTargetThreshold(ch.stabilityDays, target) - elapsed
            WebChapterDto(
                id = ch.id,
                subjectId = ch.subjectId,
                unitName = ch.unitName,
                unitOrder = ch.unitOrder,
                title = ch.title,
                difficulty = ch.difficulty,
                weightageScore = ch.weightageScore,
                estimatedHours = ch.estimatedHours,
                inExamScope = ch.inExamScope,
                status = ch.status,
                stabilityDays = ch.stabilityDays,
                fsrsDifficulty = ch.fsrsDifficulty,
                reviewCount = ch.reviewCount,
                lastReviewedMillis = ch.lastReviewedMillis,
                nextReviewMillis = ch.nextReviewMillis,
                isImpChapter = ch.isImpChapter,
                impScore = ch.impScore,
                impSummary = ch.impSummary,
                quickNotes = ch.quickNotes,
                retentionPct = (ret * 100).roundToInt(),
                targetRetentionPct = (target * 100).roundToInt(),
                isOverdue = ForgettingCurveEngine.isOverdue(ch, now),
                daysUntilThreshold = daysLeft
            )
        }

        val vaultTimetable = ForgettingCurveEngine.buildVaultRevisionTimetable(chapters, now, daysAhead = 30, zoneId = zone)
            .map {
                WebVaultTimetableDto(
                    epochDay = it.epochDay,
                    chapterId = it.chapterId,
                    subjectId = it.subjectId,
                    passNumber = it.passNumber,
                    dayLabel = it.dayLabel,
                    isDueOrOverdue = it.isDueOrOverdue,
                    retentionAtPassPct = (it.retentionAtPass * 100).roundToInt(),
                    isImpChapter = it.isImpChapter
                )
            }

        val undoState = repository.undoRedoManager.state.value
        val snapshot = repository.getLiveSnapshot()
        val nudge = coachAgent.buildLocalProactiveNudge(snapshot)
        val impDays = plannedTasks.filter { it.isImpTask }.map { it.epochDay }.distinct()

        val lowEnergyToday = (settings.lowEnergyEpochDay == today)
        val pausedMap = SettingsRepository.parseSubjectPauses(settings.subjectPauseMapCsv)
            .filterValues { it > today }

        return WebSyncStateDto(
            updatedAtMillis = now,
            todayEpochDay = today,
            windowStatusLabel = window.summaryLabel,
            isQuietNow = window.isQuietNow,
            freeHoursRemaining = window.freeHoursRemainingToday,
            canUndo = undoState.canUndo,
            canRedo = undoState.canRedo,
            undoLabel = undoState.undoLabel,
            redoLabel = undoState.redoLabel,
            proactiveNudge = nudge,
            settings = WebSettingsSummaryDto(
                dailyStudyHoursTarget = settings.dailyStudyHoursTarget,
                defaultRevisionTimerMinutes = settings.defaultRevisionTimerMinutes,
                survivalMode8020 = settings.survivalMode8020,
                geminiModelId = settings.geminiModelId,
                hasGeminiKey = settings.hasApiKey,
                cloudSyncEnabled = settings.cloudSyncEnabled,
                cloudSyncUrl = settings.cloudSyncUrl,
                cloudSyncCode = settings.cloudSyncCode
            ),
            subjects = subjects,
            chapters = webChapters,
            reviewLogs = reviewLogs,
            impQuestions = impQuestions,
            plannedTasks = plannedTasks,
            vaultTimetable = vaultTimetable,
            todaySlots = todaySlots,
            impDays = impDays,
            lowEnergyToday = lowEnergyToday,
            distractionShieldEnabled = settings.distractionShieldEnabled,
            deadlines = deadlines,
            pausedSubjects = pausedMap
        )
    }

    private fun loadWebHtml(): String {
        return runCatching {
            context.assets.open("web/index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse {
            "<html><body><h2>CurveGuard Web Asset Missing</h2></body></html>"
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
            b = input.read()
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    private fun writeHttpResponse(
        output: OutputStream,
        statusCode: Int,
        contentType: String,
        body: ByteArray
    ) {
        val statusText = when (statusCode) {
            200 -> "OK"
            204 -> "No Content"
            404 -> "Not Found"
            else -> "Error"
        }
        val headers = (
            "HTTP/1.1 $statusCode $statusText\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
                "Access-Control-Allow-Headers: Content-Type\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        output.write(headers)
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    companion object {
        const val DEFAULT_PORT = 8787
        const val FALLBACK_PORT = 8788
    }
}
