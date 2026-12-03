package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Plays the server did not hear about because it was unreachable, kept until it is back. They are sent as "played on
 * this date" (`/UserPlayedItems`), so play counts and "recently played" catch up with what was heard offline.
 */
internal class JellyfinPendingPlays(
    private val api: JellyfinApi,
    private val settingsProvider: () -> Settings = { Settings.shared },
) {
    @Serializable
    private data class PendingPlay(
        val account: String,
        val itemId: String,
        val datePlayed: String,
    )

    private val mutex = Mutex()

    suspend fun add(
        itemId: String,
        datePlayed: String,
    ) = mutex.withLock {
        val account = JellyfinFork.libraryAccountKey(settingsProvider()) ?: return@withLock
        save((load() + PendingPlay(account, itemId, datePlayed)).takeLast(MAX_PENDING))
    }

    /** Sends the signed-in user's pending plays, stopping at the first one the server can't take yet. */
    suspend fun flush() =
        mutex.withLock {
            val account = JellyfinFork.libraryAccountKey(settingsProvider()) ?: return@withLock
            val pending = load().toMutableList()
            val iterator = pending.iterator()
            while (iterator.hasNext()) {
                val play = iterator.next()
                if (play.account != account) continue
                if (!send(play)) break
                iterator.remove()
            }
            save(pending)
        }

    /** True when the play is done with: sent, or refused for good. */
    private suspend fun send(play: PendingPlay): Boolean =
        try {
            api.post("UserPlayedItems/${play.itemId}", mapOf("userId" to api.userId, "datePlayed" to play.datePlayed))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Sending an offline play failed", e)
            // The item is gone or not this user's to mark; retrying would never succeed.
            e is JellyfinException && e.status in PERMANENT_FAILURES
        }

    private fun load(): List<PendingPlay> =
        settingsProvider()
            .jellyfinPendingPlays
            .takeIf(String::isNotBlank)
            ?.let {
                runCatching { json.decodeFromString<List<PendingPlay>>(it) }.getOrNull()
            }.orEmpty()

    private fun save(plays: List<PendingPlay>) {
        settingsProvider().jellyfinPendingPlays = if (plays.isEmpty()) "" else json.encodeToString(plays)
    }

    private companion object {
        const val TAG = "JellyfinPendingPlays"
        const val MAX_PENDING = 1_000
        val PERMANENT_FAILURES = setOf(400, 403, 404)
        val json = Json { ignoreUnknownKeys = true }
    }
}
