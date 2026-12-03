package com.metrolist.shared.jellyfin

/** Whether this device's player decodes [codec] (a Jellyfin codec name), for codecs only some devices support. */
internal expect fun canDecodeNatively(codec: String): Boolean
