package dev.wliafdew.aureole.tv.data

import dev.wliafdew.aureole.tv.data.model.ApiErrorBody
import dev.wliafdew.aureole.tv.data.model.ExploreBecauseResponse
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogQuery
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogResponse
import dev.wliafdew.aureole.tv.data.model.ExploreDiscoveryResponse
import dev.wliafdew.aureole.tv.data.model.ExploreDownloadJob
import dev.wliafdew.aureole.tv.data.model.ExploreDownloadPayload
import dev.wliafdew.aureole.tv.data.model.ExploreForYouResponse
import dev.wliafdew.aureole.tv.data.model.ExploreRadioResponse
import dev.wliafdew.aureole.tv.data.model.ExploreSeasonEpisodesResponse
import dev.wliafdew.aureole.tv.data.model.ExploreStreamResponse
import dev.wliafdew.aureole.tv.data.model.MovieSummary
import dev.wliafdew.aureole.tv.data.model.PollDeviceResponse
import dev.wliafdew.aureole.tv.data.model.PreferencesPayload
import dev.wliafdew.aureole.tv.data.model.ProgressReport
import dev.wliafdew.aureole.tv.data.model.ProgressResponse
import dev.wliafdew.aureole.tv.data.model.RequestCodeBody
import dev.wliafdew.aureole.tv.data.model.RequestCodeResponse
import dev.wliafdew.aureole.tv.data.model.SeekPayload
import dev.wliafdew.aureole.tv.data.model.SeekSessionResponse
import dev.wliafdew.aureole.tv.data.model.SessionResponse
import dev.wliafdew.aureole.tv.data.model.ShowcaseTitle
import dev.wliafdew.aureole.tv.data.model.SignInBody
import dev.wliafdew.aureole.tv.data.model.SignInResponse
import dev.wliafdew.aureole.tv.data.model.StartDevicePayload
import dev.wliafdew.aureole.tv.data.model.StartDeviceResponse
import dev.wliafdew.aureole.tv.data.model.StartSessionPayload
import dev.wliafdew.aureole.tv.data.model.SubtitleTrackResponse
import dev.wliafdew.aureole.tv.data.model.SwitchAudioPayload
import dev.wliafdew.aureole.tv.data.model.TitleSummary
import dev.wliafdew.aureole.tv.data.model.TrailerResponse
import dev.wliafdew.aureole.tv.data.model.UserResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(
    val statusCode: Int,
    override val message: String,
    val code: String? = null,
) : IOException(message) {
    val isUnauthorized: Boolean get() = statusCode == 401 || code == "not_signed_in"
}

