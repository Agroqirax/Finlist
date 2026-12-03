package com.metrolist.shared.jellyfin

// iOS is unsupported in this fork; certificate pinning is wired up on the JVM platforms only.
internal actual suspend fun fetchServerCertificate(url: String): JellyfinServerCertificate? = null

internal actual fun Throwable.isUntrustedCertificate(): Boolean = false
