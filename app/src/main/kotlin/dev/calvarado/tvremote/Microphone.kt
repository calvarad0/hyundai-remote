package dev.calvarado.tvremote

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.calvarado.tvremote.protocol.VoiceSession.Companion.SAMPLE_RATE

private const val BYTES_PER_SECOND = SAMPLE_RATE * 2
private const val MAX_SECONDS = 30

/** Records while [keep] says so, up to 30 s, and frees the microphone before returning. Blocks. */
@SuppressLint("MissingPermission") // The button asks for it before anything gets here.
fun recordVoice(keep: () -> Boolean, onAudio: (ByteArray) -> Unit) {
    val format = AudioFormat.ENCODING_PCM_16BIT
    val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, format)
    val recorder = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        format,
        maxOf(minimum, BYTES_PER_SECOND),
    )
    try {
        recorder.startRecording()
        val buffer = ByteArray(BYTES_PER_SECOND / 10)
        var total = 0
        while (keep() && total < MAX_SECONDS * BYTES_PER_SECOND) {
            val count = recorder.read(buffer, 0, buffer.size)
            check(count > 0) { "The microphone failed ($count)" }
            onAudio(buffer.copyOf(count))
            total += count
        }
    } finally {
        recorder.release()
    }
}
