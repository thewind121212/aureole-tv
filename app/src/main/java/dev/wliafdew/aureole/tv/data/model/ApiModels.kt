package dev.wliafdew.aureole.tv.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class ApiErrorBody(
    val error: String = "",
    val code: String? = null,
)

@Serializable
data class RequestCodeBody(
    val login: String,
)

@Serializable
data class RequestCodeResponse(
    val sent: Boolean = true,
    @SerialName("resend_after_secs") val resendAfterSecs: Int = 30,
)

@Serializable
data class SignInBody(
    val login: String,
    val code: String,
    @SerialName("return_token") val returnToken: Boolean = true,
)

@Serializable
data class PermissionsDto(
    val granted: List<String> = emptyList(),
    @SerialName("max_quality") val maxQuality: String = "original",
)

@Serializable
data class UserResponse(
    val id: Long,
    val name: String,
    val role: String = "user",
    val email: String? = null,
    val disabled: Boolean = false,
    @SerialName("audio_language") val audioLanguage: String? = null,
    @SerialName("subtitle_language") val subtitleLanguage: String? = null,
    @SerialName("created_at") val createdAt: Long = 0L,
    val permissions: PermissionsDto = PermissionsDto(),
)

@Serializable
data class SignInResponse(
    val user: UserResponse,
    val token: String? = null,
)

@Serializable
data class StartDevicePayload(
    @SerialName("device_name") val deviceName: String,
)

@Serializable
data class StartDeviceResponse(
    @SerialName("device_id") val deviceId: String,
    val code: String,
    @SerialName("verify_path") val verifyPath: String,
    @SerialName("expires_in_secs") val expiresInSecs: Long = 300L,
    @SerialName("poll_interval_secs") val pollIntervalSecs: Long = 2L,
)

@Serializable
data class PollDeviceResponse(
    val status: String,
    @SerialName("expires_in_secs") val expiresInSecs: Long? = null,
    val token: String? = null,
    val user: UserResponse? = null,
)

@Serializable
data class PreferencesPayload(
    @SerialName("audio_language") val audioLanguage: String?,
    @SerialName("subtitle_language") val subtitleLanguage: String?,
)

@Serializable
data class ShowcaseTitle(
    val id: Long,
    val kind: String,
    val name: String,
    val year: Int? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val score: Float? = null,
    @SerialName("runtime_mins") val runtimeMins: Int? = null,
    @SerialName("backdrop_url") val backdropUrl: String,
    @SerialName("logo_url") val logoUrl: String? = null,
)

@Serializable
data class TitleSummary(
    val id: Long,
    val kind: String,
    val name: String,
    @SerialName("name_vi") val nameVi: String? = null,
    val year: Int? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val score: Float? = null,
    @SerialName("runtime_mins") val runtimeMins: Int? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("backdrop_url") val backdropUrl: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("tmdb_id") val tmdbId: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
) {
    /** Vietnamese title when the catalog has one, falling back to the primary title. */
    val displayName: String
        get() = nameVi?.takeIf { it.isNotBlank() } ?: name
}

@Serializable
data class MovieSummary(
    val id: String,
    val title: String,
    val filename: String,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("title_id") val titleId: Long? = null,
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("episode_title") val episodeTitle: String? = null,
    @SerialName("episode_overview") val episodeOverview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("runtime_mins") val runtimeMins: Int? = null,
    @SerialName("still_url") val stillUrl: String? = null,
)

@Serializable
data class ProgressResponse(
    @SerialName("movie_id") val movieId: String,
    @SerialName("position_secs") val positionSecs: Double = 0.0,
    @SerialName("duration_secs") val durationSecs: Double = 0.0,
    @SerialName("resume_secs") val resumeSecs: Double = 0.0,
    @SerialName("audio_track") val audioTrack: Int? = null,
    @SerialName("subtitle_track") val subtitleTrack: Int? = null,
    val finished: Boolean = false,
    @SerialName("updated_at") val updatedAt: Long = 0L,
)

@Serializable
data class ProgressReport(
    @SerialName("position_secs") val positionSecs: Double,
    @SerialName("duration_secs") val durationSecs: Double,
    @SerialName("audio_track") val audioTrack: Int? = null,
    @SerialName("subtitle_track") val subtitleTrack: Int? = null,
)

@Serializable
data class ResolutionDto(
    val width: Int,
    val height: Int,
)

@Serializable
data class ClientCapabilitiesDto(
    @SerialName("supported_video_codecs") val supportedVideoCodecs: List<String>,
    @SerialName("supported_audio_codecs") val supportedAudioCodecs: List<String>,
    @SerialName("supported_direct_containers") val supportedDirectContainers: List<String>,
    @SerialName("max_resolution") val maxResolution: ResolutionDto,
)

