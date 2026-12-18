package com.metrolist.shared.jellyfin

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.AccountInfo
import com.metrolist.innertubex.models.YouTubeDataPage
import com.metrolist.innertubex.models.response.AccountsListResponse
import com.metrolist.shared.api.LibraryItemsResult
import com.metrolist.shared.api.PlaylistPage
import com.metrolist.shared.api.PlaylistSongAlreadyPresentException
import com.metrolist.shared.api.SongPlayerInformation
import com.metrolist.shared.api.SongWatchInformation
import com.metrolist.shared.api.UploadFailure
import com.metrolist.shared.api.UploadSongResult
import com.metrolist.shared.api.YouTubeHistoryResult
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.api.YouTubeSearchHistoryEntry
import com.metrolist.shared.api.musicvideo.MusicVideoCounterpart
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.OfflineSongAvailability
import com.metrolist.shared.db.loadOfflineAlbum
import com.metrolist.shared.db.loadOfflineArtist
import com.metrolist.shared.db.loadOfflinePlaylist
import com.metrolist.shared.db.storeAlbumPage
import com.metrolist.shared.deviceconnect.toBase64
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.albums
import com.metrolist.shared.generated.resources.artists
import com.metrolist.shared.generated.resources.genres
import com.metrolist.shared.generated.resources.jellyfin_all_albums
import com.metrolist.shared.generated.resources.jellyfin_all_artists
import com.metrolist.shared.generated.resources.jellyfin_appears_on
import com.metrolist.shared.generated.resources.jellyfin_most_played
import com.metrolist.shared.generated.resources.jellyfin_recently_added
import com.metrolist.shared.generated.resources.jellyfin_rediscover
import com.metrolist.shared.generated.resources.jellyfin_similar_artists
import com.metrolist.shared.generated.resources.jellyfin_top_songs
import com.metrolist.shared.generated.resources.new_releases
import com.metrolist.shared.generated.resources.playlists
import com.metrolist.shared.generated.resources.recently_played
import com.metrolist.shared.generated.resources.similar_to
import com.metrolist.shared.generated.resources.songs
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.AlbumPage
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.BrowseItem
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
import com.metrolist.shared.model.SearchSummary
import com.metrolist.shared.model.SearchSummaryPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.playlist.PlaylistChanges
import com.metrolist.shared.playlistimport.PlaylistImportManager
import com.metrolist.shared.playlistimport.PlaylistImportManager.CsvTrack
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.ui.toYouTubeRequestError
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import io.ktor.http.ContentType
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.getString
import org.koin.mp.KoinPlatform

