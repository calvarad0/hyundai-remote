package dev.calvarado.tvremote.protocol

import java.io.Closeable
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** A TV on a local TLS port that serves one connection with [script]. */
internal class FakeTv(
    accepts: (X509Certificate) -> Boolean = { true },
    private val script: Peer.() -> Unit,
) : Closeable {
    val identity = ClientIdentity.generate()
    private val server: SSLServerSocket
    private val result = CompletableFuture<Unit>()

    init {
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                if (!accepts(chain.first())) throw CertificateException("Unknown phone")
            }

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit

            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        val context = SSLContext.getInstance("TLS").apply { init(identity.keyManagers, arrayOf(trust), null) }
        server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.needClientAuth = true
        Thread {
            try {
                (server.accept() as SSLSocket).use {
                    it.soTimeout = 5_000
                    Peer(it).script()
                }
                result.complete(Unit)
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }.start()
    }

    val port get() = server.localPort

    /** Fails when an assertion in the script failed. */
    fun await() {
        result.get(10, TimeUnit.SECONDS)
    }

    override fun close() = server.close()

    class Peer(private val socket: SSLSocket) {
        val phone get() = socket.session.peerCertificates.first() as X509Certificate

        fun send(build: ProtoWriter.() -> Unit) = socket.outputStream.writeFrame(proto(build))

        fun receive(): ProtoMessage = socket.inputStream.readFrame()

        fun receivesNothingMore(): Boolean = socket.inputStream.read() == -1
    }
}
