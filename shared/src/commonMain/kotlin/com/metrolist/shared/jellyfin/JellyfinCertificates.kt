package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings

/** The certificate a Jellyfin server presented, read without trusting it so the user can decide whether to pin it. */
data class JellyfinServerCertificate(
    val host: String,
    /** SHA-256 of the DER-encoded certificate, lowercase hex. */
    val sha256: String,
    val subject: String,
    val issuer: String,
    val notAfterEpochMs: Long?,
) {
    /** The fingerprint as Jellyfin and browsers show it: uppercase byte pairs separated by colons. */
    val displayFingerprint: String get() = formatFingerprint(sha256)
}

fun formatFingerprint(sha256: String): String = sha256.uppercase().chunked(2).joinToString(":")

/** Reads the certificate the server at [url] presents, without trusting it. Null where the platform cannot. */
internal expect suspend fun fetchServerCertificate(url: String): JellyfinServerCertificate?

/** Whether this failure, or one of its causes, is a certificate the platform did not trust. */
internal expect fun Throwable.isUntrustedCertificate(): Boolean

/**
 * The one certificate the user chose to trust for their Jellyfin server, on top of the system and user-installed CAs.
 * It applies to that host only, and only to that exact certificate, so a replaced certificate needs trusting again.
 */
object JellyfinCertificatePin {
    val host: String get() = Settings.shared.jellyfinCertificatePinHost

    val sha256: String get() = Settings.shared.jellyfinCertificatePin

    val isSet: Boolean get() = sha256.isNotBlank()

    fun pin(certificate: JellyfinServerCertificate) {
        Settings.shared.jellyfinCertificatePinHost = certificate.host
        Settings.shared.jellyfinCertificatePin = certificate.sha256
    }

    fun clear() {
        Settings.shared.jellyfinCertificatePin = ""
        Settings.shared.jellyfinCertificatePinHost = ""
    }

    /** Whether a certificate with [sha256] from [host] is the pinned one. A null host means the caller could not tell. */
    fun matches(
        host: String?,
        sha256: String,
    ): Boolean {
        val pinned = this.sha256
        if (pinned.isBlank() || !pinned.equals(sha256, ignoreCase = true)) return false
        return host == null || host.removeSuffix(".").equals(this.host, ignoreCase = true)
    }
}