@Serializable
data class StartSessionPayload(
    @SerialName("movie_id") val movieId: String,
    @SerialName("measured_bps") val measuredBps: Long,
    @SerialName("start_secs") val startSecs: Double = 0.0,
    @SerialName("audio_track") val audioTrack: Int? = null,
    @SerialName("quality_tier") val qualityTier: String? = null,
    @SerialName("client_capabilities") val clientCapabilities: ClientCapabilitiesDto,
)

@Serializable
data class SwitchAudioPayload(
    @SerialName("track_id") val trackId: Int,
    @SerialName("position_secs") val positionSecs: Double,
)

@Serializable
data class SeekPayload(
    @SerialName("target_secs") val targetSecs: Double,
    @SerialName("force_restart") val forceRestart: Boolean = true,
)

@Serializable
data class SeekSessionResponse(
    @SerialName("cache_hit") val cacheHit: Boolean = false,
    @SerialName("segment_index") val segmentIndex: Long? = null,
    @SerialName("restarted_at_secs") val restartedAtSecs: Double? = null,
)

@Serializable
data class AudioTrackResponse(
    @SerialName("track_id") val trackId: Int,
    val label: String,
    val language: String? = null,
    val title: String? = null,
    val codec: JsonElement? = null,
    val channels: Int? = null,
    @SerialName("is_default") val isDefault: Boolean = false,
) {
    val codecName: String
        get() = when (val c = codec) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            is JsonObject -> c.values.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
            else -> ""
        }
}

@Serializable
data class ChapterResponse(
    val title: String = "",
    @SerialName("start_secs") val startSecs: Double = 0.0,
    @SerialName("end_secs") val endSecs: Double = 0.0,
    val kind: String = "chapter",
)

@Serializable
data class SessionResponse(
    @SerialName("session_id") val sessionId: String,
    val decision: JsonElement,
    @SerialName("source_height") val sourceHeight: Int = 1080,
    @SerialName("playlist_url") val playlistUrl: String? = null,
    @SerialName("master_playlist_url") val masterPlaylistUrl: String? = null,
    @SerialName("direct_url") val directUrl: String? = null,
    @SerialName("audio_track") val audioTrack: Int? = null,
    @SerialName("audio_tracks") val audioTracks: List<AudioTrackResponse> = emptyList(),
    val chapters: List<ChapterResponse> = emptyList(),
) {
    val isDirectPlay: Boolean
        get() = (decision as? JsonPrimitive)?.contentOrNull == "DirectPlay"

    val isRemux: Boolean
        get() = (decision as? JsonObject)?.containsKey("DirectStreamRemux") == true

    val transcodeTier: String?
        get() = (decision as? JsonObject)
            ?.get("Transcode")
            ?.jsonObject
            ?.get("tier_name")
            ?.jsonPrimitive
            ?.contentOrNull
}

@Serializable
data class SubtitleTrackResponse(
    @SerialName("track_id") val trackId: Int,
    val label: String,
    val language: String? = null,
    val title: String? = null,
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("is_forced") val isForced: Boolean = false,
    @SerialName("is_text") val isText: Boolean = true,
    @SerialName("vtt_url") val vttUrl: String? = null,
    @SerialName("offset_ms") val offsetMs: Long = 0L,
)

@Serializable
data class ExploreTag(
    val slug: String = "",
    val name: String = "",
)

