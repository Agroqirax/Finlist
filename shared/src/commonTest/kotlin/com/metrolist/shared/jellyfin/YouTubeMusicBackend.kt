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

/** Runs upstream tests written against [YouTubeRepository] through the [MusicBackend] seam. */
class YouTubeMusicBackend(
    private val repository: YouTubeRepository,
) : MusicBackend {
    override var lastAccountInfo: AccountInfo?
        get() = repository.lastAccountInfo
        set(value) {
            repository.lastAccountInfo = value
        }

    override val sessionFlow: StateFlow<InnerTube.SessionSnapshot>
        get() = repository.sessionFlow

    override fun sessionSnapshot(): InnerTube.SessionSnapshot = repository.sessionSnapshot()

    override val hasAuthenticatedSession: Boolean
        get() = repository.hasAuthenticatedSession

    override suspend fun getAccountInfo(publishExpiredSessionNotice: Boolean): AccountInfo? =
        repository.getAccountInfo(publishExpiredSessionNotice)

    override suspend fun getAccountsList(publishExpiredSessionNotice: Boolean): List<AccountsListResponse.Account> =
        repository.getAccountsList(publishExpiredSessionNotice)

    override fun playbackTrackingSession(): YouTubeRepository.PlaybackTrackingSession = repository.playbackTrackingSession()

    override fun isPlaybackTrackingSessionCurrent(playbackSession: YouTubeRepository.PlaybackTrackingSession): Boolean =
        repository.isPlaybackTrackingSessionCurrent(playbackSession)

    override fun isHistorySyncEnabled(): Boolean = repository.isHistorySyncEnabled()

    override fun playbackReportingAccountKey(playbackSession: YouTubeRepository.PlaybackTrackingSession): String? =
        repository.playbackReportingAccountKey(playbackSession)

    override fun isYouTubeHistoryAvailable(): Boolean = repository.isYouTubeHistoryAvailable()

    override suspend fun getHistoryResult(): YouTubeHistoryResult = repository.getHistoryResult()

    override suspend fun removeHistoryItems(feedbackTokens: List<String>) = repository.removeHistoryItems(feedbackTokens)

    override suspend fun getHomePageData(
        params: String?,
        browseId: String,
        setLogin: Boolean,
    ): HomePageData = repository.getHomePageData(params, browseId, setLogin)

    override suspend fun getHomeSectionsContinuation(
        token: String,
        isPersonal: Boolean,
        loadAllPages: Boolean,
        visitorData: String?,
    ): Pair<List<HomeSection>, String?> = repository.getHomeSectionsContinuation(token, isPersonal, loadAllPages, visitorData)

    override fun browseUsesLogin(browseId: String?): Boolean = repository.browseUsesLogin(browseId)

    override suspend fun getBrowsePageData(
        browseId: String,
        params: String?,
        title: String?,
        loadAllPages: Boolean,
    ): BrowsePageData = repository.getBrowsePageData(browseId, params, title, loadAllPages)

    override suspend fun getBrowseShelfContinuation(
        token: String,
        setLogin: Boolean,
        visitorData: String?,
    ): YouTubeDataPage<YTItem> = repository.getBrowseShelfContinuation(token, setLogin, visitorData)

    override suspend fun search(
        query: String,
        recordSearchHistory: Boolean,
    ): List<YTItem> = repository.search(query, recordSearchHistory)

    override suspend fun getSearchSummary(
        query: String,
        recordSearchHistory: Boolean,
    ): SearchSummaryPage = repository.getSearchSummary(query, recordSearchHistory)

    override suspend fun searchFiltered(
        query: String,
        filter: SearchFilter,
        continuation: String?,
        recordSearchHistory: Boolean,
        allowOfflineFallback: Boolean,
        applyContentFilters: Boolean,
    ): SearchResultPage =
        repository.searchFiltered(query, filter, continuation, recordSearchHistory, allowOfflineFallback, applyContentFilters)

    override suspend fun getSearchSuggestions(query: String): SearchSuggestions? = repository.getSearchSuggestions(query)

    override suspend fun getSearchHistory(): List<YouTubeSearchHistoryEntry>? = repository.getSearchHistory()

    override suspend fun getSearchHistory(session: InnerTube.SessionSnapshot): List<YouTubeSearchHistoryEntry>? =
        repository.getSearchHistory(session)

    override suspend fun removeSearchHistoryItems(feedbackTokens: List<String>) = repository.removeSearchHistoryItems(feedbackTokens)

    override suspend fun removeSearchHistoryItems(
        feedbackTokens: List<String>,
        session: InnerTube.SessionSnapshot,
    ) = repository.removeSearchHistoryItems(feedbackTokens, session)

    override suspend fun clearSearchHistory(
        initialFeedbackTokens: List<String>,
        onProgress: (Int) -> Unit,
    ) = repository.clearSearchHistory(initialFeedbackTokens, onProgress)

    override suspend fun getSongMetadata(videoId: String): SongItem? = repository.getSongMetadata(videoId)

    override suspend fun getSongsMetadata(videoIds: List<String>): List<SongItem> = repository.getSongsMetadata(videoIds)

    override suspend fun resolveSongAlbum(song: SongItem): AlbumTiny? = repository.resolveSongAlbum(song)

    override suspend fun getSongPlayerInformation(videoId: String): SongPlayerInformation? = repository.getSongPlayerInformation(videoId)

    override suspend fun getSongWatchInformation(
        videoId: String,
        languageTag: String,
    ): SongWatchInformation? = repository.getSongWatchInformation(videoId, languageTag)

    override suspend fun getMusicVideoCounterpart(
        videoId: String,
        params: String?,
    ): MusicVideoCounterpart? = repository.getMusicVideoCounterpart(videoId, params)

    override fun clearCounterpartCache() = repository.clearCounterpartCache()

    override fun evictCounterpartCache(videoId: String) = repository.evictCounterpartCache(videoId)

    override suspend fun likeVideo(videoId: String): Boolean = repository.likeVideo(videoId)

    override suspend fun unlikeVideo(videoId: String): Boolean = repository.unlikeVideo(videoId)

    override suspend fun dislikeVideo(videoId: String): Boolean = repository.dislikeVideo(videoId)

    override suspend fun likeVideos(
        videoIds: List<String>,
        onLiked: suspend (String) -> Unit,
    ): LikeBatchResult = repository.likeVideos(videoIds, onLiked).let { LikeBatchResult(it.authenticated, it.succeededIds) }

    override suspend fun getAlbum(
        albumId: String,
        loadAllPages: Boolean,
        applyContentFilters: Boolean,
    ): AlbumPage? = repository.getAlbum(albumId, loadAllPages, applyContentFilters)

    override fun getAlbumPages(
        albumId: String,
        loadAllPages: Boolean,
        applyContentFilters: Boolean,
    ): Flow<AlbumPage> = repository.getAlbumPages(albumId, loadAllPages, applyContentFilters)

    override suspend fun getAlbumPlaybackPage(albumId: String): PlaylistPage? = repository.getAlbumPlaybackPage(albumId)

    override suspend fun getAlbumYear(albumId: String): Int? = repository.getAlbumYear(albumId)

    override suspend fun saveAlbumToLibrary(albumId: String): AlbumItem = repository.saveAlbumToLibrary(albumId)

    override suspend fun getAlbumVideoPage(albumId: String): AlbumPage? = repository.getAlbumVideoPage(albumId)

    override suspend fun getArtist(channelId: String): ArtistPageResult = repository.getArtist(channelId)

    override suspend fun getArtistSongs(
        channelId: String,
        page: ArtistPageResult?,
        onFailure: suspend () -> Unit,
    ): List<SongItem> = repository.getArtistSongs(channelId, page, onFailure)

    override suspend fun fetchArtistThumbnail(browseId: String): String? = repository.fetchArtistThumbnail(browseId)

    override suspend fun subscribeChannel(
        channelId: String,
        subscribe: Boolean,
    ): Boolean = repository.subscribeChannel(channelId, subscribe)

    override suspend fun startRadio(videoId: String): List<SongItem> = repository.startRadio(videoId)

    override suspend fun startRadioQueue(
        videoId: String,
        classic: Boolean,
    ): RadioQueuePage = repository.startRadioQueue(videoId, classic)

    override suspend fun startRadioQueue(
        videoId: String,
        playlistId: String?,
        params: String?,
    ): RadioQueuePage = repository.startRadioQueue(videoId, playlistId, params)

    override suspend fun continueRadioQueue(continuation: String): RadioQueuePage = repository.continueRadioQueue(continuation)

    override suspend fun startArtistRadio(channelId: String): List<SongItem> = repository.startArtistRadio(channelId)

    override suspend fun getPlaylist(
        playlistId: String,
        applyContentFilters: Boolean,
        allowOfflineFallback: Boolean,
    ): Map<String, List<YTItem>> = repository.getPlaylist(playlistId, applyContentFilters, allowOfflineFallback)

    override suspend fun getPlaylistResult(
        playlistId: String,
        applyContentFilters: Boolean,
        allowOfflineFallback: Boolean,
    ): Result<Map<String, List<YTItem>>> = repository.getPlaylistResult(playlistId, applyContentFilters, allowOfflineFallback)

    override suspend fun getPlaylistPageData(
        playlistId: String,
        applyContentFilters: Boolean,
    ): PlaylistPage = repository.getPlaylistPageData(playlistId, applyContentFilters)

    override suspend fun getPlaylistPlaybackPage(playlistId: String): PlaylistPage = repository.getPlaylistPlaybackPage(playlistId)

    override suspend fun getPlaylistSuggestions(
        playlistId: String,
        previous: YouTubeRepository.PlaylistSuggestions?,
    ): YouTubeRepository.PlaylistSuggestions? = repository.getPlaylistSuggestions(playlistId, previous)

    override fun getPlaylistPages(
        playlistId: String,
        applyContentFilters: Boolean,
    ): Flow<PlaylistPage> = repository.getPlaylistPages(playlistId, applyContentFilters)

    override suspend fun completePlaylistPage(
        initial: PlaylistPage,
        applyContentFilters: Boolean,
    ): PlaylistPage = repository.completePlaylistPage(initial, applyContentFilters)

    override suspend fun continuePlaylistPage(
        page: PlaylistPage,
        applyContentFilters: Boolean,
    ): PlaylistPage = repository.continuePlaylistPage(page, applyContentFilters)

    override suspend fun playlistSongIds(
        playlistId: String,
        allowOfflineFallback: Boolean,
        refresh: Boolean,
    ): Set<String> = repository.playlistSongIds(playlistId, allowOfflineFallback, refresh)

    override suspend fun playlistContainsSong(
        playlistId: String,
        videoId: String,
        allowOfflineFallback: Boolean,
    ): Boolean = repository.playlistContainsSong(playlistId, videoId, allowOfflineFallback)

    override suspend fun resolveMissingPlaylistCounts(
        items: List<YTItem>,
        onResolved: suspend (PlaylistItem) -> Unit,
    ): List<YTItem> = repository.resolveMissingPlaylistCounts(items, onResolved)

    override fun canManagePlaylists(): Boolean = repository.canManagePlaylists()

    override suspend fun createPlaylist(title: String): Result<String> = repository.createPlaylist(title)

    override suspend fun renamePlaylist(
        playlistId: String,
        title: String,
    ): Result<Unit> = repository.renamePlaylist(playlistId, title)

    override suspend fun setPlaylistDescription(
        playlistId: String,
        description: String,
    ): Result<Unit> = repository.setPlaylistDescription(playlistId, description)

    override suspend fun setPlaylistThumbnail(
        playlistId: String,
        image: ByteArray,
    ): Result<String?> = repository.setPlaylistThumbnail(playlistId, image)

    override suspend fun removePlaylistThumbnail(playlistId: String): Result<String?> = repository.removePlaylistThumbnail(playlistId)

    override suspend fun deletePlaylist(playlistId: String): Result<Unit> = repository.deletePlaylist(playlistId)

    override suspend fun setPlaylistSaved(
        playlistId: String,
        saved: Boolean,
    ): Result<Unit> = repository.setPlaylistSaved(playlistId, saved)

    override suspend fun addToPlaylist(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<Unit> = repository.addToPlaylist(playlistId, videoId, allowDuplicate, notifyChange, session)

    override suspend fun addPlaylistToPlaylist(
        playlistId: String,
        sourcePlaylistId: String,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<Unit> = repository.addPlaylistToPlaylist(playlistId, sourcePlaylistId, session)

    override fun cachedPlaylistMembership(
        playlistId: String,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): CachedPlaylistMembership? =
        repository.cachedPlaylistMembership(playlistId, session)?.let { CachedPlaylistMembership(it.ids, it.complete) }

    override fun checkPlaylistSession(session: YouTubeRepository.PlaybackTrackingSession) = repository.checkPlaylistSession(session)

    override suspend fun playlistSongCounts(playlistId: String): Map<String, Int> = repository.playlistSongCounts(playlistId)

    override suspend fun addToPlaylistLocked(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<String?> = repository.addToPlaylistLocked(playlistId, videoId, allowDuplicate, notifyChange, session)

    override suspend fun addPlaylistBatchLocked(
        playlistId: String,
        videoIds: List<String>,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<List<String>> = repository.addPlaylistBatchLocked(playlistId, videoIds, allowDuplicate, notifyChange, session)

    override suspend fun removePlaylistSongs(
        playlistId: String,
        songs: List<Pair<String, String>>,
    ): Result<Unit> = repository.removePlaylistSongs(playlistId, songs)

    override suspend fun movePlaylistSong(
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String?,
    ): Result<Unit> = repository.movePlaylistSong(playlistId, setVideoId, successorSetVideoId)

    override suspend fun getCompleteLibraryItemsResult(force: Boolean): LibraryItemsResult = repository.getCompleteLibraryItemsResult(force)

    override suspend fun getUserPlaylistsResult(): LibraryItemsResult = repository.getUserPlaylistsResult()

    override suspend fun getLibraryUploadSongs(limit: Int?): List<SongItem> = repository.getLibraryUploadSongs(limit)

    override suspend fun getLibraryUploadSongsResult(
        limit: Int?,
        force: Boolean,
    ): Result<List<SongItem>> = repository.getLibraryUploadSongsResult(limit, force)

    override suspend fun uploadSong(
        fileName: String,
        contentLength: Long,
        content: () -> ByteReadChannel,
    ): UploadSongResult = repository.uploadSong(fileName, contentLength, content)

    override suspend fun awaitProcessedUpload(
        knownIds: Set<String>,
        onUpdate: (List<SongItem>) -> Unit,
    ): List<SongItem>? = repository.awaitProcessedUpload(knownIds, onUpdate)

    override suspend fun deleteUploadedSong(entityId: String): Boolean = repository.deleteUploadedSong(entityId)

    override suspend fun getPodcast(
        podcastId: String,
        initialPage: PodcastPage?,
    ): PodcastPage? = repository.getPodcast(podcastId, initialPage)

    override fun getPodcastPages(
        podcastId: String,
        savedEpisodes: List<EpisodeItem>,
        initialPage: PodcastPage?,
    ): Flow<PodcastPage> = repository.getPodcastPages(podcastId, savedEpisodes, initialPage)

    override fun podcastPageLoader(podcastId: String): (PodcastPage?) -> Flow<PodcastPage> = repository.podcastPageLoader(podcastId)

    override suspend fun getLatestPodcastEpisode(podcastId: String): EpisodeItem? = repository.getLatestPodcastEpisode(podcastId)

    override suspend fun getLibraryPodcasts(limit: Int?): List<PodcastItem> = repository.getLibraryPodcasts(limit)

    override suspend fun getLibraryPodcastsForSync(): List<PodcastItem> = repository.getLibraryPodcastsForSync()

    override suspend fun getSavedEpisodes(limit: Int?): List<EpisodeItem> = repository.getSavedEpisodes(limit)

    override suspend fun getSavedEpisodesForSync(): List<EpisodeItem> = repository.getSavedEpisodesForSync()

    override suspend fun getNewPodcastEpisodes(): List<SongItem> = repository.getNewPodcastEpisodes()

    override suspend fun setPodcastSaved(
        podcastId: String,
        saved: Boolean,
    ): Boolean = repository.setPodcastSaved(podcastId, saved)

    override suspend fun setEpisodeSavedWithToken(
        episodeId: String,
        saved: Boolean,
        playlistSetVideoId: String?,
    ): Result<String?> = repository.setEpisodeSavedWithToken(episodeId, saved, playlistSetVideoId)

    override suspend fun markEpisodePlayed(
        feedbackToken: String,
        podcastId: String?,
    ): Result<Unit> = repository.markEpisodePlayed(feedbackToken, podcastId)
}
