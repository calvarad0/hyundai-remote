package dev.calvarado.tvremote.protocol

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import java.util.UUID
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** The key and self-signed certificate the TV remembers after pairing. Losing it means pairing again. */
class ClientIdentity private constructor(private val keyStore: KeyStore) {
    internal val certificate = keyStore.getCertificate(ALIAS) as X509Certificate

    internal val keyManagers: Array<KeyManager>
        get() = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore, PASSWORD) }
            .keyManagers

    /** PKCS#12 bytes. They hold the private key: keep them in storage only this app can read. */
    fun toByteArray(): ByteArray = ByteArrayOutputStream().also { keyStore.store(it, PASSWORD) }.toByteArray()

    companion object {
        private const val ALIAS = "client"

        // PKCS#12 requires a password. The protection is where the file is stored, not this constant.
        private val PASSWORD = "tv-remote".toCharArray()

        fun load(data: ByteArray): ClientIdentity =
            ClientIdentity(KeyStore.getInstance("PKCS12").apply { load(data.inputStream(), PASSWORD) })

        fun generate(): ClientIdentity {
            val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            // The TV drops any paired certificate with the same subject, so each install needs its own.
            val name = X500Name("CN=tv-remote-${UUID.randomUUID()}")
            val now = System.currentTimeMillis()
            val day = 24L * 60 * 60 * 1000
            val builder = JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(now), Date(now - day), Date(now + 30 * 365 * day), name, keys.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(keys.private)
            val certificate = JcaX509CertificateConverter().getCertificate(builder.build(signer))
            return ClientIdentity(create(keys.private, certificate))
        }

        private fun create(key: PrivateKey, certificate: X509Certificate) =
            KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry(ALIAS, key, PASSWORD, arrayOf(certificate))
            }
    }
}
