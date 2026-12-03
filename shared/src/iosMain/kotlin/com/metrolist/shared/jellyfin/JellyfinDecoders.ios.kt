package com.metrolist.shared.jellyfin

// iOS is unsupported in this fork; AVPlayer decodes ALAC, so nothing is excluded.
internal actual fun canDecodeNatively(codec: String): Boolean = true
