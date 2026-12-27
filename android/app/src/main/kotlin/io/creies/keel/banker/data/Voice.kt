package io.creies.keel.banker.data

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** `0:07` */
fun clock(seconds: Int) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** Records the microphone in the format Keel hears. It lets go of it however it ends. */
class Voice(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    /** Before the last pause, and since when it goes on. */
    private var before = 0L
    private var since: Long? = null

    var isRecording by mutableStateOf(false)
        private set
    var seconds by mutableIntStateOf(0)
        private set

    fun start(into: File): Boolean {
        val r = MediaRecorder(context)
        val started = runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.OGG)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            r.setAudioSamplingRate(48_000)
            r.setAudioEncodingBitRate(32_000)
            r.setOutputFile(into)
            r.prepare()
            r.start()
        }.isSuccess
        if (!started) {
            r.release()
            into.delete()
            return false
        }
        recorder = r
        file = into
        before = 0
        since = SystemClock.elapsedRealtime()
        seconds = 0
        isRecording = true
        return true
    }

    fun tick() {
        seconds = ((before + (since?.let { SystemClock.elapsedRealtime() - it } ?: 0)) / 1000).toInt()
    }

    /** Android does not let an app listen while it is not on the screen: it waits. */
    fun pause() {
        val from = since ?: return
        if (runCatching { recorder?.pause() }.isFailure) return
        before += SystemClock.elapsedRealtime() - from
        since = null
    }

    fun resume() {
        if (!isRecording || since != null) return
        if (runCatching { recorder?.resume() }.isSuccess) since = SystemClock.elapsedRealtime()
    }

    /** Answers the recording, if it is to be kept and there is one. */
    fun stop(keep: Boolean): File? {
        val r = recorder ?: return null
        tick()
        // It fails if nothing was recorded.
        val ended = runCatching { r.stop() }.isSuccess
        r.release()
        recorder = null
        since = null
        isRecording = false
        val recorded = file
        file = null
        if (keep && ended) return recorded
        recorded?.delete()
        return null
    }

    companion object {
        const val LONGEST = 5 * 60
    }
}
