package com.metrolist.shared.jellyfin

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * What sharing a Jellyfin item produces: a readable line ("Title – Artist") followed by the item's page on the server,
 * so the message makes sense to people without an account. Share callers only pass an id, so the line comes from items
 * the app recently loaded; an item it hasn't seen this session shares just the link.
 */
object JellyfinShareText {
    private val lock = SynchronizedObject()
    private val labels = LinkedHashMap<String, String>()

    internal fun remember(
        id: String,
        title: String,
        names: List<String> = emptyList(),
    ) {
        val label = (listOf(title) + names.joinToString(", ")).filter(String::isNotBlank).joinToString(" – ")
        if (label.isBlank()) return
        synchronized(lock) {
            labels.remove(id)
            labels[id] = label
            while (labels.size > MAX_LABELS) labels.remove(labels.keys.first())
        }
    }

    /** The share text for [id], or null when [id] is not a Jellyfin item. */
    fun forId(id: String): String? {
        val link = jellyfinWebUrl(id.removePrefix("VL")) ?: return null
        val label = synchronized(lock) { labels[id.removePrefix("VL")] }
        return if (label == null) link else "$label\n$link"
    }

    private const val MAX_LABELS = 2_000
}
