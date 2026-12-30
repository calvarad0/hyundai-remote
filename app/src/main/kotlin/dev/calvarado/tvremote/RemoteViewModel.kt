package dev.calvarado.tvremote

import android.app.Application
import android.hardware.ConsumerIrManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.calvarado.tvremote.protocol.KeyAction
import dev.calvarado.tvremote.protocol.NotPairedException
import dev.calvarado.tvremote.protocol.PairingSession
import dev.calvarado.tvremote.protocol.RemoteSession
import dev.calvarado.tvremote.protocol.TvErrorException
import dev.calvarado.tvremote.protocol.TvKey
import dev.calvarado.tvremote.protocol.TvState
import dev.calvarado.tvremote.protocol.WrongCodeException
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val RETRY_MS = 5_000L

enum class Connection { CONNECTING, OPEN, LOST, UNPAIRED }

enum class PairingStep { WAITING, CODE, WRONG_CODE }

data class Pairing(val tv: FoundTv, val step: PairingStep)

data class UiState(
    val paired: PairedTv? = null,
    val found: List<FoundTv> = emptyList(),
    val pairing: Pairing? = null,
    val pairingFailed: FoundTv? = null,
    val connection: Connection = Connection.CONNECTING,
    val tv: TvState = TvState(),
    val hasInfrared: Boolean = false,
    val infrared: Boolean = false,
    val appFailed: Boolean = false,
    val apps: List<TvApp> = emptyList(),
    val listening: Boolean = false,
    val voiceFailed: Boolean = false,
) {
    val canPress get() = infrared || online
    val online get() = !infrared && connection == Connection.OPEN && tv.ready
}

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
    private val store = PairedTvStore(application)
    private val appStore = AppStore(application)
    private val discovery = TvDiscovery(application)
    private val emitter: ConsumerIrManager? =
        application.getSystemService(ConsumerIrManager::class.java)?.takeIf { it.hasIrEmitter() }

    private val state =
        MutableStateFlow(UiState(paired = store.tv, hasInfrared = emitter != null, apps = appStore.apps))
    val uiState: StateFlow<UiState> = state.asStateFlow()

    /** One command at a time, so that they reach the TV in the order they were pressed. */
    private val commands = Dispatchers.IO.limitedParallelism(1)

    @Volatile
    private var session: RemoteSession? = null
    private var sessionJob: Job? = null
    private var searchJob: Job? = null
    private var retryJob: Job? = null
    private var visible = false

    /** Outlives the screen, so that closing the app also closes its connections. */
    private val closing = CoroutineScope(Dispatchers.IO)

    @Volatile
    private var pairingSession: PairingSession? = null
    private var pairingJob: Job? = null

    /** True while the current recording must go on. Only assigned on the main thread. */
    private var talking: AtomicBoolean? = null

    /** The TV takes one voice search at a time. */
    private val voiceTurn = Mutex()

    /** The TV replaces its own keyboard while a phone is connected, so the app connects only while it is visible. */
    fun onVisible() {
        visible = true
        if (state.value.infrared) return
        if (state.value.paired != null) connect() else search()
    }

    fun onHidden() {
        visible = false
        pause()
    }

    private fun pause() {
        disconnect()
        searchJob?.cancel()
    }

    // Pairing

    private fun search() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            discovery.search().collect { tv ->
                state.update { it.copy(found = it.found.filter { known -> known.name != tv.name } + tv) }
                val paired = state.value.paired ?: return@collect
                // The router gave the paired TV another address. Its certificate still proves it is the same one.
                if (paired.name == tv.name && paired.host != tv.host && state.value.connection == Connection.LOST) {
                    val moved = paired.copy(host = tv.host)
                    store.tv = moved
                    state.update { it.copy(paired = moved) }
                    connect()
                }
            }
        }
    }

    /** Connects to a TV this phone already paired with, or pairs with a new one. */
    fun choose(tv: FoundTv) {
        val known = store.known(tv) ?: return pair(tv)
        store.tv = known
        state.update { it.copy(paired = known, pairingFailed = null) }
        connect()
    }

    private fun pair(tv: FoundTv) {
        cancelPairing()
        state.update { it.copy(pairing = Pairing(tv, PairingStep.WAITING), pairingFailed = null) }
        pairingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val opened = PairingSession.open(tv.host, store.identity)
                try {
                    withContext(Dispatchers.Main) { pairingSession = opened }
                } catch (e: CancellationException) {
                    opened.close()
                    throw e
                }
                opened.requestCode(android.os.Build.MODEL)
                setPairingStep(PairingStep.CODE)
            } catch (e: IOException) {
                if (isActive) pairingFailed(tv)
            }
        }
    }

    fun confirmCode(code: String) {
        val pairing = state.value.pairing ?: return
        val current = pairingSession ?: return
        setPairingStep(PairingStep.WAITING)
        pairingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val paired = PairedTv(pairing.tv.name, pairing.tv.host, current.confirm(code))
                current.close()
                withContext(Dispatchers.Main) {
                    store.tv = paired
                    state.update { it.copy(paired = paired, pairing = null) }
                    if (visible) connect()
                }
            } catch (e: WrongCodeException) {
                if (isActive) setPairingStep(PairingStep.WRONG_CODE)
            } catch (e: IOException) {
                if (isActive) pairingFailed(pairing.tv)
            }
        }
    }

    fun cancelPairing() {
        pairingJob?.cancel()
        val current = pairingSession
        pairingSession = null
        closeLater(current)
        state.update { it.copy(pairing = null) }
    }

    private fun setPairingStep(step: PairingStep) =
        state.update { it.copy(pairing = it.pairing?.copy(step = step)) }

    private fun pairingFailed(tv: FoundTv) {
        pairingSession?.close()
        pairingSession = null
        state.update { it.copy(pairing = null, pairingFailed = tv) }
    }

    fun changeTv() {
        state.value.paired?.let(store::remember)
        leaveTv()
    }

    /** For a TV that no longer accepts this phone: choosing it again asks for a new code. */
    fun forgetTv() {
        state.value.paired?.let(store::forget)
        leaveTv()
    }

    private fun leaveTv() {
        disconnect()
        store.tv = null
        state.update { it.copy(paired = null, found = emptyList(), infrared = false) }
        search()
    }

    // Remote

    fun connect() {
        state.update { it.copy(connection = Connection.CONNECTING, tv = TvState()) }
        openSession()
    }

    private fun openSession() {
        disconnect()
        val tv = state.value.paired ?: return
        sessionJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                RemoteSession.open(tv.host, store.identity, tv.fingerprint).use { opened ->
                    // On the main thread, like disconnect(), so that a cancelled connection never replaces a newer one.
                    withContext(Dispatchers.Main) { session = opened }
                    opened.run { tvState ->
                        launch(Dispatchers.Main) {
                            // Only now has the TV accepted this phone: it may reject it after the connection opens.
                            state.update {
                                it.copy(connection = if (tvState.ready) Connection.OPEN else it.connection, tv = tvState)
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                if (isActive) launch(Dispatchers.Main) { onSessionEnded(e) }
            }
        }
    }

    private fun onSessionEnded(error: IOException) {
        stopTalking()
        val wasLost = state.value.connection == Connection.LOST
        when {
            error is NotPairedException -> {
                state.update { it.copy(connection = Connection.UNPAIRED) }
                retryLater()
            }
            error is TvErrorException && error.code == TvErrorException.INVALID_ARGUMENT -> {
                state.update { it.copy(appFailed = true) }
                connect()
            }
            else -> {
                state.update { it.copy(connection = Connection.LOST) }
                if (!wasLost) search()
                retryLater()
            }
        }
    }

    /** Keeps trying while the app is visible, without a word, so that the buttons on the screen stay still. */
    private fun retryLater() {
        retryJob = viewModelScope.launch {
            delay(RETRY_MS)
            openSession()
        }
    }

    private fun disconnect() {
        stopTalking()
        retryJob?.cancel()
        sessionJob?.cancel()
        val current = session
        session = null
        closeLater(current)
    }

    private fun closeLater(connection: Closeable?) {
        closing.launch { runCatching { connection?.close() } }
    }

    fun setInfrared(enabled: Boolean) {
        state.update { it.copy(infrared = enabled) }
        if (enabled) pause() else onVisible()
    }

    fun press(key: TvKey, action: KeyAction) {
        if (state.value.infrared) {
            if (action == KeyAction.UP) return
            viewModelScope.launch(commands) { emitter?.transmit(TvKey.INFRARED_CARRIER_HZ, key.infraredPattern()) }
        } else {
            send { sendKey(key, action) }
        }
    }

    fun openApp(link: String) = send { openLink(link) }

    fun showApp(app: TvApp, shown: Boolean) {
        val apps = state.value.apps
        val changed = if (!shown) apps - app else if (app in apps) apps else apps + app
        appStore.apps = changed
        state.update { it.copy(apps = changed) }
    }

    fun addApp(name: String, link: String) = showApp(TvApp(name.trim(), appLink(link)), true)

    // Voice

    fun startTalking() {
        val current = session ?: return
        if (talking != null) return
        val held = AtomicBoolean(true)
        talking = held
        state.update { it.copy(listening = true) }
        viewModelScope.launch {
            val started = try {
                withContext(Dispatchers.IO) { talk(current, held) }
            } catch (_: IOException) {
                false
            } catch (_: IllegalStateException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
            // A newer recording or connection owns the state by now.
            if (talking === held) stopTalking()
            if (!started && session === current) state.update { it.copy(voiceFailed = true) }
        }
    }

    fun stopTalking() {
        talking?.set(false)
        talking = null
        state.update { it.copy(listening = false) }
    }

    fun voiceFailureShown() = state.update { it.copy(voiceFailed = false) }

    /** Records from the start, while the TV opens its voice search, and sends it all once it has. */
    private suspend fun talk(tv: RemoteSession, held: AtomicBoolean): Boolean = coroutineScope {
        val audio = Channel<ByteArray>(Channel.UNLIMITED)
        launch {
            try {
                recordVoice(held::get) { audio.trySend(it) }
            } finally {
                audio.close()
            }
        }
        try {
            voiceTurn.withLock {
                val voice = tv.startVoice() ?: return@withLock false
                try {
                    for (piece in audio) if (!voice.send(piece)) break
                } finally {
                    voice.end()
                }
                true
            }
        } finally {
            held.set(false)
        }
    }

    override fun onCleared() {
        disconnect()
        cancelPairing()
    }

    fun sendText(text: String) = send { replaceText(text) }

    fun appFailureShown() = state.update { it.copy(appFailed = false) }

    private fun send(command: RemoteSession.() -> Unit) {
        val current = session ?: return
        viewModelScope.launch(commands) {
            // A failed write also ends the reading side, which is where the lost connection is reported.
            try {
                current.command()
            } catch (_: IOException) {
                current.close()
            }
        }
    }
}