@Serializable
data class ExploreTitle(
    val slug: String = "",
    val source: String = "",
    val name: String = "",
    @SerialName("origin_name") val originName: String = "",
    val kind: String = "movie",
    val year: Int = 0,
    val quality: String = "",
    val lang: String = "",
    @SerialName("episode_current") val episodeCurrent: String = "",
    val duration: String = "",
    val theatrical: Boolean = false,
    @SerialName("tmdb_id") val tmdbId: String = "",
    @SerialName("imdb_id") val imdbId: String = "",
    val rating: Float = 0f,
    @SerialName("vote_count") val voteCount: Int = 0,
    val poster: String = "",
    val backdrop: String = "",
    val genres: List<ExploreTag> = emptyList(),
    val countries: List<ExploreTag> = emptyList(),
    val actors: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val overview: String = "",
    @SerialName("season_count") val seasonCount: Int = 0,
    @SerialName("match_pct") val matchPct: Int = 0,
) {
    val isShow: Boolean get() = kind != "movie"
    val posterUrl: String? get() = poster.takeIf { it.isNotBlank() } ?: backdrop.takeIf { it.isNotBlank() }
    val wideUrl: String? get() = backdrop.takeIf { it.isNotBlank() } ?: poster.takeIf { it.isNotBlank() }
    val primaryLang: String get() = lang.split("+").firstOrNull()?.trim().orEmpty()
    val cardBadge: String?
        get() = if (isShow && episodeCurrent.isNotBlank()) {
            episodeCurrent.replace("Hoàn Tất ", "").replace("Hoàn tất ", "").trim().take(12)
        } else {
            quality.takeIf { it.isNotBlank() }
        }
    val cardSubtitle: String
        get() = listOfNotNull(
            year.takeIf { it > 0 }?.toString(),
            primaryLang.takeIf { it.isNotBlank() } ?: quality.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
}

typealias ExploreForYouItem = ExploreTitle

@Serializable
data class ExploreForYouResponse(
    val personalized: Boolean = false,
    @SerialName("taste_summary") val tasteSummary: List<String> = emptyList(),
    val items: List<ExploreTitle> = emptyList(),
)

@Serializable
data class ExploreCuratedShelf(
    val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val genres: List<String> = emptyList(),
    @SerialName("year_from") val yearFrom: Int = 0,
    @SerialName("year_to") val yearTo: Int = 0,
    val sort: String = "rating",
    val items: List<ExploreTitle> = emptyList(),
)

@Serializable
data class ExploreDiscoveryResponse(
    val spotlight: List<ExploreTitle> = emptyList(),
    val trending: List<ExploreTitle> = emptyList(),
    @SerialName("hidden_gems") val hiddenGems: List<ExploreTitle> = emptyList(),
    val acclaimed: List<ExploreTitle> = emptyList(),
    @SerialName("by_year") val byYear: ExploreCuratedShelf? = null,
    @SerialName("by_rating") val byRating: ExploreCuratedShelf? = null,
)

@Serializable
data class ExploreBecauseShelf(
    @SerialName("seed_slug") val seedSlug: String = "",
    @SerialName("seed_name") val seedName: String = "",
    @SerialName("seed_poster") val seedPoster: String? = null,
    val items: List<ExploreTitle> = emptyList(),
)

@Serializable
data class ExploreBecauseResponse(
    val shelf: ExploreBecauseShelf? = null,
)

@Serializable
data class ExploreCatalogResponse(
    val page: Int = 1,
    val limit: Int = 24,
    @SerialName("total_items") val totalItems: Int = 0,
    @SerialName("total_pages") val totalPages: Int = 0,
    val items: List<ExploreTitle> = emptyList(),
)

@Serializable
data class ExploreSeasonSummary(
    val slug: String = "",
    val source: String = "",
    @SerialName("season_num") val seasonNum: Int = 1,
    val label: String = "",
    val year: Int = 0,
    @SerialName("episode_current") val episodeCurrent: String = "",
    val quality: String = "",
)

@Serializable
data class HolyArrsTitleStatus(
    @SerialName("in_library") val inLibrary: Boolean = false,
    val tracked: Boolean = false,
    val downloading: Boolean = false,
    @SerialName("download_progress") val downloadProgress: Float? = null,
)

@Serializable
data class ExploreRadioResponse(
    val seed: ExploreTitle,
    val seasons: List<ExploreSeasonSummary> = emptyList(),
    val moods: List<String> = emptyList(),
    @SerialName("local_path") val localPath: String? = null,
    @SerialName("holyarrs_status") val holyarrsStatus: HolyArrsTitleStatus? = null,
    val radio: List<ExploreTitle> = emptyList(),
    @SerialName("total_items") val totalItems: Int = 0,
    @SerialName("has_more") val hasMore: Boolean = false,
)

@Serializable
data class ExploreEpisodeItem(
    val index: Int = 0,
    val number: Int = 1,
    val label: String = "",
    val slug: String = "",
    val downloadable: Boolean = false,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("runtime_mins") val runtimeMins: Int? = null,
    @SerialName("still_url") val stillUrl: String? = null,
    @SerialName("local_movie_id") val localMovieId: String? = null,
)

@Serializable
data class ExploreSeasonEpisodesResponse(
    val slug: String = "",
    @SerialName("season_num") val seasonNum: Int = 1,
    @SerialName("server_name") val serverName: String = "",
    val episodes: List<ExploreEpisodeItem> = emptyList(),
)

@Serializable
data class TrailerResponse(
    @SerialName("hls_url") val hlsUrl: String? = null,
    @SerialName("youtube_key") val youtubeKey: String? = null,
)

@Serializable
data class ExploreStreamResponse(
    val slug: String = "",
    val name: String = "",
    val kind: String = "movie",
    val poster: String = "",
    val backdrop: String = "",
    @SerialName("server_name") val serverName: String = "",
    @SerialName("episode_index") val episodeIndex: Int = 0,
    @SerialName("episode_label") val episodeLabel: String = "",
    @SerialName("episode_count") val episodeCount: Int = 1,
    val url: String = "",
)

@Serializable
data class ExploreDownloadPayload(
    val slug: String,
    @SerialName("episode_idx") val episodeIdx: Int? = null,
)

@Serializable
data class ExploreDownloadJob(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val status: String = "",
    val error: String? = null,
)