class JellyfinBackend(
    private val api: JellyfinApi = Jellyfin.api,
) : MusicBackend {
    private val mapper = JellyfinMapper(api)

    override var lastAccountInfo: AccountInfo? = null

    // Queries

    private suspend fun items(params: Map<String, Any?>): JellyfinItemsResult =
        api.get(
            "Items",
            mapOf("userId" to api.userId, "recursive" to true, "fields" to JELLYFIN_ITEM_FIELDS, "enableTotalRecordCount" to true) + params,
        )

    private suspend fun item(id: String): JellyfinItem = api.get("Items/${id.jellyfinId()}", mapOf("userId" to api.userId))

    private suspend fun songs(params: Map<String, Any?>): List<SongItem> =
        items(mapOf("includeItemTypes" to JellyfinTypes.AUDIO) + params).items.map(mapper::toSong)

    private suspend fun albums(params: Map<String, Any?>): List<AlbumItem> =
        items(mapOf("includeItemTypes" to JellyfinTypes.ALBUM) + params).items.map(mapper::toAlbum)

    private suspend fun instantMix(
        id: String,
        limit: Int = RADIO_SIZE,
    ): List<SongItem> =
        api
            .get<JellyfinItemsResult>(
                "Items/${id.jellyfinId()}/InstantMix",
                mapOf("userId" to api.userId, "limit" to limit, "fields" to JELLYFIN_ITEM_FIELDS),
            ).items
            .map(mapper::toSong)

    private suspend fun <T> orDefault(
        default: T,
        block: suspend () -> T,
    ): T =
        try {
            if (api.isLoggedIn) block() else default
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin request failed", e)
            default
        }

    /** Signed out there is nothing to load; signed in, failures reach the caller so it can show its error or offline state. */
    private suspend fun <T> whenSignedIn(
        signedOut: T,
        block: suspend () -> T,
    ): T = if (api.isLoggedIn) block() else signedOut

    private suspend fun result(block: suspend () -> Unit): Result<Unit> =
        try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin update failed", e)
            Result.failure(e)
        }

    // Account and session

    override suspend fun getAccountInfo(publishExpiredSessionNotice: Boolean): AccountInfo? =
        api
            .takeIf { it.isLoggedIn }
            ?.let {
                AccountInfo(
                    name = it.userName,
                    email = null,
                    channelHandle = null,
                    thumbnailUrl = it.userImageUrl.takeIf(String::isNotBlank),
                )
            }.also { lastAccountInfo = it }

    override suspend fun getAccountsList(publishExpiredSessionNotice: Boolean): List<AccountsListResponse.Account> = emptyList()

    // The YouTube reporter never sends anything for Jellyfin resources, so the dormant session only satisfies the type.
    // Search history and playback tracking are keyed by the dormant YouTube session, which never changes in this fork.
    override val sessionFlow: StateFlow<InnerTube.SessionSnapshot> get() = GlobalYouTube.innerTube.sessionFlow

    override fun sessionSnapshot(): InnerTube.SessionSnapshot = GlobalYouTube.innerTube.sessionSnapshot()

    override val hasAuthenticatedSession: Boolean get() = api.isLoggedIn

    override fun playbackTrackingSession(): YouTubeRepository.PlaybackTrackingSession =
        YouTubeRepository.PlaybackTrackingSession(GlobalYouTube.innerTube.sessionSnapshot())

    override fun isPlaybackTrackingSessionCurrent(playbackSession: YouTubeRepository.PlaybackTrackingSession): Boolean = true

    override fun isHistorySyncEnabled(): Boolean = false

    override fun playbackReportingAccountKey(playbackSession: YouTubeRepository.PlaybackTrackingSession): String? = null

    /** Callers use this as "a remote account is signed in": it enables liked-song sync. */
    override fun isYouTubeHistoryAvailable(): Boolean = api.isLoggedIn

    override suspend fun getHistoryResult(): YouTubeHistoryResult = YouTubeHistoryResult(emptyList(), complete = true)

    override suspend fun removeHistoryItems(feedbackTokens: List<String>) = Unit

    // Home and browse

    override suspend fun getHomePageData(
        params: String?,
        browseId: String,
        setLogin: Boolean,
    ): HomePageData {
        if (browseId != HOME_BROWSE_ID) return HomePageData()
        return whenSignedIn(HomePageData()) {
            coroutineScope {
                val recentlyPlayed =
                    async {
                        songs(mapOf("sortBy" to "DatePlayed", "sortOrder" to "Descending", "filters" to "IsPlayed", "limit" to SHELF_SIZE))
                    }
                val recentlyAdded =
                    async { albums(mapOf("sortBy" to "DateCreated", "sortOrder" to "Descending", "limit" to SHELF_SIZE)) }
                val mostPlayed =
                    async {
                        songs(mapOf("sortBy" to "PlayCount", "sortOrder" to "Descending", "filters" to "IsPlayed", "limit" to SHELF_SIZE))
                    }
                val rediscover = async { albums(mapOf("sortBy" to "Random", "limit" to SHELF_SIZE)) }
                val artists =
                    async {
                        items(mapOf("includeItemTypes" to JellyfinTypes.ARTIST, "sortBy" to "Random", "limit" to SHELF_SIZE))
                            .items
                            .map(mapper::toArtist)
                    }
                val genres = async { genres(mapOf("sortBy" to "Random", "limit" to SHELF_SIZE)) }
                val newReleases = async { items(BrowseList.NEW_RELEASES.params + ("limit" to SHELF_SIZE)).items.map(mapper::toAlbum) }
                val similar =
                    recentlyPlayed
                        .await()
                        .asSequence()
                        .flatMap { it.artists }
                        .mapNotNull { it.id?.takeIf(::isJellyfinItemId) }
                        .distinct()
                        .take(SIMILAR_SHELVES)
                        .map { async { similarSection(it) } }
                        .toList()
                HomePageData(
                    sections =
                        listOfNotNull(
                            section(getString(Res.string.recently_played), recentlyPlayed.await(), listStyle = true),
                            section(getString(Res.string.jellyfin_recently_added), recentlyAdded.await(), browseId = BROWSE_RECENT_ALBUMS),
                            section(getString(Res.string.jellyfin_most_played), mostPlayed.await(), listStyle = true),
                            section(getString(Res.string.jellyfin_rediscover), rediscover.await(), browseId = BROWSE_ALL_ALBUMS),
                            section(getString(Res.string.artists), artists.await(), browseId = BROWSE_ALL_ARTISTS),
                            section(getString(Res.string.genres), genres.await(), browseId = BROWSE_GENRES),
                            section(getString(Res.string.new_releases), newReleases.await(), browseId = BROWSE_NEW_RELEASES),
                        ) + similar.awaitAll().filterNotNull(),
                )
            }
        }
    }

    /**
     * Artists similar to one the user played recently. Upstream turns a home section whose browse id starts with
     * "FEmusic_similar" into a "Similar to <title>" shelf, so the section carries the artist's name as its title.
     */
    private suspend fun similarSection(artistId: String): HomeSection? =
        orDefault(null) {
            coroutineScope {
                val artist = async { mapper.toArtist(item(artistId)) }
                val similar = similarArtists(artistId, SHELF_SIZE)
                if (similar.isEmpty()) return@coroutineScope null
                val source = artist.await()
                HomeSection(
                    title = source.title,
                    items = similar,
                    browseId = BROWSE_SIMILAR_PREFIX + artistId,
                    headerBrowseId = artistId,
                    thumbnail = source.thumbnail,
                )
            }
        }

    private suspend fun similarArtists(
        artistId: String,
        limit: Int,
    ): List<ArtistItem> =
        api
            .get<JellyfinItemsResult>("Artists/$artistId/Similar", mapOf("userId" to api.userId, "limit" to limit))
            .items
            .map(mapper::toArtist)

    private fun section(
        title: String,
        items: List<YTItem>,
        listStyle: Boolean = false,
        browseId: String? = null,
    ): HomeSection? =
        items.takeIf { it.isNotEmpty() }?.let {
            HomeSection(
                title = title,
                items = it,
                browseId = browseId,
                isListStyle = listStyle,
                numItemsPerColumn = if (listStyle) LIST_ROWS else null,
            )
        }

    override suspend fun getHomeSectionsContinuation(
        token: String,
        isPersonal: Boolean,
        loadAllPages: Boolean,
        visitorData: String?,
    ): Pair<List<HomeSection>, String?> = emptyList<HomeSection>() to null

    override fun browseUsesLogin(browseId: String?): Boolean = false

    override suspend fun getBrowsePageData(
        browseId: String,
        params: String?,
        title: String?,
        loadAllPages: Boolean,
    ): BrowsePageData =
        whenSignedIn(BrowsePageData(title = title)) {
            when (browseId) {
                BROWSE_ALL_ALBUMS -> {
                    pagedBrowsePage(getString(Res.string.jellyfin_all_albums), BrowseList.ALBUMS)
                }

                BROWSE_RECENT_ALBUMS -> {
                    pagedBrowsePage(getString(Res.string.jellyfin_recently_added), BrowseList.RECENT_ALBUMS)
                }

                BROWSE_ALL_ARTISTS -> {
                    pagedBrowsePage(getString(Res.string.jellyfin_all_artists), BrowseList.ARTISTS)
                }

                BROWSE_NEW_RELEASES -> {
                    pagedBrowsePage(getString(Res.string.new_releases), BrowseList.NEW_RELEASES)
                }

                BROWSE_GENRES -> {
                    val name = getString(Res.string.genres)
                    BrowsePageData(name, listOfNotNull(section(name, genres(mapOf("sortBy" to "SortName")))))
                }

                else -> {
                    browseId.removePrefix(GENRE_PREFIX).takeIf { it != browseId }?.let { genrePage(it, title) }
                        ?: browseId.removePrefix(BROWSE_SIMILAR_PREFIX).takeIf { it != browseId }?.let { similarPage(it, title) }
                        ?: BrowsePageData(title = title)
                }
            }
        }

    private suspend fun similarPage(
        artistId: String,
        title: String?,
    ): BrowsePageData {
        val name = title ?: getString(Res.string.similar_to)
        return BrowsePageData(name, listOfNotNull(section(name, similarArtists(artistId, BROWSE_PAGE_SIZE))))
    }

    private suspend fun genres(params: Map<String, Any?>): List<BrowseItem> =
        api
            .get<JellyfinItemsResult>(
                "Genres",
                mapOf("userId" to api.userId, "includeItemTypes" to JellyfinTypes.ALBUM, "enableTotalRecordCount" to false) + params,
            ).items
            .map { BrowseItem(id = GENRE_PREFIX + it.id, title = it.name.orEmpty(), thumbnail = mapper.primaryImage(it)) }

    private suspend fun genrePage(
        genreId: String,
        title: String?,
    ): BrowsePageData =
        coroutineScope {
            val genre = mapOf("genreIds" to genreId)
            val topSongs =
                async { songs(genre + mapOf("sortBy" to "PlayCount,SortName", "sortOrder" to "Descending", "limit" to SHELF_SIZE)) }
            val albums = async { albums(genre + mapOf("sortBy" to "SortName")) }
            val artists =
                async {
                    api
                        .get<JellyfinItemsResult>(
                            "Artists",
                            mapOf("userId" to api.userId, "fields" to JELLYFIN_ITEM_FIELDS, "sortBy" to "SortName") + genre,
                        ).items
                        .map(mapper::toArtist)
                }
            BrowsePageData(
                title = title,
                sections =
                    listOfNotNull(
                        section(getString(Res.string.jellyfin_top_songs), topSongs.await(), listStyle = true),
                        section(getString(Res.string.albums), albums.await()),
                        section(getString(Res.string.artists), artists.await()),
                    ),
            )
        }

    /** The long library lists, loaded a page at a time as the browse screen scrolls. */
    private enum class BrowseList(
        val params: Map<String, Any?>,
    ) {
        ALBUMS(mapOf("includeItemTypes" to JellyfinTypes.ALBUM, "sortBy" to "SortName")),
        RECENT_ALBUMS(mapOf("includeItemTypes" to JellyfinTypes.ALBUM, "sortBy" to "DateCreated", "sortOrder" to "Descending")),
        NEW_RELEASES(
            mapOf(
                "includeItemTypes" to JellyfinTypes.ALBUM,
                "sortBy" to "PremiereDate,ProductionYear,SortName",
                "sortOrder" to "Descending",
            ),
        ),
        ARTISTS(mapOf("includeItemTypes" to JellyfinTypes.ARTIST, "sortBy" to "SortName")),
    }

    private suspend fun browseListPage(
        list: BrowseList,
        start: Int,
    ): YouTubeDataPage<YTItem> {
        val result = items(list.params + mapOf("startIndex" to start, "limit" to BROWSE_PAGE_SIZE))
        val next = start + result.items.size
        return YouTubeDataPage(
            result.items.mapNotNull(mapper::toItem),
            "$BROWSE_PAGE_PREFIX${list.name}:$next".takeIf { result.items.isNotEmpty() && next < result.totalRecordCount },
        )
    }

    private suspend fun pagedBrowsePage(
        name: String,
        list: BrowseList,
    ): BrowsePageData {
        val first = browseListPage(list, start = 0)
        return BrowsePageData(name, listOfNotNull(section(name, first.items)?.copy(continuation = first.continuation)))
    }

    override suspend fun getBrowseShelfContinuation(
        token: String,
        setLogin: Boolean,
        visitorData: String?,
    ): YouTubeDataPage<YTItem> {
        val (list, start) =
            token
                .removePrefix(BROWSE_PAGE_PREFIX)
                .takeIf { it != token }
                ?.split(':')
                ?.takeIf { it.size == 2 }
                ?: return YouTubeDataPage(emptyList(), null)
        val browseList = BrowseList.entries.firstOrNull { it.name == list } ?: return YouTubeDataPage(emptyList(), null)
        return browseListPage(browseList, start.toIntOrNull() ?: return YouTubeDataPage(emptyList(), null))
    }

    // Search

    private fun SearchFilter.jellyfinType(): String? =
        when (this) {
            SearchFilter.SONG -> JellyfinTypes.AUDIO
            SearchFilter.ALBUM -> JellyfinTypes.ALBUM
            SearchFilter.ARTIST -> JellyfinTypes.ARTIST
            SearchFilter.FEATURED_PLAYLIST, SearchFilter.COMMUNITY_PLAYLIST -> JellyfinTypes.PLAYLIST
            else -> null
        }

    private suspend fun searchItems(
        query: String,
        type: String,
        limit: Int,
        startIndex: Int = 0,
    ): JellyfinItemsResult = items(mapOf("searchTerm" to query, "includeItemTypes" to type, "limit" to limit, "startIndex" to startIndex))

    override suspend fun search(
        query: String,
        recordSearchHistory: Boolean,
    ): List<YTItem> = getSearchSummary(query).summaries.flatMap { it.items }

    override suspend fun getSearchSummary(
        query: String,
        recordSearchHistory: Boolean,
    ): SearchSummaryPage =
        try {
            coroutineScope {
                val types =
                    listOf(
                        JellyfinTypes.AUDIO to Res.string.songs,
                        JellyfinTypes.ALBUM to Res.string.albums,
                        JellyfinTypes.ARTIST to Res.string.artists,
                        JellyfinTypes.PLAYLIST to Res.string.playlists,
                    ).map { (type, title) -> async { title to searchItems(query, type, SUMMARY_SIZE).items.mapNotNull(mapper::toItem) } }
                SearchSummaryPage(
                    types.map { it.await() }.filter { it.second.isNotEmpty() }.map { (title, items) ->
                        SearchSummary(getString(title), items)
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin search failed", e)
            SearchSummaryPage(emptyList(), onlineSearchFailed = true, onlineSearchError = e.toYouTubeRequestError())
        }

    override suspend fun searchFiltered(
        query: String,
        filter: SearchFilter,
        continuation: String?,
        recordSearchHistory: Boolean,
        allowOfflineFallback: Boolean,
        applyContentFilters: Boolean,
    ): SearchResultPage {
        val type = filter.jellyfinType() ?: return SearchResultPage(emptyList())
        val start = continuation?.toIntOrNull() ?: 0
        return try {
            val result = searchItems(query, type, SEARCH_PAGE_SIZE, start)
            val next = start + result.items.size
            SearchResultPage(
                items = result.items.mapNotNull(mapper::toItem),
                continuation = next.takeIf { result.items.isNotEmpty() && it < result.totalRecordCount }?.toString(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin search failed", e)
            SearchResultPage(emptyList(), onlineSearchFailed = true, onlineSearchError = e.toYouTubeRequestError())
        }
    }

    /**
     * Jellyfin's searchTerm matches item names only, so upstream's "title artist album" import query finds nothing.
     * Imports search the title alone and leave the artist to `bestTrackMatch`; the second query drops a trailing
     * "(feat. …)", "[Remastered]", "feat. …" or " - 2011 Remaster" that the server's copy may not carry. A row with
     * only an item link gets one blank query, so the import still looks the id up first and then finds nothing.
     */
    internal fun importSearchQueries(track: CsvTrack): List<String> {
        if (PlaylistImportManager.resolutionSearchQuery(track) == null) return emptyList()
        val title = track.title.trim()
        return listOf(title, title.replace(IMPORT_TITLE_SUFFIX, "").withoutVersionLabels())
            .filter(String::isNotBlank)
            .distinct()
            .ifEmpty { listOfNotNull(track.videoId?.let { "" }) }
    }

    /** Unlike [searchFiltered], this throws on server errors so the import retries instead of reporting no match. */
    internal suspend fun importCandidates(query: String): List<SongItem> =
        if (query.isBlank()) emptyList() else songs(mapOf("searchTerm" to query, "limit" to IMPORT_CANDIDATE_LIMIT))

    override suspend fun getSearchSuggestions(query: String): SearchSuggestions? =
        orDefault(null) {
            val hits =
                items(
                    mapOf(
                        "searchTerm" to query,
                        "includeItemTypes" to listOf(JellyfinTypes.AUDIO, JellyfinTypes.ALBUM, JellyfinTypes.ARTIST).joinToString(","),
                        "limit" to SUGGESTION_SIZE,
                    ),
                ).items
            SearchSuggestions(queries = emptyList(), recommendedItems = hits.mapNotNull(mapper::toItem))
        }

    override suspend fun getSearchHistory(): List<YouTubeSearchHistoryEntry>? = null

    override suspend fun getSearchHistory(session: InnerTube.SessionSnapshot): List<YouTubeSearchHistoryEntry>? = null

    override suspend fun removeSearchHistoryItems(feedbackTokens: List<String>) = Unit

    override suspend fun removeSearchHistoryItems(
        feedbackTokens: List<String>,
        session: InnerTube.SessionSnapshot,
    ) = Unit

    override suspend fun clearSearchHistory(
        initialFeedbackTokens: List<String>,
        onProgress: (Int) -> Unit,
    ) = Unit

    // Songs

    // Imported CSV files can carry YouTube video ids; those fall back to a search without asking the server.
    override suspend fun getSongMetadata(videoId: String): SongItem? =
        if (!isJellyfinItemId(videoId)) null else orDefault(null) { mapper.toSong(item(videoId)) }

    override suspend fun getSongsMetadata(videoIds: List<String>): List<SongItem> =
        orDefault(emptyList()) {
            videoIds.distinct().chunked(METADATA_BATCH).flatMap { ids ->
                items(mapOf("ids" to ids.joinToString(",") { it.jellyfinId() })).items.map(mapper::toSong)
            }
        }

    override suspend fun resolveSongAlbum(song: SongItem): AlbumTiny? = song.album ?: getSongMetadata(song.id)?.album

    override suspend fun getSongPlayerInformation(videoId: String): SongPlayerInformation? =
        getSongMetadata(videoId)?.let { song ->
            SongPlayerInformation(
                title = song.title,
                artist = song.artists.joinToString { it.name },
                thumbnail = song.thumbnail,
                durationSeconds = song.duration,
            )
        }

    override suspend fun getSongWatchInformation(
        videoId: String,
        languageTag: String,
    ): SongWatchInformation? = null

    override suspend fun getMusicVideoCounterpart(
        videoId: String,
        params: String?,
    ): MusicVideoCounterpart? = null

    override fun clearCounterpartCache() = Unit

    override fun evictCounterpartCache(videoId: String) = Unit

    private suspend fun setFavorite(
        id: String,
        favorite: Boolean,
    ): Boolean =
        orDefault(false) {
            val path = "UserFavoriteItems/${id.jellyfinId()}"
            val params = mapOf("userId" to api.userId)
            if (favorite) api.post(path, params) else api.delete(path, params)
            true
        }

    override suspend fun likeVideo(videoId: String): Boolean = setFavorite(videoId, true)

    override suspend fun unlikeVideo(videoId: String): Boolean = setFavorite(videoId, false)

    override suspend fun likeVideos(
        videoIds: List<String>,
        onLiked: suspend (String) -> Unit,
    ): LikeBatchResult {
        if (!api.isLoggedIn) return LikeBatchResult(authenticated = false, succeededIds = emptyList())
        val succeeded = videoIds.filter { id -> setFavorite(id, true).also { if (it) onLiked(id) } }
        return LikeBatchResult(authenticated = true, succeededIds = succeeded)
    }

    // Jellyfin has no dislikes; report success so the local vote is not retried forever.
    override suspend fun dislikeVideo(videoId: String): Boolean = true

    // Albums

    override suspend fun getAlbum(
        albumId: String,
        loadAllPages: Boolean,
        applyContentFilters: Boolean,
    ): AlbumPage? {
        if (!PlaybackNetworkStateStore.current.connected) return offlineAlbum(albumId)
        return try {
            whenSignedIn(null) { onlineAlbum(albumId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin album load failed", e)
            offlineAlbum(albumId)
        }
    }

    private suspend fun onlineAlbum(albumId: String): AlbumPage =
        coroutineScope {
            val albumInfo = async { item(albumId) }
            val tracks =
                async { songs(mapOf("parentId" to albumId.jellyfinId(), "sortBy" to "ParentIndexNumber,IndexNumber,SortName")) }
            val album = mapper.toAlbum(albumInfo.await())
            val songs = tracks.await().map { it.copy(totalTrackCount = it.totalTrackCount ?: album.songCount) }
            val moreFromArtist =
                album.artists
                    .firstOrNull()
                    ?.id
                    ?.let { artistId ->
                        albums(mapOf("albumArtistIds" to artistId, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending"))
                            .filterNot { it.id == album.id }
                    }.orEmpty()
            val page = playlistPage(mapper.toPlaylistHeader(album), songs, album = album)
            AlbumPage(album, songs, artistAlbums = moreFromArtist, description = albumInfo.await().overview, playlistPage = page)
                .also { database()?.storeAlbumPage(it, hasHeaderMetadata = true) }
        }

    /** The album as stored on this device, with only the songs that play offline, as upstream shows albums offline. */
    private suspend fun offlineAlbum(albumId: String): AlbumPage? =
        database()?.loadOfflineAlbum(albumId.jellyfinId(), offlineSongIds())?.let { page ->
            page.copy(
                playlistPage =
                    page.playlistPage ?: playlistPage(mapper.toPlaylistHeader(page.album), page.songs, page.album, isOffline = true),
            )
        }

    private suspend fun offlineSongIds(): Set<String>? = KoinPlatform.getKoinOrNull()?.getOrNull<OfflineSongAvailability>()?.songIds()

    override fun getAlbumPages(
        albumId: String,
        loadAllPages: Boolean,
        applyContentFilters: Boolean,
    ): Flow<AlbumPage> = flow { getAlbum(albumId)?.let { emit(it) } }

    override suspend fun getAlbumPlaybackPage(albumId: String): PlaylistPage? = getAlbum(albumId)?.playlistPage

    override suspend fun getAlbumVideoPage(albumId: String): AlbumPage? = null

    override suspend fun saveAlbumToLibrary(albumId: String): AlbumItem {
        check(setFavorite(albumId, true)) { "Could not favourite album $albumId" }
        return mapper.toAlbum(item(albumId))
    }

    override suspend fun getAlbumYear(albumId: String): Int? = orDefault(null) { item(albumId).productionYear }

    // Artists

    override suspend fun getArtist(channelId: String): ArtistPageResult {
        val id = channelId.jellyfinId()
        val offline = suspend { database()?.loadOfflineArtist(id, offlineSongIds()) }
        if (!PlaybackNetworkStateStore.current.connected) offline()?.let { return it }
        return try {
            onlineArtist(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin artist load failed", e)
            offline() ?: throw e
        }
    }

    private suspend fun onlineArtist(id: String): ArtistPageResult =
        coroutineScope {
            val artist = async { mapper.toArtist(api.get("Items/$id", mapOf("userId" to api.userId, "fields" to JELLYFIN_ITEM_FIELDS))) }
            val topSongs =
                async {
                    songs(
                        mapOf("artistIds" to id, "sortBy" to "PlayCount,SortName", "sortOrder" to "Descending", "limit" to SHELF_SIZE),
                    )
                }
            val albums =
                async { albums(mapOf("albumArtistIds" to id, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending")) }
            val appearsOn =
                async { albums(mapOf("contributingArtistIds" to id, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending")) }
            val similar =
                async {
                    orDefault(emptyList()) { similarArtists(id, SHELF_SIZE) }
                }
            val ownAlbums = albums.await()
            val ownAlbumIds = ownAlbums.mapTo(mutableSetOf()) { it.id }
            val sections = linkedMapOf<String, List<YTItem>>("header" to listOf(artist.await()))
            topSongs.await().takeIf { it.isNotEmpty() }?.let { sections[getString(Res.string.jellyfin_top_songs)] = it }
            ownAlbums.takeIf { it.isNotEmpty() }?.let { sections[getString(Res.string.albums)] = it }
            appearsOn.await().filterNot { it.id in ownAlbumIds }.takeIf { it.isNotEmpty() }?.let {
                sections[getString(Res.string.jellyfin_appears_on)] = it
            }
            similar.await().takeIf { it.isNotEmpty() }?.let { sections[getString(Res.string.jellyfin_similar_artists)] = it }
            ArtistPageResult(sections)
        }

    override suspend fun getArtistSongs(
        channelId: String,
        page: ArtistPageResult?,
        onFailure: suspend () -> Unit,
    ): List<SongItem> =
        try {
            songs(mapOf("artistIds" to channelId.jellyfinId(), "sortBy" to "ProductionYear,Album,ParentIndexNumber,IndexNumber"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin artist songs failed", e)
            onFailure()
            emptyList()
        }

    override suspend fun fetchArtistThumbnail(browseId: String): String? = orDefault(null) { mapper.primaryImage(item(browseId)) }

    override suspend fun subscribeChannel(
        channelId: String,
        subscribe: Boolean,
    ): Boolean = setFavorite(channelId, subscribe)

    // Radio

    override suspend fun startRadio(videoId: String): List<SongItem> =
        orDefault(emptyList()) {
            instantMix(videoId).filterNot {
                it.id ==
                    videoId
            }
        }

    override suspend fun startRadioQueue(
        videoId: String,
        classic: Boolean,
    ): RadioQueuePage = radioPage(videoId, videoId)

    override suspend fun startRadioQueue(
        videoId: String,
        playlistId: String?,
        params: String?,
    ): RadioQueuePage = radioPage(playlistId?.takeUnless { it.isMixId() }?.jellyfinId() ?: videoId, videoId)

    // Instant mixes have no paging; continuing mixes again from the last song, and the queue drops repeats.
    override suspend fun continueRadioQueue(continuation: String): RadioQueuePage = radioPage(continuation, continuation)

    private suspend fun radioPage(
        seedId: String,
        currentId: String,
    ): RadioQueuePage =
        orDefault(RadioQueuePage(emptyList(), emptyList())) {
            val songs = instantMix(seedId).filterNot { it.id == currentId }
            RadioQueuePage(songs, chips = emptyList(), continuation = songs.lastOrNull()?.id)
        }

    override suspend fun startArtistRadio(channelId: String): List<SongItem> = orDefault(emptyList()) { instantMix(channelId) }

    // Playlists

    private fun JellyfinMapper.toPlaylistHeader(album: AlbumItem): PlaylistItem =
        PlaylistItem(id = album.id, title = album.title, thumbnail = album.thumbnail, author = album.artists.firstOrNull()?.name)

    private fun playlistPage(
        header: PlaylistItem,
        songs: List<SongItem>,
        album: AlbumItem? = null,
        isOffline: Boolean = false,
    ): PlaylistPage =
        PlaylistPage(
            sections = linkedMapOf("header" to listOf(header), TRACKS_SECTION to songs),
            pending = emptyList(),
            seen = emptySet(),
            session = GlobalYouTube.innerTube.sessionSnapshot(),
            album = album,
            isOffline = isOffline,
        )

    /**
     * One entry of a playlist as the server stores it. Jellyfin identifies an entry by its item id, so a song added twice
     * has two entries with the same id; [key] tells them apart in the order they appear (the first keeps the bare id).
     */
    private data class PlaylistEntry(
        val item: JellyfinItem,
        val key: String,
    )

    private suspend fun playlistEntries(playlistId: String): List<PlaylistEntry> {
        val seen = mutableMapOf<String, Int>()
        return api
            .get<JellyfinItemsResult>(
                "Playlists/${playlistId.jellyfinId()}/Items",
                mapOf("userId" to api.userId, "fields" to JELLYFIN_ITEM_FIELDS),
            ).items
            .map { item ->
                val entryId = item.playlistItemId ?: item.id
                val copy = seen[entryId] ?: 0
                seen[entryId] = copy + 1
                PlaylistEntry(item, if (copy == 0) entryId else "$entryId$DUPLICATE_ENTRY_SEPARATOR$copy")
            }
    }

    // Playlists can hold videos and other media; only the songs are shown, but edits keep the rest in place.
    private fun List<PlaylistEntry>.songs(): List<SongItem> =
        filter { it.item.type == JellyfinTypes.AUDIO }.map { mapper.toSong(it.item).copy(playlistSetVideoId = it.key) }

    @Serializable
    private data class PlaylistAccess(
        @SerialName("Shares") val shares: List<PlaylistShare> = emptyList(),
    )

    @Serializable
    private data class PlaylistShare(
        @SerialName("UserId") val userId: String,
        @SerialName("CanEdit") val canEdit: Boolean = false,
    )

    /** Owners can delete their playlists; other users can edit one when its owner shared it with them as an editor. */
    private suspend fun canEditPlaylist(info: JellyfinItem): Boolean {
        if (info.canDelete == true) return true
        val access =
            try {
                api.get<PlaylistAccess>("Playlists/${info.id}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "Jellyfin playlist access lookup failed", e)
                return false
            }
        return access.shares.any { it.canEdit && it.userId.equals(api.userId, ignoreCase = true) }
    }

    /**
     * Favourites in the order this device liked them. Jellyfin keeps no date for a favourite, so songs the app has not
     * seen yet come first, newest in the library first, and the rest keep the local order.
     */
    private suspend fun likedSongs(): List<SongItem> {
        val favourites = songs(mapOf("filters" to "IsFavorite", "sortBy" to "DateCreated", "sortOrder" to "Descending"))
        val localOrder =
            SongLikeState.likedSongs.value
                .withIndex()
                .associate { (index, song) -> song.id to index }
        val (known, unseen) = favourites.partition { it.id in localOrder }
        return unseen + known.sortedBy { localOrder.getValue(it.id) }
    }

    private suspend fun loadPlaylistPage(
        playlistId: String,
        allowOfflineFallback: Boolean = true,
    ): PlaylistPage {
        if (playlistId.isLikedPlaylistId()) {
            return playlistPage(PlaylistItem(id = LIKED_PLAYLIST_ID, title = "", thumbnail = null), likedSongs())
        }
        if (playlistId.isMixId()) {
            val seed = playlistId.removePrefix("VL").removePrefix(MIX_PREFIX)
            return playlistPage(PlaylistItem(id = playlistId, title = "", thumbnail = null), instantMix(seed))
        }
        if (allowOfflineFallback && !PlaybackNetworkStateStore.current.connected) offlinePlaylist(playlistId)?.let { return it }
        return try {
            onlinePlaylistPage(playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!allowOfflineFallback) throw e
            Logger.w(TAG, "Jellyfin playlist load failed", e)
            offlinePlaylist(playlistId) ?: throw e
        }
    }

    private suspend fun onlinePlaylistPage(playlistId: String): PlaylistPage {
        val info = item(playlistId)
        if (info.type == JellyfinTypes.ALBUM) return requireNotNull(onlineAlbum(playlistId).playlistPage)
        return coroutineScope {
            val entries = async { playlistEntries(playlistId) }
            val editable = async { canEditPlaylist(info) }
            playlistPage(mapper.toPlaylist(info).copy(isEditable = editable.await()), entries.await().songs())
        }
    }

    /** The playlist or album as stored on this device, with only the songs that play offline. */
    private suspend fun offlinePlaylist(playlistId: String): PlaylistPage? =
        database()?.loadOfflinePlaylist(playlistId.jellyfinId(), offlineSongIds())?.let { sections ->
            PlaylistPage(sections, emptyList(), emptySet(), GlobalYouTube.innerTube.sessionSnapshot(), isOffline = true)
        } ?: offlineAlbum(playlistId)?.playlistPage

    override suspend fun getPlaylist(
        playlistId: String,
        applyContentFilters: Boolean,
        allowOfflineFallback: Boolean,
    ): Map<String, List<YTItem>> = getPlaylistResult(playlistId, applyContentFilters, allowOfflineFallback).getOrDefault(emptyMap())

    override suspend fun getPlaylistResult(
        playlistId: String,
        applyContentFilters: Boolean,
        allowOfflineFallback: Boolean,
    ): Result<Map<String, List<YTItem>>> =
        try {
            Result.success(whenSignedIn(emptyMap()) { loadPlaylistPage(playlistId, allowOfflineFallback).sections })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin playlist load failed", e)
            Result.failure(e)
        }

    override suspend fun getPlaylistPageData(
        playlistId: String,
        applyContentFilters: Boolean,
    ): PlaylistPage = loadPlaylistPage(playlistId)

    override suspend fun getPlaylistPlaybackPage(playlistId: String): PlaylistPage = loadPlaylistPage(playlistId)

    override suspend fun getPlaylistSuggestions(
        playlistId: String,
        previous: YouTubeRepository.PlaylistSuggestions?,
    ): YouTubeRepository.PlaylistSuggestions? = null

    override fun getPlaylistPages(
        playlistId: String,
        applyContentFilters: Boolean,
    ): Flow<PlaylistPage> = flow { emit(loadPlaylistPage(playlistId)) }

    // Jellyfin returns whole playlists, so pages never continue.
    override suspend fun completePlaylistPage(
        initial: PlaylistPage,
        applyContentFilters: Boolean,
    ): PlaylistPage = initial

    override suspend fun continuePlaylistPage(
        page: PlaylistPage,
        applyContentFilters: Boolean,
    ): PlaylistPage = page

    override suspend fun playlistSongIds(
        playlistId: String,
        allowOfflineFallback: Boolean,
        refresh: Boolean,
    ): Set<String> = loadPlaylistPage(playlistId, allowOfflineFallback).songs.mapTo(mutableSetOf()) { it.id }

    override suspend fun playlistContainsSong(
        playlistId: String,
        videoId: String,
        allowOfflineFallback: Boolean,
    ): Boolean = videoId in playlistSongIds(playlistId, allowOfflineFallback)

    override suspend fun resolveMissingPlaylistCounts(
        items: List<YTItem>,
        onResolved: suspend (PlaylistItem) -> Unit,
    ): List<YTItem> = items

    override fun canManagePlaylists(): Boolean = api.isLoggedIn

    /**
     * No defaults: the client's JSON leaves out properties at their default value, and the server's own defaults differ.
     * Jellyfin makes a playlist public unless the request says otherwise; its web client makes them private.
     */
    @Serializable
    private data class CreatePlaylist(
        @SerialName("Name") val name: String,
        @SerialName("UserId") val userId: String,
        @SerialName("MediaType") val mediaType: String,
        @SerialName("IsPublic") val isPublic: Boolean,
    )

    @Serializable
    private data class CreatedPlaylist(
        @SerialName("Id") val id: String,
    )

    @Serializable
    private data class UpdatePlaylist(
        @SerialName("Name") val name: String,
    )

    @Serializable
    private data class UpdatePlaylistEntries(
        @SerialName("Ids") val ids: List<String>,
    )

    /** Replaces the playlist's entries, in order and with duplicates, for edits the per-entry endpoints can't target. */
    private suspend fun rewritePlaylist(
        playlistId: String,
        entries: List<PlaylistEntry>,
    ) {
        api.postJson("Playlists/${playlistId.jellyfinId()}", UpdatePlaylistEntries(entries.map { it.item.id }))
    }

    private fun List<PlaylistEntry>.hasCopies(key: String): Boolean {
        val entryId = key.substringBefore(DUPLICATE_ENTRY_SEPARATOR)
        return count { (it.item.playlistItemId ?: it.item.id) == entryId } > 1
    }

    override suspend fun createPlaylist(title: String): Result<String> =
        try {
            val request = CreatePlaylist(title, api.userId, mediaType = "Audio", isPublic = false)
            Result.success(api.postJsonForResult<CreatePlaylist, CreatedPlaylist>("Playlists", request).id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin playlist create failed", e)
            Result.failure(e)
        }

    override suspend fun renamePlaylist(
        playlistId: String,
        title: String,
    ): Result<Unit> = result { api.postJson("Playlists/${playlistId.jellyfinId()}", UpdatePlaylist(title)) }

    // Jellyfin keeps the description as the item's Overview. Only the metadata editor can change it, and that endpoint
    // replaces every field, so the whole item goes back with only the Overview changed.
    override suspend fun setPlaylistDescription(
        playlistId: String,
        description: String,
    ): Result<Unit> =
        result {
            if (!api.isAdministrator) throw JellyfinAdminRequiredException()
            val path = "Items/${playlistId.jellyfinId()}"
            val item = api.get<JsonObject>(path, mapOf("userId" to api.userId))
            api.postJson(path, JsonObject(item + ("Overview" to JsonPrimitive(description.ifEmpty { null }))))
        }

    override suspend fun setPlaylistThumbnail(
        playlistId: String,
        image: ByteArray,
    ): Result<String?> =
        imageResult(playlistId) { path ->
            val type = imageContentType(image) ?: throw IllegalArgumentException("Unsupported playlist cover image format")
            api.postText(path, image.toBase64(), type)
        }

    override suspend fun removePlaylistThumbnail(playlistId: String): Result<String?> = imageResult(playlistId) { api.delete(it) }

    /** Changes the playlist's primary image and returns the cover the server shows now, so the page refreshes. */
    private suspend fun imageResult(
        playlistId: String,
        change: suspend (path: String) -> Unit,
    ): Result<String?> =
        try {
            if (!api.isAdministrator) throw JellyfinAdminRequiredException()
            change("Items/${playlistId.jellyfinId()}/Images/Primary")
            Result.success(mapper.primaryImage(item(playlistId)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin playlist cover update failed", e)
            Result.failure(e)
        }

    private fun imageContentType(image: ByteArray): ContentType? {
        fun startsWith(vararg bytes: Int) = image.size >= bytes.size && bytes.indices.all { image[it] == bytes[it].toByte() }
        return when {
            startsWith(0xFF, 0xD8, 0xFF) -> ContentType.Image.JPEG

            startsWith(0x89, 0x50, 0x4E, 0x47) -> ContentType.Image.PNG

            startsWith(0x47, 0x49, 0x46, 0x38) -> ContentType.Image.GIF

            image.size >= 12 && image.decodeToString(
                0,
                4,
            ) == "RIFF" && image.decodeToString(8, 12) == "WEBP" -> ContentType("image", "webp")

            else -> null
        }
    }

    override suspend fun deletePlaylist(playlistId: String): Result<Unit> = result { api.delete("Items/${playlistId.jellyfinId()}") }

    // Albums are saved through their playlist id; for Jellyfin that is a favourite on the album or playlist.
    override suspend fun setPlaylistSaved(
        playlistId: String,
        saved: Boolean,
    ): Result<Unit> = result { check(setFavorite(playlistId, saved)) { "Jellyfin favourite update failed" } }

    override suspend fun addToPlaylist(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<Unit> =
        result {
            if (!allowDuplicate && playlistContainsSong(playlistId, videoId, allowOfflineFallback = false)) {
                throw PlaylistSongAlreadyPresentException()
            }
            api.post("Playlists/${playlistId.jellyfinId()}/Items", mapOf("ids" to videoId, "userId" to api.userId))
        }

    override suspend fun addPlaylistToPlaylist(
        playlistId: String,
        sourcePlaylistId: String,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<Unit> =
        result {
            val ids = loadPlaylistPage(sourcePlaylistId).songs.map { it.id }
            ids.chunked(ADD_BATCH).forEach { batch ->
                api.post("Playlists/${playlistId.jellyfinId()}/Items", mapOf("ids" to batch.joinToString(","), "userId" to api.userId))
            }
        }

    // The server holds no cache to consult, so the background save reads membership from the database.
    override fun cachedPlaylistMembership(
        playlistId: String,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): CachedPlaylistMembership? = null

    // A Jellyfin session never changes account in place: signing out restarts the app.
    override fun checkPlaylistSession(session: YouTubeRepository.PlaybackTrackingSession) = Unit

    override suspend fun playlistSongCounts(playlistId: String): Map<String, Int> =
        playlistEntries(playlistId).filter { it.item.type == JellyfinTypes.AUDIO }.groupingBy { it.item.id }.eachCount()

    override suspend fun addToPlaylistLocked(
        playlistId: String,
        videoId: String,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<String?> = addToPlaylist(playlistId, videoId, allowDuplicate, notifyChange, session).map { appendedEntryKey(playlistId, videoId) }

    // Jellyfin's add returns no entry id. It appends, so the new entry is the last one; reading it back lets the stored row
    // be removed or moved without a refresh. The add already succeeded, so a failed read only leaves the id unknown.
    private suspend fun appendedEntryKey(
        playlistId: String,
        songId: String,
    ): String? =
        try {
            playlistEntries(playlistId).lastOrNull()?.takeIf { it.item.id == songId }?.key
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin playlist entry lookup failed", e)
            null
        }

    override suspend fun addPlaylistBatchLocked(
        playlistId: String,
        videoIds: List<String>,
        allowDuplicate: Boolean,
        notifyChange: Boolean,
        session: YouTubeRepository.PlaybackTrackingSession,
    ): Result<List<String>> =
        result {
            if (!allowDuplicate) {
                val present = playlistSongCounts(playlistId)
                if (videoIds.any { it in present }) throw PlaylistSongAlreadyPresentException()
            }
            videoIds.chunked(ADD_BATCH).forEach { batch ->
                api.post("Playlists/${playlistId.jellyfinId()}/Items", mapOf("ids" to batch.joinToString(","), "userId" to api.userId))
            }
            if (notifyChange) PlaylistChanges.notifyChanged(playlistId)
        }.map { emptyList() } // Batch adds are saves and imports, which don't store entry ids, so they skip the read-back.

    // Pairs are (song id, entry key). Jellyfin's remove drops every copy of an entry and its move takes the first, so a
    // song in the playlist more than once is edited by rewriting the whole list.
    override suspend fun removePlaylistSongs(
        playlistId: String,
        songs: List<Pair<String, String>>,
    ): Result<Unit> =
        result {
            val entries = playlistEntries(playlistId)
            val removed = songs.mapTo(mutableSetOf()) { it.second }
            if (removed.none { entries.hasCopies(it) }) {
                api.delete("Playlists/${playlistId.jellyfinId()}/Items", mapOf("entryIds" to removed.joinToString(",")))
            } else {
                rewritePlaylist(playlistId, entries.filterNot { it.key in removed })
            }
        }

    override suspend fun movePlaylistSong(
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String?,
    ): Result<Unit> =
        result {
            val entries = playlistEntries(playlistId)
            val moving = entries.firstOrNull { it.key == setVideoId } ?: error("Playlist entry $setVideoId is gone")
            val others = entries.filterNot { it.key == setVideoId }
            val index = successorSetVideoId?.let { key -> others.indexOfFirst { it.key == key } }?.takeIf { it >= 0 } ?: others.size
            if (entries.hasCopies(setVideoId)) {
                rewritePlaylist(playlistId, others.toMutableList().apply { add(index, moving) })
            } else {
                api.post("Playlists/${playlistId.jellyfinId()}/Items/$setVideoId/Move/$index")
            }
        }

    // Library

    override suspend fun getCompleteLibraryItemsResult(force: Boolean): LibraryItemsResult {
        if (!api.isLoggedIn) return LibraryItemsResult(emptyList(), complete = false)
        return try {
            coroutineScope {
                val favorites =
                    async {
                        items(
                            mapOf(
                                "includeItemTypes" to listOf(JellyfinTypes.ALBUM, JellyfinTypes.ARTIST).joinToString(","),
                                "filters" to "IsFavorite",
                            ),
                        ).items.mapNotNull(mapper::toItem)
                    }
                val playlists = async { userPlaylists() }
                LibraryItemsResult(favorites.await() + playlists.await(), complete = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Jellyfin library load failed", e)
            LibraryItemsResult(emptyList(), complete = false)
        }
    }

    private suspend fun userPlaylists(): List<PlaylistItem> =
        items(
            mapOf("includeItemTypes" to JellyfinTypes.PLAYLIST, "sortBy" to "SortName"),
        ).items.mapNotNull(mapper::toItem).filterIsInstance<PlaylistItem>()

    override suspend fun getUserPlaylistsResult(): LibraryItemsResult =
        orDefault(LibraryItemsResult(emptyList(), complete = false)) { LibraryItemsResult(userPlaylists(), complete = true) }

    override suspend fun getLibraryUploadSongs(limit: Int?): List<SongItem> = emptyList()

    override suspend fun getLibraryUploadSongsResult(
        limit: Int?,
        force: Boolean,
    ): Result<List<SongItem>> = Result.success(emptyList())

    override suspend fun uploadSong(
        fileName: String,
        contentLength: Long,
        content: () -> ByteReadChannel,
    ): UploadSongResult = UploadSongResult(success = false, failure = UploadFailure.UNSUPPORTED_TYPE)

    override suspend fun awaitProcessedUpload(
        knownIds: Set<String>,
        onUpdate: (List<SongItem>) -> Unit,
    ): List<SongItem>? = null

    override suspend fun deleteUploadedSong(entityId: String): Boolean = false

    // Podcasts are a YouTube Music feature

    override suspend fun getPodcast(
        podcastId: String,
        initialPage: PodcastPage?,
    ): PodcastPage? = null

    override fun getPodcastPages(
        podcastId: String,
        savedEpisodes: List<EpisodeItem>,
        initialPage: PodcastPage?,
    ): Flow<PodcastPage> = emptyFlow()

    override fun podcastPageLoader(podcastId: String): (PodcastPage?) -> Flow<PodcastPage> = { emptyFlow() }

    override suspend fun getLatestPodcastEpisode(podcastId: String): EpisodeItem? = null

    override suspend fun getLibraryPodcasts(limit: Int?): List<PodcastItem> = emptyList()

    override suspend fun getLibraryPodcastsForSync(): List<PodcastItem> = emptyList()

    override suspend fun getSavedEpisodes(limit: Int?): List<EpisodeItem> = emptyList()

    override suspend fun getSavedEpisodesForSync(): List<EpisodeItem> = emptyList()

    override suspend fun getNewPodcastEpisodes(): List<SongItem> = emptyList()

    override suspend fun setPodcastSaved(
        podcastId: String,
        saved: Boolean,
    ): Boolean = false

    override suspend fun setEpisodeSavedWithToken(
        episodeId: String,
        saved: Boolean,
        playlistSetVideoId: String?,
    ): Result<String?> = Result.failure(UnsupportedOperationException("Podcasts are not available on Jellyfin"))

    override suspend fun markEpisodePlayed(
        feedbackToken: String,
        podcastId: String?,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Podcasts are not available on Jellyfin"))

    private fun database(): MusicDatabase? = KoinPlatform.getKoinOrNull()?.getOrNull<MusicDatabase>()

    companion object {
        private const val TAG = "JellyfinBackend"
        private const val HOME_BROWSE_ID = "FEmusic_home"
        const val BROWSE_ALL_ALBUMS = "jellyfin:albums"
        const val BROWSE_ALL_ARTISTS = "jellyfin:artists"
        const val BROWSE_RECENT_ALBUMS = "jellyfin:recent"

        /** Upstream renders a home section with this browse id as its genre shelf, so genres reuse it. */
        const val BROWSE_GENRES = "FEmusic_moods_and_genres"

        /** Albums by release date. Upstream fills its "New releases" shelf from the section with this browse id. */
        const val BROWSE_NEW_RELEASES = "FEmusic_new_releases"
        private const val BROWSE_SIMILAR_PREFIX = "FEmusic_similar:jellyfin:"
        private const val SIMILAR_SHELVES = 2
        private const val GENRE_PREFIX = "jellyfin:genre:"
        private const val BROWSE_PAGE_SIZE = 200
        private const val BROWSE_PAGE_PREFIX = "jellyfin:page:"
        private const val DUPLICATE_ENTRY_SEPARATOR = ":"
        private const val TRACKS_SECTION = "Tracks"
        private const val LIKED_PLAYLIST_ID = "LM"
        private const val MIX_PREFIX = "RDAMVM"
        private const val SHELF_SIZE = 20
        private const val METADATA_BATCH = 100
        private const val LIST_ROWS = 4
        private const val SUMMARY_SIZE = 6
        private const val SUGGESTION_SIZE = 5
        private const val SEARCH_PAGE_SIZE = 50

        // A title-only search for a common name ("Intro", "Home") can match many songs before the right artist's.
        private const val IMPORT_CANDIDATE_LIMIT = 200
        private val IMPORT_TITLE_SUFFIX = Regex("""\s*[(\[].*$|\s+(?:feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)
        private const val RADIO_SIZE = 50
        private const val ADD_BATCH = 100

        /** Callers add YouTube's "VL" browse prefix to playlist ids; Jellyfin ids are hex and never start with it. */
        internal fun String.jellyfinId(): String = removePrefix("VL")

        private fun String.isLikedPlaylistId(): Boolean = jellyfinId().let { it == "LM" || it.startsWith("LM:") }

        private fun String.isMixId(): Boolean = jellyfinId().startsWith(MIX_PREFIX)
    }
}
