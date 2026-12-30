package dev.calvarado.tvremote.protocol

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/** The text field that has the focus on the TV. */
data class TvTextField(internal val id: Int, internal val counter: Int, val text: String)

data class TvState(
    val ready: Boolean = false,
    val on: Boolean = true,
    val volume: Int = 0,
    val maxVolume: Int = 0,
    val muted: Boolean = false,
    val textField: TvTextField? = null,
    val voice: Boolean = false,
)

/** A started voice search, which takes 16-bit little-endian mono PCM at [SAMPLE_RATE]. Never use it on the main thread. */
class VoiceSession internal constructor(private val session: RemoteSession, internal val id: Int) {
    /** The TV closes the search by itself when it has heard enough. */
    @Volatile
    internal var ended = false

    /** Sends whole samples, about 100 ms at a time. Returns false when the TV no longer listens. */
    fun send(pcm: ByteArray): Boolean {
        if (!ended) session.sendVoiceAudio(pcm)
        return !ended
    }

    fun end() {
        if (!ended) session.endVoice(id)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}

enum class KeyAction(internal val code: Int) { DOWN(1), UP(2), PRESS(3) }

/** The TV rejected a command. It closes the connection right after. */
class TvErrorException(val code: Int) : IOException("The TV rejected a command (error $code)") {
    companion object {
        /** What the TV answers when it cannot open an app link. */
        const val INVALID_ARGUMENT = 7
    }
}

/**
 * Controls a paired TV. [run] blocks reading until the connection ends; the other functions can be called from
 * another thread meanwhile, but never from the main one because they write to the network.
 */
class RemoteSession private constructor(private val socket: SSLSocket) : Closeable {
    private var configured = false

    @Volatile
    private var state = TvState()

    private val voiceLock = Any()
    @Volatile
    private var currentVoice: VoiceSession? = null
    private var voiceAnswer: CompletableFuture<Int>? = null
    private var lateVoiceAnswers = 0
    private var skippedVoiceAnswer = false
    private var closed = false

    /** Answers the TV and reports its state until the connection ends, which is always by an exception. */
    fun run(onState: (TvState) -> Unit): Nothing = try {
        read(onState)
    } finally {
        stopWaitingForVoice()
    }

    private fun read(onState: (TvState) -> Unit): Nothing {
        while (true) {
            val message = try {
                socket.inputStream.readFrame()
            } catch (e: SSLException) {
                // With TLS 1.3 a rejected certificate only shows up on the first read.
                throw if (configured) e else rejection(e)
            }
            val before = state
            handle(message)
            if (state != before) onState(state)
        }
    }

    fun sendKey(key: TvKey, action: KeyAction) = send {
        message(KEY_INJECT) {
            int(1, key.code)
            int(2, action.code)
        }
    }

    /**
     * Opens the app that handles [link] on the TV. It must be a link of the app itself: opening apps by package name
     * goes through the Play Store, which stopped doing it in version 52.6
     * (https://github.com/home-assistant/core/issues/179685).
     */
    fun openLink(link: String) = send {
        message(APP_LINK) { string(1, link) }
    }

    /**
     * Replaces the content of the focused text field. Some TVs do not report which field that is: then this uses
     * field 0, which makes the TV type the text wherever the cursor is.
     */
    fun replaceText(text: String) {
        val field = state.textField ?: TvTextField(id = 0, counter = 0, text = "")
        send {
            message(IME_BATCH_EDIT) {
                int(1, field.id)
                int(2, field.counter)
                message(3) {
                    message(2) {
                        int(1, 0)
                        int(2, field.text.length)
                        string(3, text)
                    }
                }
            }
        }
    }

