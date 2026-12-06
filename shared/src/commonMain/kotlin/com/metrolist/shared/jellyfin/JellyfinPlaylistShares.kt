package com.metrolist.shared.jellyfin

/**
 * Who can see a Jellyfin playlist (10.9 and later). A playlist belongs to the user who made it. It can be public, so
 * everyone on the server can play it, and shared with chosen users, who can listen or also edit it. Only the owner can
 * share it with users; the owner and its editors can make it public.
 */
internal object JellyfinPlaylistShares {
    enum class Access { NONE, LISTEN, EDIT }

    data class Person(
        val id: String,
        val name: String,
    )

    data class State(
        val isPublic: Boolean,
        val access: Map<String, Access>,
        val people: List<Person>,
        val isOwner: Boolean,
        val canChangePublic: Boolean,
    )

    private val api: JellyfinApi get() = Jellyfin.api

    // Jellyfin writes GUIDs without dashes, but other clients may store them with dashes.
    private fun String.normalizedId(): String = replace("-", "").lowercase()

    suspend fun load(playlistId: String): State {
        val id = playlistId.removePrefix("VL")
        val me = api.userId.normalizedId()
        val playlist = api.get<JellyfinPlaylistDto>("Playlists/$id")
        // Only the owner may read the share list from this endpoint; everyone else gets 403.
        val isOwner =
            try {
                api.get<List<JellyfinPlaylistShare>>("Playlists/$id/Users")
                true
            } catch (e: JellyfinException) {
                if (e.status != FORBIDDEN) throw e
                false
            }
        val access =
            playlist.shares.associate { share ->
                share.userId.normalizedId() to if (share.canEdit) Access.EDIT else Access.LISTEN
            }
        val people =
            if (isOwner) {
                api
                    .get<List<JellyfinUser>>("Users", mapOf("isDisabled" to false))
                    .filter { it.id.normalizedId() != me }
                    .map { Person(it.id.normalizedId(), it.name.orEmpty()) }
            } else {
                emptyList()
            }
        return State(
            isPublic = playlist.openAccess,
            access = access,
            people = people,
            isOwner = isOwner,
            canChangePublic = isOwner || access[me] == Access.EDIT,
        )
    }

    suspend fun setPublic(
        playlistId: String,
        isPublic: Boolean,
    ) {
        api.postJson("Playlists/${playlistId.removePrefix("VL")}", JellyfinPlaylistVisibilityUpdate(isPublic))
    }

    suspend fun setAccess(
        playlistId: String,
        userId: String,
        access: Access,
    ) {
        val path = "Playlists/${playlistId.removePrefix("VL")}/Users/$userId"
        when (access) {
            Access.NONE -> api.delete(path)
            Access.LISTEN -> api.postJson(path, JellyfinPlaylistUserUpdate(canEdit = false))
            Access.EDIT -> api.postJson(path, JellyfinPlaylistUserUpdate(canEdit = true))
        }
    }

    private const val FORBIDDEN = 403
}
