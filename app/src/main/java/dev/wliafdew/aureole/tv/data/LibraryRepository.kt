package dev.wliafdew.aureole.tv.data

import dev.wliafdew.aureole.tv.data.model.ExploreBecauseShelf
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogQuery
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogs
import dev.wliafdew.aureole.tv.data.model.ExploreDiscoveryResponse
import dev.wliafdew.aureole.tv.data.model.ExploreForYouResponse
import dev.wliafdew.aureole.tv.data.model.ExploreHomeShelves
import dev.wliafdew.aureole.tv.data.model.LibraryBuilder
import dev.wliafdew.aureole.tv.data.model.LibrarySnapshot
import dev.wliafdew.aureole.tv.data.model.ProgressResponse
import dev.wliafdew.aureole.tv.data.model.StreamingShelf
import dev.wliafdew.aureole.tv.data.model.UserResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

class LibraryRepository(
    private val api: AureoleApi,
    private val store: SessionStore,
) {
    @Volatile
    var currentUser: UserResponse? = null
        private set

    @Volatile
    var snapshot: LibrarySnapshot? = null
        private set

    @Volatile
    var exploreShelves: ExploreHomeShelves? = null
        private set

    @Volatile
    private var lastRawDiscovery: ExploreDiscoveryResponse? = null

    val canExplore: Boolean
        get() {
            val u = currentUser ?: return false
            return u.role == "super_admin" || u.permissions.granted.contains("explore")
        }

    val canDownload: Boolean
        get() {
            val u = currentUser ?: return false
            return u.role == "super_admin" || u.permissions.granted.contains("download")
        }

    suspend fun refreshAll(): LibrarySnapshot = coroutineScope {
        val userDeferred = async { api.me() }
        val moviesDeferred = async { api.listMovies() }
        val titlesDeferred = async { api.listTitles() }
        val progressDeferred = async { api.listProgress() }

        val user = userDeferred.await()
        currentUser = user
        store.userName = user.name
        if (user.subtitleLanguage != null) {
            store.preferredSubtitleLang = user.subtitleLanguage
        }
        if (user.audioLanguage != null) {
            store.preferredAudioLang = user.audioLanguage
        }

        val allowExplore = user.role == "super_admin" || user.permissions.granted.contains("explore")
        val discoveryDeferred = if (allowExplore) async { api.exploreShelfDiscovery() } else null
        val forYouDeferred = if (allowExplore) async { api.exploreForYou() } else null
        val becauseDeferred = if (allowExplore) async { api.exploreShelfBecause() } else null
        val streamingDeferred = if (allowExplore) {
            ExploreCatalogs.STREAMING_PLATFORMS.map { platform ->
                async {
                    val res = withTimeoutOrNull(6_000L) {
                        runCatching {
                            api.exploreCatalog(
                                ExploreCatalogQuery(
                                    provider = platform.id,
                                    kind = "movie",
                                    sort = "streaming",
                                    page = 1,
                                    limit = 20,
                                ),
                            )
                        }.getOrNull()
                    }
                    val items = res?.items.orEmpty()
                    if (items.isNotEmpty()) StreamingShelf(platform, items) else null
                }
            }
        } else {
            emptyList()
        }

        val movies = moviesDeferred.await()
        val titles = titlesDeferred.await()
        val progress = progressDeferred.await()
        val discovery = discoveryDeferred?.await()
        val forYou = forYouDeferred?.await()
        val because = becauseDeferred?.await()?.shelf
        val streaming = streamingDeferred.awaitAll().filterNotNull()

        lastRawDiscovery = discovery
        exploreShelves = if (allowExplore) {
            ExploreHomeShelves(
                discovery = discovery?.let(::shuffleDiscovery),
                forYou = forYou?.let(::shuffleForYou),
                because = because?.let(::shuffleBecause),
                // Keep exact HolyArrs #1..#10 ranking on streaming shelves (no shuffle).
                streaming = streaming,
            )
        } else {
            null
        }

        val built = LibraryBuilder.build(
            rawMovies = movies,
            rawTitles = titles,
            rawProgress = progress,
            forYou = forYou,
        )
        snapshot = built
        built
    }

    suspend fun refreshProgressOnly(): LibrarySnapshot? {
        val current = snapshot ?: return null
        val updatedProgress = runCatching { api.listProgress() }.getOrNull() ?: return current
        val rebuilt = LibraryBuilder.build(
            rawMovies = current.items.map { it.source },
            rawTitles = current.items.mapNotNull { it.title }.distinctBy { it.id },
            rawProgress = updatedProgress,
        )
        snapshot = rebuilt
        return rebuilt
    }

    /** Refreshes dynamic taste shelves (`by_year`, `by_rating`) after browsing/watching a title. */
    suspend fun refreshDiscoveryOnly(): Boolean {
        if (!canExplore) return false
        val current = exploreShelves ?: return false
        val fresh = runCatching { api.exploreShelfDiscovery() }.getOrNull() ?: return false
        if (fresh == lastRawDiscovery) return false
        lastRawDiscovery = fresh
        exploreShelves = current.copy(discovery = shuffleDiscovery(fresh))
        return true
    }

    private fun <T> bucketShuffle(items: List<T>, headSize: Int = 8): List<T> {
        if (items.size <= 1) return items
        val split = headSize.coerceAtMost(items.size)
        val head = items.subList(0, split).shuffled(Random.Default)
        val tail = if (split < items.size) items.subList(split, items.size).shuffled(Random.Default) else emptyList()
        return head + tail
    }

    private fun shuffleDiscovery(d: ExploreDiscoveryResponse): ExploreDiscoveryResponse = d.copy(
        trending = bucketShuffle(d.trending, headSize = 10),
        hiddenGems = bucketShuffle(d.hiddenGems, headSize = 8),
        acclaimed = bucketShuffle(d.acclaimed, headSize = 8),
        byYear = d.byYear?.let { it.copy(items = bucketShuffle(it.items, headSize = 8)) },
        byRating = d.byRating?.let { it.copy(items = bucketShuffle(it.items, headSize = 8)) },
    )

    private fun shuffleForYou(f: ExploreForYouResponse): ExploreForYouResponse =
        f.copy(items = bucketShuffle(f.items, headSize = 8))

    private fun shuffleBecause(b: ExploreBecauseShelf): ExploreBecauseShelf =
        b.copy(items = bucketShuffle(b.items, headSize = 6))

    fun updateCachedProgress(progress: ProgressResponse) {
        val current = snapshot ?: return
        val merged = current.progressById.toMutableMap().apply {
            put(progress.movieId, progress)
        }
        snapshot = LibraryBuilder.build(
            rawMovies = current.items.map { it.source },
            rawTitles = current.items.mapNotNull { it.title }.distinctBy { it.id },
            rawProgress = merged.values.toList(),
        )
    }

    fun updateCachedUser(user: UserResponse) {
        currentUser = user
        store.userName = user.name
        store.preferredAudioLang = user.audioLanguage
        store.preferredSubtitleLang = user.subtitleLanguage
    }

    fun clear() {
        currentUser = null
        snapshot = null
        exploreShelves = null
        lastRawDiscovery = null
    }
}
