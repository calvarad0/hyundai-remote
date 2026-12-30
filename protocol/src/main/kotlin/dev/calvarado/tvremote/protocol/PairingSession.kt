package dev.calvarado.tvremote.protocol

import java.io.Closeable
import java.io.IOException
import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

/** The typed code is not the one on the TV. The TV is still waiting, so the user can correct it. */
class WrongCodeException : IOException("The code does not match the one on the TV")

/** Pairs this device with a TV. Blocking: call it off the main thread. */
class PairingSession private constructor(
    private val socket: SSLSocket,
    private val identity: ClientIdentity,
) : Closeable {

    private val server = socket.session.peerCertificates.first() as X509Certificate

    /** Makes the TV show its six-character code. */
    fun requestCode(clientName: String) {
        exchange(PAIRING_REQUEST_ACK) {
            message(PAIRING_REQUEST) {
                string(1, "atvremote")
                string(2, clientName)
            }
        }
        exchange(OPTIONS) {
            message(OPTIONS) {
                message(1) { hexadecimalCode() }
                int(3, ROLE_INPUT)
            }
        }
        exchange(CONFIGURATION_ACK) {
            message(CONFIGURATION) {
                message(1) { hexadecimalCode() }
                int(2, ROLE_INPUT)
            }
        }
    }

    /** Sends the [code] the user read on the TV and returns the fingerprint to pin for this TV. */
    fun confirm(code: String): String {
        if (!CODE.matches(code)) throw WrongCodeException()
        val typed = code.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val secret = pairingSecret(identity.certificate, server, typed.copyOfRange(1, 3))
        // The first byte of the code is a checksum of the secret, so a typo never reaches the TV.
        if (secret[0] != typed[0]) throw WrongCodeException()
        exchange(SECRET_ACK) { message(SECRET) { bytes(1, secret) } }
        return server.fingerprint()
    }

    override fun close() = socket.close()

    private fun exchange(expected: Int, payload: ProtoWriter.() -> Unit) {
        socket.outputStream.writeFrame(
            proto {
                int(1, 2)
                int(2, STATUS_OK)
                payload()
            },
        )
        val reply = socket.inputStream.readFrame()
        when (val status = reply.int(2)) {
            STATUS_OK -> if (expected !in reply) throw IOException("Unexpected answer from the TV while pairing")
            STATUS_BAD_SECRET -> throw WrongCodeException()
            else -> throw IOException("The TV refused to pair (status $status)")
        }
    }

    private fun ProtoWriter.hexadecimalCode() {
        int(1, 3)
        int(2, 6)
    }

    companion object {
        private val CODE = Regex("[0-9A-Fa-f]{6}")
        private const val STATUS_OK = 200
        private const val STATUS_BAD_SECRET = 402
        private const val ROLE_INPUT = 1
        private const val PAIRING_REQUEST = 10
        private const val PAIRING_REQUEST_ACK = 11
        private const val OPTIONS = 20
        private const val CONFIGURATION = 30
        private const val CONFIGURATION_ACK = 31
        private const val SECRET = 40
        private const val SECRET_ACK = 41
        private const val READ_TIMEOUT_MS = 10_000

        fun open(host: String, identity: ClientIdentity, port: Int = PAIRING_PORT) =
            PairingSession(openTls(host, port, identity, pinned = null, READ_TIMEOUT_MS), identity)
    }
}

/** SHA-256 over both RSA public keys, phone first, and the two random bytes in the code. */
internal fun pairingSecret(client: X509Certificate, server: X509Certificate, nonce: ByteArray): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    for (certificate in listOf(client, server)) {
        val key = certificate.publicKey as? RSAPublicKey ?: throw IOException("The TV does not use an RSA key")
        hash.update(key.modulus.unsignedBytes())
        hash.update(key.publicExponent.unsignedBytes())
    }
    return hash.digest(nonce)
}

private fun BigInteger.unsignedBytes(): ByteArray =
    toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
