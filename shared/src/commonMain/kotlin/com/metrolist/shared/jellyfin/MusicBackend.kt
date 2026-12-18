package com.metrolist.shared.jellyfin

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.AccountInfo
import com.metrolist.innertubex.models.YouTubeDataPage
import com.metrolist.innertubex.models.response.AccountsListResponse
import com.metrolist.shared.api.LibraryItemsResult
import com.metrolist.shared.api.PlaylistPage
import com.metrolist.shared.api.SongPlayerInformation
import com.metrolist.shared.api.SongWatchInformation
import com.metrolist.shared.api.UploadSongResult
import com.metrolist.shared.api.YouTubeHistoryResult
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.api.YouTubeSearchHistoryEntry
import com.metrolist.shared.api.musicvideo.MusicVideoCounterpart
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.AlbumPage
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.BrowsePageData
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.HomePageData
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.PodcastPage
import com.metrolist.shared.model.RadioQueuePage
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SearchResultPage
import com.metrolist.shared.model.SearchSuggestions
import com.metrolist.shared.model.SearchSummaryPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Mirrors upstream's internal `SongVoteBatchResult`, which an interface member can't expose. */
data class LikeBatchResult(
    val authenticated: Boolean,
    val succeededIds: List<String>,
)

/** Mirrors the parts of upstream's internal `PlaylistMembership` that PlaylistSave reads. */
data class CachedPlaylistMembership(
    val ids: Set<String>,
    val complete: Boolean,
)

/**
 * The music source behind `GlobalYouTubeRepository.instance`: the members of [YouTubeRepository] that the app calls,
 * with the same signatures so call sites stay untouched. When upstream starts calling another repository member,
 * add it here and implement it in [JellyfinBackend].
 */
interface MusicBackend {
    var lastAccountInfo: AccountInfo?

    // Account and session

    val sessionFlow: StateFlow<InnerTube.SessionSnapshot>

    fun sessionSnapshot(): InnerTube.SessionSnapshot

    val hasAuthenticatedSession: Boolean

    suspend fun getAccountInfo(publishExpiredSessionNotice: Boolean = true): AccountInfo?

    suspend fun getAccountsList(publishExpiredSessionNotice: Boolean = true): List<AccountsListResponse.Account>

    fun playbackTrackingSession(): YouTubeRepository.PlaybackTrackingSession

    fun isPlaybackTrackingSessionCurrent(playbackSession: YouTubeRepository.PlaybackTrackingSession): Boolean

    fun isHistorySyncEnabled(): Boolean

    fun playbackReportingAccountKey(playbackSession: YouTubeRepository.PlaybackTrackingSession = playbackTrackingSession()): String?

    fun isYouTubeHistoryAvailable(): Boolean

    suspend fun getHistoryResult(): YouTubeHistoryResult

    suspend fun removeHistoryItems(feedbackTokens: List<String>)

    // Home and browse

    suspend fun getHomePageData(
        params: String? = null,
        browseId: String = "FEmusic_home",
        setLogin: Boolean = true,
    ): HomePageData

    suspend fun getHomeSectionsContinuation(
        token: String,
        isPersonal: Boolean = false,
        loadAllPages: Boolean = true,
        visitorData: String? = null,
    ): Pair<List<HomeSection>, String?>

    fun browseUsesLogin(browseId: String?): Boolean

    suspend fun getBrowsePageData(
        browseId: String,
        params: String? = null,
        title: String? = null,
        loadAllPages: Boolean = true,
    ): BrowsePageData

    suspend fun getBrowseShelfContinuation(
        token: String,
        setLogin: Boolean = true,
        visitorData: String? = null,
    ): YouTubeDataPage<YTItem>

    // Search

    suspend fun search(
        query: String,
        recordSearchHistory: Boolean = false,
    ): List<YTItem>

    suspend fun getSearchSummary(
        query: String,
        recordSearchHistory: Boolean = false,
    ): SearchSummaryPage

    suspend fun searchFiltered(
        query: String,
        filter: SearchFilter,
        continuation: String? = null,
        recordSearchHistory: Boolean = false,
        allowOfflineFallback: Boolean = true,
        applyContentFilters: Boolean = true,
    ): SearchResultPage

    suspend fun getSearchSuggestions(query: String): SearchSuggestions?

    suspend fun getSearchHistory(): List<YouTubeSearchHistoryEntry>?

    suspend fun getSearchHistory(session: InnerTube.SessionSnapshot): List<YouTubeSearchHistoryEntry>?

    suspend fun removeSearchHistoryItems(feedbackTokens: List<String>)

