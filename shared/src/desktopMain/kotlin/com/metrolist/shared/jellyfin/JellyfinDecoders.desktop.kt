package com.metrolist.shared.jellyfin

// The desktop player decodes through FFmpeg, which handles every codec the resolver direct-plays.
internal actual fun canDecodeNatively(codec: String): Boolean = true
