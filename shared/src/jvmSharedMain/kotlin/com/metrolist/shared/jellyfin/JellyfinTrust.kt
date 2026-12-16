package com.metrolist.shared.jellyfin

import com.metrolist.shared.network.platformTrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.internal.tls.OkHostnameVerifier
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Accepts the pinned Jellyfin certificate ([JellyfinCertificatePin]) when the platform rejects it. Every other decision
 * stays with the platform trust manager, which on Android also applies the network security config and user CAs.
 */
object JellyfinTrust {
    // Upstream's platform store (Windows roots on desktop) when there is one, else the JDK or Android default.
    private val baseTrustManager: X509TrustManager by lazy {
        platformTrustManager() ?: TrustManagerFactory
            .getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()
    }

    val trustManager: X509TrustManager by lazy { PinnedTrustManager(baseTrustManager) }

    val sslSocketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }.socketFactory
    }

    /** Wraps [platform] so the pinned certificate is accepted for its host even when its names don't match. */
    fun pinnedHostnameVerifier(platform: HostnameVerifier): HostnameVerifier =
        HostnameVerifier { host, session -> platform.verify(host, session) || session.isPinned(host) }

    /** Applies the pin to clients built from [OkHttpClient.Builder]. */
    fun OkHttpClient.Builder.trustingPinnedJellyfinCertificate(): OkHttpClient.Builder =
        sslSocketFactory(sslSocketFactory, trustManager).hostnameVerifier(pinnedHostnameVerifier(OkHostnameVerifier))

    /** Applies the pin to [HttpsURLConnection], which Media3's default HTTP data source uses. Call once at startup. */
    fun installForUrlConnections() {
        val platformVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        HttpsURLConnection.setDefaultSSLSocketFactory(sslSocketFactory)
        HttpsURLConnection.setDefaultHostnameVerifier(pinnedHostnameVerifier(platformVerifier))
    }

    private fun SSLSession.isPinned(host: String): Boolean =
        (runCatching { peerCertificates.firstOrNull() }.getOrNull() as? X509Certificate)
            ?.let { JellyfinCertificatePin.matches(host, it.sha256()) } == true
}

private class PinnedTrustManager(
    private val platform: X509TrustManager,
) : X509ExtendedTrustManager() {
    private val extended = platform as? X509ExtendedTrustManager

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
    ) = checkOrPinned(chain, host = null) { platform.checkServerTrusted(chain, authType) }

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = checkOrPinned(chain, (socket as? SSLSocket)?.handshakeSession?.peerHost) {
        extended?.checkServerTrusted(chain, authType, socket) ?: platform.checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = checkOrPinned(chain, engine?.peerHost) {
        extended?.checkServerTrusted(chain, authType, engine) ?: platform.checkServerTrusted(chain, authType)
    }

    override fun checkClientTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
    ) = platform.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
        socket: Socket?,
    ) = extended?.checkClientTrusted(chain, authType, socket) ?: platform.checkClientTrusted(chain, authType)

    override fun checkClientTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
        engine: SSLEngine?,
    ) = extended?.checkClientTrusted(chain, authType, engine) ?: platform.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = platform.acceptedIssuers

    private inline fun checkOrPinned(
        chain: Array<out X509Certificate>,
        host: String?,
        platformCheck: () -> Unit,
    ) {
        try {
            platformCheck()
        } catch (e: CertificateException) {
            val leaf = chain.firstOrNull() ?: throw e
            if (!JellyfinCertificatePin.matches(host, leaf.sha256())) throw e
        }
    }
}

private fun X509Certificate.sha256(): String = MessageDigest.getInstance("SHA-256").digest(encoded).toHexString()

internal actual suspend fun fetchServerCertificate(url: String): JellyfinServerCertificate? =
    withContext(Dispatchers.IO) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return@withContext null
        val host = uri.host ?: return@withContext null
        if (!uri.scheme.equals("https", ignoreCase = true)) return@withContext null
        val port = uri.port.takeIf { it > 0 } ?: HTTPS_PORT
        // Only reads the presented certificate: the handshake completes, nothing is sent and the socket closes.
        val readOnly =
            object : X509TrustManager {
                override fun checkClientTrusted(
                    chain: Array<out X509Certificate>,
                    authType: String,
                ) = throw CertificateException("Client certificates are not accepted")

                override fun checkServerTrusted(
                    chain: Array<out X509Certificate>,
                    authType: String,
                ) = Unit

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        val factory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(readOnly), null) }.socketFactory
        try {
            Socket().use { plain ->
                plain.connect(InetSocketAddress(host, port), PROBE_TIMEOUT_MS)
                plain.soTimeout = PROBE_TIMEOUT_MS
                (factory.createSocket(plain, host, port, true) as SSLSocket).use { tls ->
                    tls.startHandshake()
                    val leaf = tls.session.peerCertificates.firstOrNull() as? X509Certificate ?: return@withContext null
                    JellyfinServerCertificate(
                        host = host,
                        sha256 = leaf.sha256(),
                        subject = leaf.subjectX500Principal.name,
                        issuer = leaf.issuerX500Principal.name,
                        notAfterEpochMs = leaf.notAfter?.time,
                    )
                }
            }
        } catch (_: IOException) {
            null
        }
    }

internal actual fun Throwable.isUntrustedCertificate(): Boolean =
    generateSequence(this) { it.cause }.take(MAX_CAUSE_DEPTH).any {
        it is SSLHandshakeException || it is SSLPeerUnverifiedException || it is CertificateException ||
            it is CertPathValidatorException
    }

private const val HTTPS_PORT = 443
private const val PROBE_TIMEOUT_MS = 10_000
private const val MAX_CAUSE_DEPTH = 16
