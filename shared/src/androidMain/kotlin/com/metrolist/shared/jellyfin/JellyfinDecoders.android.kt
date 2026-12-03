package com.metrolist.shared.jellyfin

import android.media.MediaCodecList

// ALAC has no decoder on many Android devices; Media3 plays it only through the platform's MediaCodec.
private val hasAlacDecoder: Boolean by lazy {
    MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
        !info.isEncoder && info.supportedTypes.any { it.equals(ALAC_MIME_TYPE, ignoreCase = true) }
    }
}

internal actual fun canDecodeNatively(codec: String): Boolean = codec != "alac" || hasAlacDecoder

private const val ALAC_MIME_TYPE = "audio/alac"