    /**
     * Opens the voice search of a TV whose state says it has [TvState.voice]. Blocks until the TV answers, and
     * returns null when it does not or the connection ends. [run] must be reading on another thread.
     */
    fun startVoice(): VoiceSession? {
        val answer = CompletableFuture<Int>()
        synchronized(voiceLock) {
            if (closed) return null
            voiceAnswer = answer
            skippedVoiceAnswer = false
        }
        send {
            message(KEY_INJECT) {
                int(1, KEY_SEARCH)
                int(2, KeyAction.PRESS.code)
            }
        }
        try {
            answer.get(VOICE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
        } catch (_: ExecutionException) {
            return null
        }
        val id = synchronized(voiceLock) {
            voiceAnswer = null
            if (!answer.isDone) {
                // Its answer may still arrive, and must not pass for the next one's. Having skipped one and got
                // nothing else means that an earlier attempt was never answered: start counting again.
                lateVoiceAnswers = if (skippedVoiceAnswer) 0 else lateVoiceAnswers + 1
                return null
            }
            if (answer.isCompletedExceptionally) return null
            answer.getNow(0)
        }
        val voice = VoiceSession(this, id)
        currentVoice = voice
        send {
            message(VOICE_BEGIN) {
                int(1, id)
                int(10, VoiceSession.SAMPLE_RATE)
                int(11, CHANNEL_IN_MONO)
                int(12, ENCODING_PCM_16BIT)
            }
        }
        return voice
    }

    /** The audio goes as it is: wrapped in a message, the TV would take the wrapping for sound. */
    internal fun sendVoiceAudio(samples: ByteArray) = send { bytes(VOICE_PAYLOAD, samples) }

    internal fun endVoice(id: Int) = send { message(VOICE_END) { int(1, id) } }

    override fun close() {
        stopWaitingForVoice()
        socket.close()
    }

    private fun stopWaitingForVoice() = synchronized(voiceLock) {
        closed = true
        voiceAnswer?.completeExceptionally(IOException("The connection was closed"))
    }

    private fun voiceStarted(id: Int) = synchronized(voiceLock) {
        if (lateVoiceAnswers > 0) {
            lateVoiceAnswers--
            skippedVoiceAnswer = true
        } else {
            voiceAnswer?.complete(id)
        }
    }

    private fun handle(message: ProtoMessage) {
        when {
            CONFIGURE in message -> {
                configured = true
                // Asking for a feature the TV did not offer makes it disconnect.
                features = message.message(CONFIGURE).int(1) and WANTED_FEATURES
                send {
                    message(CONFIGURE) {
                        int(1, features)
                        message(2) {
                            string(1, "Hyundai Remote")
                            string(2, "Hyundai Remote")
                            int(3, 1)
                            string(4, "1")
                            string(5, "dev.calvarado.tvremote")
                            string(6, "1.0")
                        }
                    }
                }
            }
            SET_ACTIVE in message -> {
                send { message(SET_ACTIVE) { int(1, features) } }
                state = state.copy(ready = true, voice = features and VOICE != 0)
            }
            ERROR in message -> throw TvErrorException(message.message(ERROR).int(1))
            PING_REQUEST in message -> {
                val value = message.message(PING_REQUEST).int(1)
                send { message(PING_RESPONSE) { int(1, value) } }
            }
            VOICE_BEGIN in message -> voiceStarted(message.message(VOICE_BEGIN).int(1))
            // From the TV, this field is not audio but the id of the search it has closed.
            VOICE_PAYLOAD in message -> {
                val id = message.message(VOICE_PAYLOAD).int(1)
                currentVoice?.takeIf { it.id == id }?.ended = true
            }
            IME_FIELD in message -> {
                val field = message.message(IME_FIELD)
                val editor = field.message(1)
                val editable = editor.int(2) != 0
                state = state.copy(textField = if (editable) textField(editor.int(1), field.message(2)) else null)
            }
            IME_TEXT in message -> state.textField?.let {
                state = state.copy(textField = textField(it.id, message.message(IME_TEXT).message(2)))
            }
            POWER in message -> state = state.copy(on = message.message(POWER).bool(1))
            VOLUME in message -> {
                val volume = message.message(VOLUME)
                state = state.copy(volume = volume.int(7), maxVolume = volume.int(6), muted = volume.bool(8))
            }
        }
    }

    private fun textField(id: Int, status: ProtoMessage) = TvTextField(id, status.int(1), status.string(2))

    private var features = 0

    @Synchronized
    private fun send(build: ProtoWriter.() -> Unit) = socket.outputStream.writeFrame(proto(build))

    companion object {
        private const val VOICE = 8

        // Ping, keys, text input, voice, power state, volume and app links.
        private const val WANTED_FEATURES = 1 or 2 or 4 or VOICE or 32 or 64 or 512
        private const val KEY_SEARCH = 84

        // Values of Android's AudioFormat.
        private const val CHANNEL_IN_MONO = 16
        private const val ENCODING_PCM_16BIT = 2
        private const val VOICE_TIMEOUT_MS = 2_000L
        private const val CONFIGURE = 1
        private const val SET_ACTIVE = 2
        private const val ERROR = 3
        private const val PING_REQUEST = 8
        private const val PING_RESPONSE = 9
        private const val KEY_INJECT = 10
        private const val IME_FIELD = 20
        private const val IME_BATCH_EDIT = 21
        private const val IME_TEXT = 22
        private const val VOICE_BEGIN = 30
        private const val VOICE_PAYLOAD = 31
        private const val VOICE_END = 32
        private const val POWER = 40
        private const val VOLUME = 50
        private const val APP_LINK = 90

        // The TV pings every 5 s, so a silence this long means it is gone.
        private const val READ_TIMEOUT_MS = 16_000

        fun open(host: String, identity: ClientIdentity, pinned: String, port: Int = REMOTE_PORT): RemoteSession =
            try {
                RemoteSession(openTls(host, port, identity, pinned, READ_TIMEOUT_MS))
            } catch (e: SSLException) {
                throw rejection(e)
            }

        /** A connection that drops while it opens is also an [SSLException], and says nothing about the pairing. */
        private fun rejection(error: SSLException): IOException {
            val dropped = generateSequence<Throwable>(error) { it.cause }.any { it is EOFException || it is SocketException }
            return if (dropped) error else NotPairedException(error)
        }
    }
}
