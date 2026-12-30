package dev.calvarado.tvremote.protocol

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

const val PAIRING_PORT = 6467
const val REMOTE_PORT = 6466

private const val CONNECT_TIMEOUT_MS = 5_000

/** The TV does not accept this phone, or it is not the TV that was paired. Pairing again fixes both. */
class NotPairedException(cause: Throwable) : IOException("The TV does not recognise this device", cause)

internal fun X509Certificate.fingerprint(): String =
    MessageDigest.getInstance("SHA-256").digest(encoded).joinToString("") { "%02x".format(it) }

/**
 * Opens a TLS connection. TVs use self-signed certificates, so there is no authority to ask: the certificate is
 * proven by the pairing code, and [pinned] is its fingerprint from then on. It is null only while pairing.
 */
internal fun openTls(host: String, port: Int, identity: ClientIdentity, pinned: String?, readTimeoutMs: Int): SSLSocket {
    val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException("Not a server")

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (pinned != null && chain.first().fingerprint() != pinned) {
                throw CertificateException("The certificate is not the one of the paired TV")
            }
        }

        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }
    val context = SSLContext.getInstance("TLS").apply { init(identity.keyManagers, arrayOf(trust), null) }
    val plain = Socket()
    try {
        plain.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        plain.soTimeout = readTimeoutMs
        plain.tcpNoDelay = true
        val socket = context.socketFactory.createSocket(plain, host, port, true) as SSLSocket
        socket.startHandshake()
        return socket
    } catch (e: Exception) {
        plain.close()
        throw e
    }
}
