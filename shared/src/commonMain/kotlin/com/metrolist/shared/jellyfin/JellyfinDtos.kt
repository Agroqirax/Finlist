package com.metrolist.shared.jellyfin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Subsets of the Jellyfin OpenAPI schemas; unknown keys are ignored by the shared client.

@Serializable
data class JellyfinPublicSystemInfo(
    @SerialName("ServerName") val serverName: String? = null,
    @SerialName("Version") val version: String? = null,
    @SerialName("Id") val id: String? = null,
    @SerialName("StartupWizardCompleted") val startupWizardCompleted: Boolean? = null,
)

@Serializable
data class JellyfinUser(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("ServerId") val serverId: String? = null,
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null,
    @SerialName("Policy") val policy: JellyfinUserPolicy? = null,
)

@Serializable
data class JellyfinUserPolicy(
    @SerialName("IsAdministrator") val isAdministrator: Boolean = false,
)

@Serializable
data class JellyfinAuthenticationResult(
    @SerialName("User") val user: JellyfinUser? = null,
    @SerialName("AccessToken") val accessToken: String? = null,
    @SerialName("ServerId") val serverId: String? = null,
)

@Serializable
internal data class JellyfinAuthenticateByName(
    @SerialName("Username") val username: String,
    @SerialName("Pw") val password: String,
)

@Serializable
data class JellyfinQuickConnectResult(
    @SerialName("Authenticated") val authenticated: Boolean = false,
    @SerialName("Secret") val secret: String,
    @SerialName("Code") val code: String,
)

@Serializable
internal data class JellyfinQuickConnectDto(
    @SerialName("Secret") val secret: String,
)

@Serializable
data class JellyfinNameIdPair(
    @SerialName("Name") val name: String? = null,
    @SerialName("Id") val id: String,
)

@Serializable
data class JellyfinUserItemData(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long? = null,
    @SerialName("PlayCount") val playCount: Int? = null,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("LastPlayedDate") val lastPlayedDate: String? = null,
)

@Serializable
data class JellyfinMediaStream(
    @SerialName("Type") val type: String? = null,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("BitRate") val bitRate: Int? = null,
    @SerialName("SampleRate") val sampleRate: Int? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("BitDepth") val bitDepth: Int? = null,
)

@Serializable
data class JellyfinMediaSource(
    @SerialName("Id") val id: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Size") val size: Long? = null,
    @SerialName("Bitrate") val bitrate: Int? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("MediaStreams") val mediaStreams: List<JellyfinMediaStream> = emptyList(),
)

@Serializable
data class JellyfinItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("MediaType") val mediaType: String? = null,
    @SerialName("ServerId") val serverId: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("PremiereDate") val premiereDate: String? = null,
    @SerialName("DateCreated") val dateCreated: String? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("ChildCount") val childCount: Int? = null,
    @SerialName("SongCount") val songCount: Int? = null,
    @SerialName("AlbumCount") val albumCount: Int? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Artists") val artists: List<String> = emptyList(),
    @SerialName("ArtistItems") val artistItems: List<JellyfinNameIdPair> = emptyList(),
    @SerialName("Album") val album: String? = null,
    @SerialName("AlbumId") val albumId: String? = null,
    @SerialName("AlbumPrimaryImageTag") val albumPrimaryImageTag: String? = null,
    @SerialName("AlbumArtist") val albumArtist: String? = null,
    @SerialName("AlbumArtists") val albumArtists: List<JellyfinNameIdPair> = emptyList(),
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("UserData") val userData: JellyfinUserItemData? = null,
    @SerialName("HasLyrics") val hasLyrics: Boolean? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("NormalizationGain") val normalizationGain: Float? = null,
    @SerialName("AlbumNormalizationGain") val albumNormalizationGain: Float? = null,
    @SerialName("MediaSources") val mediaSources: List<JellyfinMediaSource> = emptyList(),
    @SerialName("PlaylistItemId") val playlistItemId: String? = null,
    @SerialName("CanDelete") val canDelete: Boolean? = null,
)

@Serializable
data class JellyfinItemsResult(
    @SerialName("Items") val items: List<JellyfinItem> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0,
    @SerialName("StartIndex") val startIndex: Int = 0,
)

@Serializable
data class JellyfinLyricLineCue(
    @SerialName("Position") val position: Int = 0,
    @SerialName("EndPosition") val endPosition: Int = 0,
    @SerialName("Start") val start: Long = 0,
    @SerialName("End") val end: Long? = null,
)

@Serializable
data class JellyfinLyricLine(
    @SerialName("Text") val text: String = "",
    @SerialName("Start") val start: Long? = null,
    @SerialName("Cues") val cues: List<JellyfinLyricLineCue>? = null,
)

@Serializable
data class JellyfinLyricMetadata(
    @SerialName("Offset") val offset: Long? = null,
    @SerialName("IsSynced") val isSynced: Boolean? = null,
)

@Serializable
data class JellyfinLyrics(
    @SerialName("Metadata") val metadata: JellyfinLyricMetadata? = null,
    @SerialName("Lyrics") val lyrics: List<JellyfinLyricLine> = emptyList(),
)

/** `GET Playlists/{id}`, Jellyfin 10.9 and later. */
@Serializable
data class JellyfinPlaylistDto(
    @SerialName("OpenAccess") val openAccess: Boolean = false,
    @SerialName("Shares") val shares: List<JellyfinPlaylistShare> = emptyList(),
)

@Serializable
data class JellyfinPlaylistShare(
    @SerialName("UserId") val userId: String,
    @SerialName("CanEdit") val canEdit: Boolean = false,
)

@Serializable
data class JellyfinPlaylistVisibilityUpdate(
    @SerialName("IsPublic") val isPublic: Boolean,
)

@Serializable
data class JellyfinPlaylistUserUpdate(
    @SerialName("CanEdit") val canEdit: Boolean,
)

const val JELLYFIN_TICKS_PER_MS = 10_000L
