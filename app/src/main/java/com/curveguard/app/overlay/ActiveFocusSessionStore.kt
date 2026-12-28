package com.curveguard.app.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveFocusSession(
    val isActive: Boolean = false,
    val chapterId: Long = -1L,
    val chapterTitle: String = "",
    val subjectName: String = "",
    val remainingSeconds: Int = 0,
    val emergencyPassUntilMillis: Long = 0L
)

/**
 * Shared process state syncing the active Revision Focus Timer to HoverAgentOverlayService
 * and the Laptop Web Companion.
 */
object ActiveFocusSessionStore {
    private val _state = MutableStateFlow(ActiveFocusSession())
    val state: StateFlow<ActiveFocusSession> = _state.asStateFlow()

    fun startOrUpdate(
        chapterId: Long,
        chapterTitle: String,
        subjectName: String,
        remainingSeconds: Int,
        isRunning: Boolean
    ) {
        val prev = _state.value
        _state.value = ActiveFocusSession(
            isActive = isRunning && remainingSeconds > 0,
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            subjectName = subjectName,
            remainingSeconds = remainingSeconds.coerceAtLeast(0),
            emergencyPassUntilMillis = prev.emergencyPassUntilMillis
        )
    }

    fun grantEmergencyPass(minutes: Int = 2) {
        val until = System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L
        _state.value = _state.value.copy(emergencyPassUntilMillis = until)
    }

    fun stopSession() {
        _state.value = ActiveFocusSession()
    }
}