    suspend fun removeSearchHistoryItems(
        feedbackTokens: List<String>,
        session: InnerTube.SessionSnapshot,
    )

    suspend fun clearSearchHistory(
        initialFeedbackTokens: List<String>,
        onProgress: (Int) -> Unit = {},
    )

    // Songs

    suspend fun getSongMetadata(videoId: String): SongItem?

    suspend fun getSongsMetadata(videoIds: List<String>): List<SongItem>

    suspend fun resolveSongAlbum(song: SongItem): AlbumTiny?

    suspend fun getSongPlayerInformation(videoId: String): SongPlayerInformation?

    suspend fun getSongWatchInformation(
        videoId: String,
        languageTag: String,
    ): SongWatchInformation?

    suspend fun getMusicVideoCounterpart(
        videoId: String,
        params: String? = null,
    ): MusicVideoCounterpart?

    fun clearCounterpartCache()

    fun evictCounterpartCache(videoId: String)

    suspend fun likeVideo(videoId: String): Boolean

    suspend fun unlikeVideo(videoId: String): Boolean

    suspend fun dislikeVideo(videoId: String): Boolean

    suspend fun likeVideos(
        videoIds: List<String>,
        onLiked: suspend (String) -> Unit = {},
    ): LikeBatchResult

    // Albums

    suspend fun getAlbum(
        albumId: String,
        loadAllPages: Boolean = true,
        applyContentFilters: Boolean = true,
    ): AlbumPage?

    fun getAlbumPages(
        albumId: String,
        loadAllPages: Boolean = true,
        applyContentFilters: Boolean = true,
    ): Flow<AlbumPage>

    suspend fun getAlbumPlaybackPage(albumId: String): PlaylistPage?

    suspend fun getAlbumYear(albumId: String): Int?

    suspend fun saveAlbumToLibrary(albumId: String): AlbumItem

    suspend fun getAlbumVideoPage(albumId: String): AlbumPage?

    // Artists

    suspend fun getArtist(channelId: String): ArtistPageResult

    suspend fun getArtistSongs(
        channelId: String,
        page: ArtistPageResult? = null,
        onFailure: suspend () -> Unit = {},
    ): List<SongItem>

    suspend fun fetchArtistThumbnail(browseId: String): String?

    suspend fun subscribeChannel(
        channelId: String,
        subscribe: Boolean,
    ): Boolean

    // Radio

    suspend fun startRadio(videoId: String): List<SongItem>

    suspend fun startRadioQueue(
        videoId: String,
        classic: Boolean = false,
    ): RadioQueuePage

    suspend fun startRadioQueue(
        videoId: String,
        playlistId: String?,
        params: String? = null,
    ): RadioQueuePage

    suspend fun continueRadioQueue(continuation: String): RadioQueuePage

    suspend fun startArtistRadio(channelId: String): List<SongItem>

    // Playlists

    suspend fun getPlaylist(
        playlistId: String,
        applyContentFilters: Boolean = true,
        allowOfflineFallback: Boolean = true,
    ): Map<String, List<YTItem>>

    suspend fun getPlaylistResult(
        playlistId: String,
        applyContentFilters: Boolean = true,
        allowOfflineFallback: Boolean = true,
    ): Result<Map<String, List<YTItem>>>

    suspend fun getPlaylistPageData(
        playlistId: String,
        applyContentFilters: Boolean = true,
    ): PlaylistPage

    suspend fun getPlaylistPlaybackPage(playlistId: String): PlaylistPage

    suspend fun getPlaylistSuggestions(
        playlistId: String,
        previous: YouTubeRepository.PlaylistSuggestions? = null,
    ): YouTubeRepository.PlaylistSuggestions?

    fun getPlaylistPages(
        playlistId: String,
        applyContentFilters: Boolean = true,
    ): Flow<PlaylistPage>

    suspend fun completePlaylistPage(
        initial: PlaylistPage,
        applyContentFilters: Boolean = true,
    ): PlaylistPage

    suspend fun continuePlaylistPage(
        page: PlaylistPage,
        applyContentFilters: Boolean = true,
    ): PlaylistPage

    suspend fun playlistSongIds(
        playlistId: String,
        allowOfflineFallback: Boolean = true,
        refresh: Boolean = false,
    ): Set<String>

    suspend fun playlistContainsSong(
        playlistId: String,
        videoId: String,
        allowOfflineFallback: Boolean = true,
    ): Boolean

    suspend fun resolveMissingPlaylistCounts(
        items: List<YTItem>,
        onResolved: suspend (PlaylistItem) -> Unit = {},
    ): List<YTItem>

    fun canManagePlaylists(): Boolean

