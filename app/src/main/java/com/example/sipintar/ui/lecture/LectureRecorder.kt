package com.example.sipintar.ui.lecture

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import kotlin.math.sqrt

/**
 * Process-wide recorder shared by [RecorderService] (which owns the microphone) and the
 * recording screen. Every call happens on the main thread.
 */
object LectureRecorder {
    enum class Status { Idle, Recording, Paused, Finished, Failed }

    data class State(
        val status: Status = Status.Idle,
        val topicId: String? = null,
        val elapsedMs: Long = 0,
        /** Recent loudness samples, 0..1, oldest first. */
        val levels: List<Float> = emptyList(),
        /** Bookmarked moments in whole seconds. */
        val marks: List<Int> = emptyList(),
        val file: File? = null,
        /** True when the 90 minute limit ended the recording. */
        val autoStopped: Boolean = false,
        val error: String? = null,
    ) {
        val durationSec: Int get() = (elapsedMs / 1000).toInt().coerceIn(1, MAX_SEC)
    }

    const val MAX_SEC = 90 * 60
    private const val MAX_MS = MAX_SEC * 1000L
    private const val LEVELS = 30
    private const val MAX_MARKS = 100

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var segmentStart = 0L
    private var accumulated = 0L

    fun dir(context: Context) = File(context.cacheDir, "lectures").apply { mkdirs() }

    /** Removes recordings left behind by a killed process; only safe while idle. */
    fun cleanStale(context: Context) {
        if (_state.value.status == Status.Idle) dir(context).listFiles()?.forEach { it.delete() }
    }

    internal fun begin(context: Context, topicId: String): Boolean {
        if (recorder != null) return true
        val file = File(dir(context), "kuliah-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(32_000)
            r.setMaxDuration(MAX_MS.toInt())
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) finish(auto = true)
            }
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            accumulated = 0
            segmentStart = SystemClock.elapsedRealtime()
            _state.value = State(Status.Recording, topicId = topicId, file = file)
            true
        } catch (e: Exception) {
            r.release()
            file.delete()
            _state.value = State(Status.Failed, topicId = topicId, error = "Mikrofon tidak bisa dipakai. Mungkin sedang dipakai aplikasi lain.")
            false
        }
    }

    private fun elapsed(): Long = accumulated + if (_state.value.status == Status.Recording) SystemClock.elapsedRealtime() - segmentStart else 0

    /** Called about ten times a second by the service while recording. */
    internal fun tick() {
        val r = recorder ?: return
        val s = _state.value
        if (s.status != Status.Recording) return
        val now = elapsed()
        if (now >= MAX_MS) {
            finish(auto = true)
            return
        }
        val amp = runCatching { r.maxAmplitude }.getOrDefault(0)
        val level = sqrt(amp / 32767f).coerceIn(0.08f, 1f)
        _state.value = s.copy(elapsedMs = now, levels = (s.levels + level).takeLast(LEVELS))
    }

    fun pause() {
        val r = recorder ?: return
        if (_state.value.status != Status.Recording) return
        runCatching { r.pause() }.onSuccess {
            accumulated += SystemClock.elapsedRealtime() - segmentStart
            _state.update { it.copy(status = Status.Paused, elapsedMs = accumulated) }
        }
    }

    fun resume() {
        val r = recorder ?: return
        if (_state.value.status != Status.Paused) return
        runCatching { r.resume() }.onSuccess {
            segmentStart = SystemClock.elapsedRealtime()
            _state.update { it.copy(status = Status.Recording) }
        }
    }

    fun mark() {
        val s = _state.value
        if (s.status != Status.Recording && s.status != Status.Paused) return
        val at = (elapsed() / 1000).toInt()
        if (s.marks.size >= MAX_MARKS || s.marks.lastOrNull() == at) return
        _state.value = s.copy(marks = s.marks + at)
    }

    /** Stops and finalizes the file; the screen then uploads it. */
    fun finish(auto: Boolean = false) {
        val r = recorder ?: return
        val s = _state.value
        val total = elapsed()
        recorder = null
        // stop() throws when no audio was captured yet; after the max duration it may already be stopped.
        val stopped = runCatching { r.stop() }.isSuccess
        r.release()
        val file = s.file
        _state.value = if ((stopped || auto) && file != null && file.length() > 0 && total >= 1000) {
            s.copy(status = Status.Finished, elapsedMs = total.coerceAtMost(MAX_MS), autoStopped = auto)
        } else {
            file?.delete()
            State(Status.Failed, topicId = s.topicId, error = "Rekaman terlalu pendek. Coba rekam lagi.")
        }
    }

    /** Drops the recording and its file, back to idle. */
    fun discard() {
        recorder?.let { r ->
            recorder = null
            runCatching { r.stop() }
            r.release()
        }
        _state.value.file?.delete()
        _state.value = State()
    }
}
