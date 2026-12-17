package com.metrolist.shared.jellyfin.ui

import com.metrolist.shared.jellyfin.JellyfinFork
import com.metrolist.shared.ui.settings.SettingsPageId
import com.metrolist.shared.ui.settings.SettingsUiRegistry

/** Settings items and groups that only affect YouTube Music features. */
private val youTubeOnlySettingIds =
    setOf(
        // Content
        "switchYouTubeChannel",
        "contentLanguage",
        "contentCountry",
        "hideVideoSongs",
        "hideNonMusicalVideos",
        "hidePodcasts",
        "hidePlaylistRecommendations",
        "showUploaded",
        // Jellyfin marks nothing explicit, and the AI list names YouTube channels; Settings pins these off
        "hideExplicit",
        "explicitOnly",
        "blockAiArtists",
        // Appearance
        "showPlayerVideoButton",
        "playVideosInMiniPlayer",
        "musicVideoPlaybackEnabled",
        "musicVideoQuality",
        "youtubeCanvas",
        "youtubeCanvasQuality",
        "youtubeCanvasMode",
        // Playback
        "sponsorBlockEnabled",
        "songShareLink",
        "classicRecommendations",
        // Privacy
        "queueOfflineHistory",
    )

/** Pages that only serve YouTube: its link handlers, which Finlist doesn't register, and the YouTube playback benchmark. */
private val youTubeOnlyPageIds = setOf(SettingsPageId.SUPPORTED_LINKS, SettingsPageId.PLAYBACK_BENCHMARK)

internal fun SettingsUiRegistry.withoutYouTubeOnlySettings(): SettingsUiRegistry {
    if (JellyfinFork.youTubeFeatures) return this
    return copy(
        rootGroups = rootGroups.map { it.copy(pages = it.pages - youTubeOnlyPageIds) },
        pages =
            pages.filterNot { it.id in youTubeOnlyPageIds }.map { page ->
                page.copy(
                    groups =
                        page.groups.mapNotNull { group ->
                            if (group.id in youTubeOnlySettingIds) return@mapNotNull null
                            val items = group.items.filterNot { it.id in youTubeOnlySettingIds }
                            // Groups with custom content have no items to begin with; keep those.
                            group.copy(items = items).takeIf { items.isNotEmpty() || group.items.isEmpty() }
                        },
                )
            },
    )
}
