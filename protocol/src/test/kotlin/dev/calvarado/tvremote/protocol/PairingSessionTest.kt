package dev.calvarado.tvremote.protocol

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingSessionTest {
    private val phone = ClientIdentity.generate()
    private val nonce = byteArrayOf(0x0A, 0xF1.toByte())

    private fun FakeTv.Peer.reply(field: Int) = send {
        int(1, 2)
        int(2, 200)
        message(field)
    }

    private fun FakeTv.Peer.refuse(status: Int) = send {
        int(1, 2)
        int(2, status)
    }

    private fun FakeTv.Peer.showCode() {
        val request = receive()
        assertEquals(2, request.int(1))
        assertEquals(200, request.int(2))
        assertEquals("atvremote", request.message(10).string(1))
        assertEquals("My phone", request.message(10).string(2))
        reply(11)
        val options = receive().message(20)
        assertEquals(3, options.message(1).int(1))
        assertEquals(6, options.message(1).int(2))
        assertEquals(1, options.int(3))
        reply(20)
        val configuration = receive().message(30)
        assertEquals(3, configuration.message(1).int(1))
        assertEquals(6, configuration.message(1).int(2))
        assertEquals(1, configuration.int(2))
        reply(31)
    }

    private fun codeOn(tv: FakeTv): String {
        val secret = pairingSecret(phone.certificate, tv.identity.certificate, nonce)
        return "%02X0AF1".format(secret[0])
    }

    @Test
    fun `the right code sends the secret and returns the TV fingerprint`() {
        lateinit var tv: FakeTv
        tv = FakeTv {
            showCode()
            assertArrayEquals(
                pairingSecret(this.phone, tv.identity.certificate, nonce),
                receive().message(40).bytes(1),
            )
            reply(41)
        }
        PairingSession.open("127.0.0.1", phone, tv.port).use {
            it.requestCode("My phone")
            assertEquals(tv.identity.certificate.fingerprint(), it.confirm(codeOn(tv).lowercase()))
        }
        tv.await()
    }

    @Test
    fun `a wrong code is caught without telling the TV`() {
        val tv = FakeTv {
            showCode()
            assertTrue(receivesNothingMore())
        }
        val right = codeOn(tv)
        val typo = (if (right[0] == '0') "1" else "0") + right.drop(1)
        PairingSession.open("127.0.0.1", phone, tv.port).use {
            it.requestCode("My phone")
            for (wrong in listOf(typo, "12345", "GGGGGG", "")) {
                assertThrows(WrongCodeException::class.java) { it.confirm(wrong) }
            }
        }
        tv.await()
    }

    @Test
    fun `a code rejected by the TV is a wrong code`() {
        val tv = FakeTv {
            showCode()
            receive()
            refuse(402)
        }
        PairingSession.open("127.0.0.1", phone, tv.port).use {
            it.requestCode("My phone")
            assertThrows(WrongCodeException::class.java) { it.confirm(codeOn(tv)) }
        }
        tv.await()
    }

    @Test
    fun `a TV that refuses to pair is an error`() {
        val tv = FakeTv {
            receive()
            refuse(400)
        }
        PairingSession.open("127.0.0.1", phone, tv.port).use {
            val error = assertThrows(IOException::class.java) { it.requestCode("My phone") }
            assertEquals("The TV refused to pair (status 400)", error.message)
        }
        tv.await()
    }

    @Test
    fun `an identity survives being saved, and each one has its own name`() {
        assertEquals(phone.certificate, ClientIdentity.load(phone.toByteArray()).certificate)
        assertNotEquals(
            phone.certificate.subjectX500Principal,
            ClientIdentity.generate().certificate.subjectX500Principal,
        )
    }
}
