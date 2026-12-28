package com.curveguard.app.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Full transactional snapshot of study tables (subjects, chapters, logs, IMP questions,
 * PYQ metadata, and planned tasks) enabling multi-step global Undo / Redo across the app.
 */
data class DatabaseSnapshot(
    val label: String,
    val subjects: List<SubjectEntity>,
    val chapters: List<ChapterEntity>,
    val reviewLogs: List<ReviewLogEntity>,
    val impQuestions: List<ImpQuestionEntity>,
    val pyqDocuments: List<PyqDocumentEntity>,
    val plannedTasks: List<PlannedTaskEntity>,
    val deadlines: List<AcademicDeadlineEntity> = emptyList(),
    val subjectPauseMapCsv: String? = null
)

data class UndoRedoState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String = "",
    val redoLabel: String = "",
    val lastBannerMessage: String = ""
)

class UndoRedoManager(private val maxHistory: Int = 25) {
    private val undoStack = ArrayDeque<DatabaseSnapshot>()
    private val redoStack = ArrayDeque<DatabaseSnapshot>()

    private val _state = MutableStateFlow(UndoRedoState())
    val state: StateFlow<UndoRedoState> = _state.asStateFlow()

    @Synchronized
    fun pushUndoSnapshot(snapshot: DatabaseSnapshot) {
        undoStack.addLast(snapshot)
        while (undoStack.size > maxHistory) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        publishState(banner = "")
    }

    @Synchronized
    fun popForUndo(currentSnapshot: DatabaseSnapshot): DatabaseSnapshot? {
        if (undoStack.isEmpty()) return null
        val target = undoStack.removeLast()
        redoStack.addLast(currentSnapshot.copy(label = target.label))
        publishState(banner = "Undid: ${target.label}")
        return target
    }

    @Synchronized
    fun popForRedo(currentSnapshot: DatabaseSnapshot): DatabaseSnapshot? {
        if (redoStack.isEmpty()) return null
        val target = redoStack.removeLast()
        undoStack.addLast(currentSnapshot.copy(label = target.label))
        publishState(banner = "Redid: ${target.label}")
        return target
    }

    @Synchronized
    fun clearBanner() {
        _state.value = _state.value.copy(lastBannerMessage = "")
    }

    private fun publishState(banner: String) {
        _state.value = UndoRedoState(
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            undoLabel = undoStack.lastOrNull()?.label.orEmpty(),
            redoLabel = redoStack.lastOrNull()?.label.orEmpty(),
            lastBannerMessage = banner
        )
    }
}