    suspend fun createPlaylist(title: String): Result<String>

    suspend fun renamePlaylist(
        playlistId: String,
        title: String,
    ): Result<Unit>

    suspend fun setPlaylistDescription(
        playlistId: String,
        description: String,
    ): Result<Unit>

    suspend fun setPlaylistThumbnail(
        playlistId: String,
        image: ByteArray,
    ): Result<String?>

    suspend fun removePlaylistThumbnail(playlistId: String): Result<String?>

    suspend fun deletePlaylist(playlistId: String): Result<Unit>

    suspend fun setPlaylistSaved(
        playlistId: String,
        saved: Boolean,
    ): Result<Unit>

    suspend fun addToPlaylist(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean = true,
        notifyChange: Boolean = true,
        session: YouTubeRepository.PlaybackTrackingSession = playbackTrackingSession(),
    ): Result<Unit>

    suspend fun addPlaylistToPlaylist(
        playlistId: String,
        sourcePlaylistId: String,
        session: YouTubeRepository.PlaybackTrackingSession = playbackTrackingSession(),
    ): Result<Unit>

    /** Upstream's background playlist save: membership it already knows, or null to read the database instead. */
    fun cachedPlaylistMembership(
        playlistId: String,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): CachedPlaylistMembership?

    /** Throws when [session] no longer belongs to the signed-in account, so a queued edit can't reach another one. */
    fun checkPlaylistSession(session: YouTubeRepository.PlaybackTrackingSession)

    /** How many times each song id appears in the remote playlist. */
    suspend fun playlistSongCounts(playlistId: String): Map<String, Int>

    /**
     * [addToPlaylist] for callers already holding `playlistAddMutex`. Returns the new entry's id (its setVideoId), or null
     * when it isn't known.
     */
    suspend fun addToPlaylistLocked(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<String?>

    /**
     * Adds [videoIds] in order, for callers already holding `playlistAddMutex`. Returns the new entries' ids, which may be
     * empty when the backend doesn't report them.
     */
    suspend fun addPlaylistBatchLocked(
        playlistId: String,
        videoIds: List<String>,
        allowDuplicate: Boolean = true,
        notifyChange: Boolean = false,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<List<String>>

    suspend fun removePlaylistSongs(
        playlistId: String,
        songs: List<Pair<String, String>>,
    ): Result<Unit>

    suspend fun movePlaylistSong(
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String?,
    ): Result<Unit>

    // Library

    suspend fun getCompleteLibraryItemsResult(force: Boolean = true): LibraryItemsResult

    suspend fun getUserPlaylistsResult(): LibraryItemsResult

    suspend fun getLibraryUploadSongs(limit: Int? = 100): List<SongItem>

    suspend fun getLibraryUploadSongsResult(
        limit: Int? = 100,
        force: Boolean = true,
    ): Result<List<SongItem>>

    suspend fun uploadSong(
        fileName: String,
        contentLength: Long,
        content: () -> ByteReadChannel,
    ): UploadSongResult

    suspend fun awaitProcessedUpload(
        knownIds: Set<String>,
        onUpdate: (List<SongItem>) -> Unit = {},
    ): List<SongItem>?

    suspend fun deleteUploadedSong(entityId: String): Boolean

    // Podcasts

    suspend fun getPodcast(
        podcastId: String,
        initialPage: PodcastPage? = null,
    ): PodcastPage?

    fun getPodcastPages(
        podcastId: String,
        savedEpisodes: List<EpisodeItem> = emptyList(),
        initialPage: PodcastPage? = null,
    ): Flow<PodcastPage>

    fun podcastPageLoader(podcastId: String): (PodcastPage?) -> Flow<PodcastPage>

    suspend fun getLatestPodcastEpisode(podcastId: String): EpisodeItem?

    suspend fun getLibraryPodcasts(limit: Int? = 100): List<PodcastItem>

    suspend fun getLibraryPodcastsForSync(): List<PodcastItem>

    suspend fun getSavedEpisodes(limit: Int? = 100): List<EpisodeItem>

    suspend fun getSavedEpisodesForSync(): List<EpisodeItem>

    suspend fun getNewPodcastEpisodes(): List<SongItem>

    suspend fun setPodcastSaved(
        podcastId: String,
        saved: Boolean,
    ): Boolean

    suspend fun setEpisodeSavedWithToken(
        episodeId: String,
        saved: Boolean,
        playlistSetVideoId: String? = null,
    ): Result<String?>

    suspend fun markEpisodePlayed(
        feedbackToken: String,
        podcastId: String? = null,
    ): Result<Unit>
}
