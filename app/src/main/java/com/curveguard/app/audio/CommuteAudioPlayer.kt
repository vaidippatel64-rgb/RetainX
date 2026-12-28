package com.curveguard.app.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.curveguard.app.domain.RecapSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class CommutePlaybackState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentTitle: String = "",
    val currentSubject: String = "",
    val speechRate: Float = 1.0f,
    val statusMessage: String = ""
)

/**
 * Offline Android TextToSpeech briefing player for hands-free commute revision of Vault chapters.
 */
class CommuteAudioPlayer(private val context: Context) {
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var segments: List<RecapSegment> = emptyList()

    private val _state = MutableStateFlow(CommutePlaybackState())
    val state: StateFlow<CommutePlaybackState> = _state.asStateFlow()

    fun startBriefing(items: List<RecapSegment>) {
        if (items.isEmpty()) {
            _state.value = CommutePlaybackState(
                isActive = false,
                statusMessage = "Log at least one chapter in Vault to play a commute audio recap."
            )
            return
        }
        segments = items
        _state.value = CommutePlaybackState(
            isActive = true,
            isPlaying = true,
            currentIndex = 0,
            totalCount = items.size,
            currentTitle = items.first().title,
            currentSubject = items.first().subjectName,
            speechRate = _state.value.speechRate,
            statusMessage = "Starting Commute Audio Recap..."
        )
        ensureTtsAndSpeakCurrent()
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (!cur.isActive || segments.isEmpty()) return
        if (cur.isPlaying) {
            tts?.stop()
            _state.value = cur.copy(isPlaying = false, statusMessage = "Paused")
        } else {
            _state.value = cur.copy(isPlaying = true, statusMessage = "Playing")
            ensureTtsAndSpeakCurrent()
        }
    }

    fun next() {
        if (segments.isEmpty()) return
        val nextIdx = (_state.value.currentIndex + 1).coerceAtMost(segments.lastIndex)
        speakIndex(nextIdx)
    }

    fun previous() {
        if (segments.isEmpty()) return
        val prevIdx = (_state.value.currentIndex - 1).coerceAtLeast(0)
        speakIndex(prevIdx)
    }

    fun cycleSpeed() {
        val nextRate = when (_state.value.speechRate) {
            0.9f -> 1.0f
            1.0f -> 1.25f
            1.25f -> 1.5f
            else -> 0.9f
        }
        _state.value = _state.value.copy(speechRate = nextRate)
        tts?.setSpeechRate(nextRate)
        if (_state.value.isPlaying) {
            speakIndex(_state.value.currentIndex)
        }
    }

    fun stop() {
        tts?.stop()
        segments = emptyList()
        _state.value = CommutePlaybackState(speechRate = _state.value.speechRate)
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }

    private fun speakIndex(index: Int) {
        if (index !in segments.indices) {
            stop()
            return
        }
        val item = segments[index]
        _state.value = _state.value.copy(
            isActive = true,
            isPlaying = true,
            currentIndex = index,
            totalCount = segments.size,
            currentTitle = item.title,
            currentSubject = item.subjectName,
            statusMessage = "Speaking ${index + 1}/${segments.size}"
        )
        ensureTtsAndSpeakCurrent()
    }

    private fun ensureTtsAndSpeakCurrent() {
        val engine = tts
        if (engine != null && ttsReady) {
            speakCurrentUtterance(engine)
            return
        }
        if (engine == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                mainScope.launch {
                    if (status == TextToSpeech.SUCCESS) {
                        ttsReady = true
                        tts?.language = Locale.getDefault()
                        tts?.setSpeechRate(_state.value.speechRate)
                        installProgressListener()
                        if (_state.value.isActive && _state.value.isPlaying) {
                            tts?.let { speakCurrentUtterance(it) }
                        }
                    } else {
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            statusMessage = "Android Text-to-Speech unavailable on this device."
                        )
                    }
                }
            }
        }
    }

    private fun installProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                mainScope.launch {
                    val cur = _state.value
                    if (!cur.isActive || !cur.isPlaying) return@launch
                    val nextIdx = cur.currentIndex + 1
                    if (nextIdx < segments.size) {
                        speakIndex(nextIdx)
                    } else {
                        _state.value = cur.copy(
                            isPlaying = false,
                            statusMessage = "Commute recap finished."
                        )
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainScope.launch {
                    _state.value = _state.value.copy(isPlaying = false, statusMessage = "Speech playback error")
                }
            }
        })
    }

    private fun speakCurrentUtterance(engine: TextToSpeech) {
        val idx = _state.value.currentIndex
        val seg = segments.getOrNull(idx) ?: return
        engine.setSpeechRate(_state.value.speechRate)
        val params = Bundle()
        engine.speak(seg.spokenText, TextToSpeech.QUEUE_FLUSH, params, "cg_recap_$idx")
    }
}