class AureoleApi(
    private val store: SessionStore,
    val httpClient: OkHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    @Volatile
    private var lastBandwidthBps: Long = FALLBACK_BPS
    @Volatile
    private var lastBandwidthAtMs: Long = 0L

    fun resolveUrl(pathOrUrl: String?): String? {
        val raw = pathOrUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        val base = store.serverUrl
        return if (raw.startsWith("/")) "$base$raw" else "$base/$raw"
    }

    suspend fun showcase(): List<ShowcaseTitle> = get("/api/showcase")

    suspend fun requestCode(login: String): RequestCodeResponse =
        post("/api/auth/code", RequestCodeBody(login.trim()))

    suspend fun signIn(login: String, code: String): SignInResponse =
        post("/api/auth/login", SignInBody(login.trim(), code.trim(), returnToken = true))

    suspend fun startDeviceLogin(deviceName: String): StartDeviceResponse =
        post("/api/auth/device", StartDevicePayload(deviceName))

    suspend fun pollDeviceLogin(deviceId: String): PollDeviceResponse =
        get("/api/auth/device/poll/${enc(deviceId)}")

    suspend fun signOut() {
        runCatching { postNoBody("/api/auth/logout") }
    }

    suspend fun me(): UserResponse = get("/api/me")

    suspend fun setPreferences(audioLanguage: String?, subtitleLanguage: String?): UserResponse =
        put("/api/me/preferences", PreferencesPayload(audioLanguage, subtitleLanguage))

    suspend fun listMovies(): List<MovieSummary> = get("/api/movies")

    suspend fun listTitles(): List<TitleSummary> = get("/api/titles")

    suspend fun listProgress(): List<ProgressResponse> = get("/api/progress")

    suspend fun saveProgress(movieId: String, report: ProgressReport): ProgressResponse =
        put("/api/progress/${enc(movieId)}", report)

    suspend fun exploreForYou(): ExploreForYouResponse? =
        runCatching { get<ExploreForYouResponse>("/api/explore/shelves/for-you") }.getOrNull()

    suspend fun exploreShelfDiscovery(): ExploreDiscoveryResponse? =
        runCatching { get<ExploreDiscoveryResponse>("/api/explore/shelves/discovery") }.getOrNull()

    suspend fun exploreShelfBecause(): ExploreBecauseResponse? =
        runCatching { get<ExploreBecauseResponse>("/api/explore/shelves/because") }.getOrNull()

    suspend fun exploreCatalog(query: ExploreCatalogQuery): ExploreCatalogResponse {
        val params = mutableListOf<String>()
        query.q?.trim()?.takeIf { it.isNotEmpty() }?.let { params += "q=${enc(it)}" }
        query.provider?.takeIf { it.isNotBlank() }?.let { params += "provider=${enc(it)}" }
        query.kind?.takeIf { it.isNotBlank() && it != "all" }?.let { params += "kind=${enc(it)}" }
        if (query.genres.isNotEmpty()) params += "genres=${enc(query.genres.joinToString(","))}"
        query.genreMode?.takeIf { it.isNotBlank() && it != "all" }?.let { params += "genre_mode=${enc(it)}" }
        if (query.countries.isNotEmpty()) params += "countries=${enc(query.countries.joinToString(","))}"
        query.yearFrom?.takeIf { it > 0 }?.let { params += "year_from=$it" }
        query.yearTo?.takeIf { it > 0 }?.let { params += "year_to=$it" }
        query.minRating?.takeIf { it > 0f }?.let { params += "min_rating=$it" }
        query.sort?.takeIf { it.isNotBlank() }?.let { params += "sort=${enc(it)}" }
        if (query.applyPrefs) params += "apply_prefs=true"
        if (query.page > 1) params += "page=${query.page}"
        if (query.limit > 0) params += "limit=${query.limit}"
        val suffix = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return get("/api/explore/catalog$suffix")
    }

    suspend fun exploreRadio(slug: String, limit: Int = 24, page: Int = 1): ExploreRadioResponse {
        val pagePart = if (page > 1) "&page=$page" else ""
        return get("/api/explore/radio/${enc(slug)}?limit=$limit$pagePart")
    }

    suspend fun exploreEpisodes(slug: String, season: Int? = null): ExploreSeasonEpisodesResponse {
        val suffix = if (season != null && season > 0) "?season=$season" else ""
        return get("/api/explore/episodes/${enc(slug)}$suffix")
    }

    suspend fun exploreStream(slug: String, episodeIndex: Int = 0): ExploreStreamResponse =
        get("/api/explore/stream/${enc(slug)}?ep=$episodeIndex")

    suspend fun titleTrailer(titleId: Long): TrailerResponse =
        get("/api/titles/$titleId/trailer")

    suspend fun exploreTrailer(slug: String): TrailerResponse =
        get("/api/explore/trailer/${enc(slug)}")

    suspend fun exploreDownload(slug: String, episodeIdx: Int? = null): ExploreDownloadJob =
        post("/api/explore/download", ExploreDownloadPayload(slug = slug, episodeIdx = episodeIdx))

    suspend fun listSubtitles(movieId: String): List<SubtitleTrackResponse> =
        get("/api/movies/${enc(movieId)}/subtitles")

    suspend fun startSession(payload: StartSessionPayload): SessionResponse =
        post("/api/sessions", payload)

    suspend fun switchAudio(sessionId: String, trackId: Int, positionSecs: Double): SessionResponse =
        post("/api/sessions/${enc(sessionId)}/audio", SwitchAudioPayload(trackId, positionSecs))

    suspend fun seekSession(sessionId: String, targetSecs: Double, forceRestart: Boolean = true): SeekSessionResponse =
        post("/api/sessions/${enc(sessionId)}/seek", SeekPayload(targetSecs, forceRestart))

    suspend fun stopSession(sessionId: String) {
        runCatching { delete("/api/sessions/${enc(sessionId)}") }
    }

    /** Lightweight 512 KB speed test with 4 s timeout so playback starts fast on weak TVs. */
    suspend fun measureBandwidth(fresh: Boolean = false): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!fresh && now - lastBandwidthAtMs < 120_000L && lastBandwidthBps > 0) {
            return@withContext lastBandwidthBps
        }
        val url = "${store.serverUrl}/api/speedtest?bytes=524288&_=$now"
        val quickClient = httpClient.newBuilder()
            .callTimeout(4, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder().url(url).get().build()
        try {
            val startNs = System.nanoTime()
            quickClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext lastBandwidthBps
                val bytes = resp.body?.bytes()?.size?.toLong() ?: 0L
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (bytes > 0L) {
                    val bps = (bytes * 8_000L) / elapsedMs
                    lastBandwidthBps = bps.coerceAtLeast(500_000L)
                    lastBandwidthAtMs = System.currentTimeMillis()
                }
            }
        } catch (_: Exception) {
            // Keep fallback bandwidth so playback still starts cleanly.
        }
        lastBandwidthBps
    }

    private inline fun <reified T> parse(body: String): T = json.decodeFromString(body)

    private suspend inline fun <reified T> get(path: String): T = execute("GET", path, null)

    private suspend inline fun <reified Req, reified Res> post(path: String, payload: Req): Res =
        execute("POST", path, json.encodeToString(payload))

    private suspend inline fun <reified Req, reified Res> put(path: String, payload: Req): Res =
        execute("PUT", path, json.encodeToString(payload))

    private suspend fun postNoBody(path: String) {
        executeUnit("POST", path)
    }

    private suspend fun delete(path: String) {
        executeUnit("DELETE", path)
    }

    private suspend inline fun <reified T> execute(method: String, path: String, jsonBody: String?): T =
        withContext(Dispatchers.IO) {
            val body = jsonBody?.toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("${store.serverUrl}$path")
                .method(method, body)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, text)
                }
                parse<T>(text)
            }
        }

    private suspend fun executeUnit(method: String, path: String) = withContext(Dispatchers.IO) {
        val body = if (method == "POST") "".toRequestBody(jsonMediaType) else null
        val req = Request.Builder()
            .url("${store.serverUrl}$path")
            .method(method, body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw buildApiException(resp.code, text)
            }
        }
    }

    private fun buildApiException(statusCode: Int, rawBody: String): ApiException {
        val parsed = runCatching { json.decodeFromString<ApiErrorBody>(rawBody) }.getOrNull()
        val msg = when (parsed?.code) {
            "not_signed_in" -> "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
            "invalid_code" -> "Mã xác thực không đúng hoặc đã hết hạn."
            "account_disabled" -> "Tài khoản này đang bị tạm khóa."
            "rate_limited" -> "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút."
            "tuners_busy" -> "Máy chủ đang bận chuyển mã. Hãy thử lại sau giây lát."
            else -> parsed?.error?.takeIf { it.isNotBlank() } ?: "Lỗi máy chủ (HTTP $statusCode)"
        }
        return ApiException(statusCode, msg, parsed?.code)
    }

    private fun enc(segment: String): String = URLEncoder.encode(segment, "UTF-8")

    companion object {
        private const val FALLBACK_BPS = 8_000_000L
    }
}
