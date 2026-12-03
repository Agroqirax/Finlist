package com.metrolist.shared.jellyfin

// iOS prompts for local network access by itself on first use, so nothing needs to resolve the host up front.
internal actual suspend fun resolvesToLocalNetwork(host: String): Boolean = false
