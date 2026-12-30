package dev.calvarado.tvremote.protocol

import java.io.EOFException
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSessionTest {
    private val phone = ClientIdentity.generate()
    private val states = LinkedBlockingQueue<TvState>()

    private fun open(tv: FakeTv, pinned: String = tv.identity.certificate.fingerprint()) =
        RemoteSession.open("127.0.0.1", phone, pinned, tv.port)

    /** Runs [actions] against a TV that has finished the handshake and then follows [script]. */
    private fun session(
        script: FakeTv.Peer.() -> Unit,
        offered: Int = 1 or 2 or 4 or 32 or 64 or 512,
        actions: (RemoteSession) -> Unit,
    ) {
        val tv = FakeTv {
            send { message(1) { int(1, offered) } }
            receive()
            send { message(2) }
            receive()
            script()
        }
        open(tv).use { session ->
            thread { runCatching { session.run(states::put) } }
            assertTrue(nextState().ready)
            actions(session)
            tv.await()
        }
    }

    private fun nextState() = checkNotNull(states.poll(5, TimeUnit.SECONDS)) { "No state arrived" }

    @Test
    fun `the handshake only asks for features the TV offers`() {
        val tv = FakeTv {
            // Everything but app links, plus one (16) that this app does not use.
            send { message(1) { int(1, 1 or 2 or 4 or 8 or 16 or 32 or 64) } }
            assertEquals(1 or 2 or 4 or 8 or 32 or 64, receive().message(1).int(1))
            send { message(2) }
            assertEquals(1 or 2 or 4 or 8 or 32 or 64, receive().message(2).int(1))
        }
        open(tv).use { session ->
            assertThrows(EOFException::class.java) { session.run(states::put) }
        }
        tv.await()
        val state = nextState()
        assertTrue(state.ready)
        assertTrue(state.voice)
    }

    @Test
    fun `a TV without voice is not asked for it and reports it unavailable`() {
        val tv = FakeTv {
            send { message(1) { int(1, 1 or 2 or 4 or 32 or 64 or 512) } }
            assertEquals(1 or 2 or 4 or 32 or 64 or 512, receive().message(1).int(1))
            send { message(2) }
            receive()
        }
        open(tv).use { session ->
            assertThrows(EOFException::class.java) { session.run(states::put) }
        }
        tv.await()
        assertFalse(nextState().voice)
    }

    private val withVoice = 1 or 2 or 4 or 8 or 32 or 64 or 512

    private fun FakeTv.Peer.receiveVoiceKey() {
        val key = receive().message(10)
        assertEquals(84, key.int(1))
        assertEquals(3, key.int(2))
    }

    private fun FakeTv.Peer.startVoice(id: Int) = send { message(30) { int(1, id) } }

    @Test
    fun `voice audio travels raw after its format`() {
        val audio = ByteArray(3_200) { (it % 251 + 1).toByte() }
        val ignored = CountDownLatch(1)
        session({
            // Nobody asked for this one. The pong proves that it has been read.
            startVoice(99)
            send { message(8) { int(1, 1) } }
            receive()
            ignored.countDown()
            receiveVoiceKey()
            startVoice(5)
            val begin = receive().message(30)
            assertEquals(listOf(5, 16_000, 16, 2), listOf(1, 10, 11, 12).map(begin::int))
            assertArrayEquals(audio, receive().bytes(31))
            assertArrayEquals(audio.copyOf(40), receive().bytes(31))
            assertEquals(5, receive().message(32).int(1))
        }, withVoice) {
            assertTrue(ignored.await(5, TimeUnit.SECONDS))
            val voice = checkNotNull(it.startVoice())
            assertTrue(voice.send(audio))
            assertTrue(voice.send(audio.copyOf(40)))
            voice.end()
        }
    }

    @Test
    fun `nothing more is sent once the TV stops listening`() {
        val stopped = CountDownLatch(1)
        session({
            receiveVoiceKey()
            startVoice(5)
            receive()
            send { message(31) { int(1, 4) } }
            assertArrayEquals(ByteArray(2), receive().bytes(31))
            send { message(31) { int(1, 5) } }
            send { message(8) { int(1, 1) } }
            assertTrue(9 in receive())
            stopped.countDown()
            assertEquals(24, receive().message(10).int(1))
        }, withVoice) {
            val voice = checkNotNull(it.startVoice())
            assertTrue(voice.send(ByteArray(2)))
            assertTrue(stopped.await(5, TimeUnit.SECONDS))
            assertFalse(voice.send(ByteArray(2)))
            voice.end()
            it.sendKey(TvKey.VOLUME_UP, KeyAction.PRESS)
        }
    }

    @Test
    fun `a late answer to a voice attempt is not taken by the next one`() = session({
        receiveVoiceKey()
        receiveVoiceKey()
        startVoice(1)
        startVoice(2)
        assertEquals(2, receive().message(30).int(1))
    }, withVoice) {
        assertNull(it.startVoice())
        assertNotNull(it.startVoice())
    }

    @Test
    fun `voice works again after the TV never answered an attempt`() = session({
        receiveVoiceKey()
        receiveVoiceKey()
        startVoice(2)
        receiveVoiceKey()
        startVoice(3)
        assertEquals(3, receive().message(30).int(1))
    }, withVoice) {
        assertNull(it.startVoice())
        // Its answer is indistinguishable from a late one, so it is given up too.
        assertNull(it.startVoice())
        assertNotNull(it.startVoice())
    }

    @Test
    fun `waiting for voice ends when the connection closes`() = session({ receiveVoiceKey() }, withVoice) {
        val start = System.nanoTime()
        assertNull(it.startVoice())
        assertTrue(System.nanoTime() - start < TimeUnit.MILLISECONDS.toNanos(1_500))
    }

    @Test
    fun `closing the session ends the wait for voice`() = session({
        receiveVoiceKey()
        assertTrue(receivesNothingMore())
    }, withVoice) { session ->
        thread {
            Thread.sleep(200)
            session.close()
        }
        val start = System.nanoTime()
        assertNull(session.startVoice())
        assertTrue(System.nanoTime() - start < TimeUnit.MILLISECONDS.toNanos(1_500))
    }

    @Test
    fun `pings are echoed`() = session({
        send { message(8) { int(1, 300) } }
        assertEquals(300, receive().message(9).int(1))
    }) {}

    @Test
    fun `a button travels with its Android code and action`() = session({
        for (action in listOf(1, 2, 3)) {
            val button = receive().message(10)
            assertEquals(24, button.int(1))
            assertEquals(action, button.int(2))
        }
    }) {
        it.sendKey(TvKey.VOLUME_UP, KeyAction.DOWN)
        it.sendKey(TvKey.VOLUME_UP, KeyAction.UP)
        it.sendKey(TvKey.VOLUME_UP, KeyAction.PRESS)
    }

    @Test
    fun `an app opens through its own link and nothing else`() = session({
        val link = receive().message(90)
        assertEquals("netflix://", link.string(1))
        assertFalse(2 in link)
        assertFalse(3 in link)
    }) {
        it.openLink("netflix://")
    }

    @Test
    fun `power and volume are reported`() = session({
        send { message(40) { int(1, 0) } }
        send {
            message(50) {
                int(6, 100)
                int(7, 12)
                int(8, 1)
            }
        }
    }) {
        assertFalse(nextState().on)
        assertEquals(TvState(ready = true, on = false, volume = 12, maxVolume = 100, muted = true), nextState())
    }

    @Test
    fun `text replaces what the focused field has`() = session({
        send {
            message(20) {
                message(1) {
                    int(1, 7)
                    int(2, 1)
                }
                message(2) { int(1, 3) }
            }
        }
        send {
            message(22) {
                message(2) {
                    int(1, 4)
                    string(2, "abc")
                }
            }
        }
        val edit = receive().message(21)
        assertEquals(7, edit.int(1))
        assertEquals(4, edit.int(2))
        val replace = edit.message(3).message(2)
        assertEquals(0, replace.int(1))
        assertEquals(3, replace.int(2))
        assertEquals("película ñ", replace.string(3))
        // The app in front has no text field now.
        send { message(20) { message(1) { string(12, "com.example") } } }
    }) {
        assertEquals("", nextState().textField?.text)
        assertEquals("abc", nextState().textField?.text)
        it.replaceText("película ñ")
        assertNull(nextState().textField)
    }

    @Test
    fun `text is typed blindly when the TV reports no field`() = session({
        val edit = receive().message(21)
        assertEquals(0, edit.int(1))
        assertEquals(0, edit.int(2))
        val replace = edit.message(3).message(2)
        assertEquals(0, replace.int(1))
        assertEquals(0, replace.int(2))
        assertEquals("abc", replace.string(3))
    }) {
        it.replaceText("abc")
    }

    @Test
    fun `an error from the TV ends the session with its code`() {
        val tv = FakeTv { send { message(3) { int(1, 7) } } }
        open(tv).use { session ->
            val error = assertThrows(TvErrorException::class.java) { session.run {} }
            assertEquals(TvErrorException.INVALID_ARGUMENT, error.code)
        }
    }

    @Test
    fun `a TV that does not know this phone ends the session before it is ready`() {
        val tv = FakeTv(accepts = { false }) { receive() }
        // With TLS 1.3 the TV may close before its rejection is read, so this can also look like a lost connection.
        assertThrows(IOException::class.java) { open(tv).use { it.run(states::put) } }
        assertTrue(states.isEmpty())
        val rejection = assertThrows(ExecutionException::class.java) { tv.await() }
        assertTrue(rejection.cause is SSLHandshakeException)
    }

    @Test
    fun `a connection dropped while it opens is not a lost pairing`() {
        ServerSocket(0).use { server ->
            thread { server.accept().close() }
            val error = assertThrows(IOException::class.java) {
                RemoteSession.open("127.0.0.1", phone, "00", server.localPort)
            }
            assertFalse(error is NotPairedException)
        }
    }

    @Test
    fun `another TV at the same address is not trusted`() {
        val tv = FakeTv { receive() }
        assertThrows(NotPairedException::class.java) { open(tv, pinned = "00").use { it.run {} } }
    }
}
