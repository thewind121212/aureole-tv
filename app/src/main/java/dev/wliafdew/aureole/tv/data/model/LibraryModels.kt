package dev.wliafdew.aureole.tv.data.model

import java.util.Calendar
import java.util.Locale

enum class ItemKind { MOVIE, EPISODE }

data class LibraryItem(
    val id: String,
    val kind: ItemKind,
    val name: String,
    val showName: String?,
    val season: Int?,
    val episode: Int?,
    val episodeCode: String?,
    val year: Int?,
    val quality: String?,
    val sizeBytes: Long,
    val source: MovieSummary,
    val title: TitleSummary?,
    val stillUrl: String?,
    val overview: String?,
    val runtimeMins: Int?,
) {
    val headline: String get() = showName ?: name
    val posterUrl: String? get() = title?.posterUrl
    val wideUrl: String? get() = stillUrl ?: title?.backdropUrl ?: title?.posterUrl
    val backdropUrl: String? get() = title?.backdropUrl ?: stillUrl ?: title?.posterUrl
    val logoUrl: String? get() = title?.logoUrl
    val showKey: String?
        get() = if (kind != ItemKind.EPISODE) null
        else title?.id?.toString() ?: showName?.lowercase(Locale.ROOT)
}

data class ShowGroup(
    val key: String,
    val name: String,
    val title: TitleSummary?,
    val episodes: List<LibraryItem>,
    val seasons: List<Int>,
    val quality: String?,
) {
    val posterUrl: String? get() = title?.posterUrl
    val backdropUrl: String? get() = title?.backdropUrl ?: episodes.firstOrNull()?.stillUrl
    val logoUrl: String? get() = title?.logoUrl
    val year: Int? get() = title?.year ?: episodes.firstOrNull()?.year
    val score: Float? get() = title?.score
    val genres: List<String> get() = title?.genres.orEmpty()
    val overview: String? get() = title?.overview

    fun episodesForSeason(season: Int): List<LibraryItem> =
        episodes.filter { (it.season ?: 1) == season }
}

data class ContinueEntry(
    val item: LibraryItem,
    val progress: ProgressResponse,
    val percent: Int,
    val remainingSecs: Double,
)

data class NextUpResult(
    val item: LibraryItem,
    val resume: Boolean,
)

sealed class BrowseCard {
    abstract val stableId: String
    abstract val title: String
    abstract val subtitle: String
    abstract val posterUrl: String?
    abstract val wideUrl: String?
    abstract val logoUrl: String?
    abstract val badge: String?
    abstract val score: Float?

    data class MovieCard(
        val item: LibraryItem,
        val progress: ProgressResponse? = null,
    ) : BrowseCard() {
        override val stableId: String = "m:${item.id}"
        override val title: String = item.name
        override val subtitle: String = listOfNotNull(
            item.year?.toString(),
            item.runtimeMins?.let { "${it}p" },
        ).joinToString(" · ")
        override val posterUrl: String? = item.posterUrl
        override val wideUrl: String? = item.wideUrl
        override val logoUrl: String? = item.logoUrl
        override val badge: String? = item.quality
        override val score: Float? = item.title?.score
    }

    data class ShowCard(
        val show: ShowGroup,
    ) : BrowseCard() {
        override val stableId: String = "s:${show.key}"
        override val title: String = show.name
        override val subtitle: String = listOfNotNull(
            show.year?.toString(),
            if (show.seasons.size > 1) "${show.seasons.size} mùa" else "${show.episodes.size} tập",
        ).joinToString(" · ")
        override val posterUrl: String? = show.posterUrl
        override val wideUrl: String? = show.backdropUrl
        override val logoUrl: String? = show.logoUrl
        override val badge: String? = show.quality
        override val score: Float? = show.score
    }
}

data class LibrarySnapshot(
    val items: List<LibraryItem>,
    val movies: List<LibraryItem>,
    val shows: List<ShowGroup>,
    val progressById: Map<String, ProgressResponse>,
    val continueEntries: List<ContinueEntry>,
    val recommendedCards: List<BrowseCard>,
    val vietnameseMovies: List<LibraryItem>,
    val topRatedCards: List<BrowseCard>,
    val featuredCard: BrowseCard?,
) {
    val itemById: Map<String, LibraryItem> = items.associateBy { it.id }
    val showByKey: Map<String, ShowGroup> = shows.associateBy { it.key }
}

object LibraryBuilder {
    const val CONTINUE_MIN_SECS = 30.0

    private val EPISODE_REGEX = Regex("^(.+?)\\s*-\\s*S(\\d{1,3})E(\\d{1,4})\\b\\s*-?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val QUALITY_REGEX = Regex("\\b(2160p|4k|1080p|720p|480p)\\b", RegexOption.IGNORE_CASE)
    private val RELEASE_INFO_REGEX = Regex(
        "\\b(?:2160p|4k|1080p|720p|480p|uhd|hdr(?:10)?|web(?:-?dl|rip)?|blu-?ray|bdrip|brrip|remux|hevc|x26[45]|h 26[45])\\b",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_YEAR_REGEX = Regex("^(.+?)[\\s(\\[]+((?:19|20)\\d{2})[)\\]]?$")
    private val VIETNAMESE_CHARS = Regex("[ăâđêôơưĂÂĐÊÔƠƯảãạắằẳẵặấầẩẫậẻẽẹếềểễệỉĩịỏõọốồổỗộớờởỡợủũụứừửữựỷỹỵẢÃẠẮẰẲẴẶẤẦẨẪẬẺẼẸẾỀỂỄỆỈĨỊỎÕỌỐỒỔỖỘỚỜỞỠỢỦŨỤỨỪỬỮỰỶỸỴ]")

    fun episodeCode(season: Int, episode: Int): String =
        String.format(Locale.US, "S%02dE%02d", season, episode)

    private fun parseQuality(raw: String): String? {
        val m = QUALITY_REGEX.find(raw)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: return null
        return if (m == "2160p" || m == "4k") "4K" else m
    }

    private fun cutReleaseInfo(text: String): String {
        val m = RELEASE_INFO_REGEX.find(text)
        val kept = if (m != null) text.substring(0, m.range.first) else text
        return kept.trimEnd(' ', '-', '–', '(', '[').trim()
    }

    private fun splitYear(text: String): Pair<String, Int?> {
        val m = TRAILING_YEAR_REGEX.find(text)
        val maxYear = Calendar.getInstance().get(Calendar.YEAR) + 1
        if (m != null) {
            val year = m.groupValues[2].toIntOrNull()
            val clean = m.groupValues[1].trim()
            if (clean.isNotEmpty() && year != null && year <= maxYear) {
                return clean to year
            }
        }
        return text to null
    }

    fun toLibraryItem(source: MovieSummary, titlesById: Map<Long, TitleSummary>): LibraryItem {
        val title = source.titleId?.let { titlesById[it] }
        val epMatch = EPISODE_REGEX.find(source.title)
        val parsedSeason = epMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
        val parsedEpisode = epMatch?.groupValues?.getOrNull(3)?.toIntOrNull()
        val season = source.season ?: parsedSeason
        val episode = source.episode ?: parsedEpisode
        val isEpisode = if (title != null) {
            title.kind == "show" && season != null && episode != null
        } else {
            epMatch != null
        }

        val quality = parseQuality(source.title)
        val runtimeMins = source.runtimeMins ?: title?.runtimeMins

        if (isEpisode && season != null && episode != null) {
            val (parsedShow, parsedYear) = if (epMatch != null) {
                splitYear(cutReleaseInfo(epMatch.groupValues[1]))
            } else {
                source.title to null
            }
            val parsedEpName = epMatch?.groupValues?.getOrNull(4)?.let(::cutReleaseInfo).orEmpty()
            return LibraryItem(
                id = source.id,
                kind = ItemKind.EPISODE,
                name = source.episodeTitle?.takeIf { it.isNotBlank() }
                    ?: parsedEpName.ifBlank { "Tập $episode" },
                showName = title?.displayName ?: parsedShow.ifBlank { source.title },
                season = season,
                episode = episode,
                episodeCode = episodeCode(season, episode),
                year = title?.year ?: parsedYear,
                quality = quality,
                sizeBytes = source.sizeBytes,
                source = source,
                title = title,
                stillUrl = source.stillUrl,
                overview = source.episodeOverview,
                runtimeMins = runtimeMins,
            )
        }

        val (parsedName, parsedYear) = splitYear(cutReleaseInfo(source.title))
        return LibraryItem(
            id = source.id,
            kind = ItemKind.MOVIE,
            name = title?.displayName ?: parsedName.ifBlank { source.title },
            showName = null,
            season = null,
            episode = null,
            episodeCode = null,
            year = title?.year ?: parsedYear,
            quality = quality,
            sizeBytes = source.sizeBytes,
            source = source,
            title = title,
            stillUrl = null,
            overview = title?.overview,
            runtimeMins = runtimeMins,
        )
    }

    fun isVietnameseMovie(item: LibraryItem): Boolean {
        if (item.kind != ItemKind.MOVIE) return false
        val lang = item.title?.originalLanguage?.trim()?.lowercase(Locale.ROOT)
        if (!lang.isNullOrEmpty()) return lang == "vi" || lang == "vie"
        return VIETNAMESE_CHARS.containsMatchIn(item.name) || VIETNAMESE_CHARS.containsMatchIn(item.source.filename)
    }

    fun nextUp(show: ShowGroup, progressById: Map<String, ProgressResponse>): NextUpResult? {
        val episodes = show.episodes
        if (episodes.isEmpty()) return null
        val started = episodes
            .mapNotNull { ep -> progressById[ep.id]?.let { ep to it } }
            .sortedByDescending { it.second.updatedAt }
        val latest = started.firstOrNull()
        if (latest != null && !latest.second.finished && latest.second.positionSecs >= CONTINUE_MIN_SECS) {
            return NextUpResult(latest.first, resume = true)
        }
        val next = if (latest?.second?.finished == true) {
            val idx = episodes.indexOfFirst { it.id == latest.first.id }
            if (idx >= 0 && idx + 1 < episodes.size) episodes[idx + 1] else null
        } else {
            latest?.first
        }
        val chosen = next
            ?: episodes.firstOrNull { progressById[it.id]?.finished != true }
            ?: episodes.first()
        return NextUpResult(chosen, resume = false)
    }

    fun episodeBefore(show: ShowGroup, currentId: String): LibraryItem? {
        val idx = show.episodes.indexOfFirst { it.id == currentId }
        return if (idx > 0) show.episodes[idx - 1] else null
    }

    fun episodeAfter(show: ShowGroup, currentId: String): LibraryItem? {
        val idx = show.episodes.indexOfFirst { it.id == currentId }
        return if (idx >= 0 && idx + 1 < show.episodes.size) show.episodes[idx + 1] else null
    }

    fun build(
        rawMovies: List<MovieSummary>,
        rawTitles: List<TitleSummary>,
        rawProgress: List<ProgressResponse>,
        forYou: ExploreForYouResponse? = null,
    ): LibrarySnapshot {
        val titlesById = rawTitles.associateBy { it.id }
        val items = rawMovies.map { toLibraryItem(it, titlesById) }
        val progressById = rawProgress.associateBy { it.movieId }

        val movies = items
            .filter { it.kind == ItemKind.MOVIE }
            .sortedWith(compareByDescending<LibraryItem> { it.year ?: 0 }.thenBy { it.name.lowercase(Locale.ROOT) })

        val qualityRank = listOf("4K", "1080p", "720p", "480p")
        val shows = items
            .filter { it.kind == ItemKind.EPISODE }
            .groupBy { it.showKey ?: it.id }
            .map { (key, eps) ->
                val sorted = eps.sortedWith(compareBy<LibraryItem> { it.season ?: 0 }.thenBy { it.episode ?: 0 })
                val bestQ = sorted.mapNotNull { it.quality }.minByOrNull { qualityRank.indexOf(it).let { i -> if (i < 0) 99 else i } }
                ShowGroup(
                    key = key,
                    name = sorted.first().showName ?: sorted.first().name,
                    title = sorted.first().title,
                    episodes = sorted,
                    seasons = sorted.map { it.season ?: 1 }.distinct().sorted(),
                    quality = bestQ,
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

        val itemById = items.associateBy { it.id }
        val continueEntries = rawProgress
            .filter { !it.finished && it.positionSecs >= CONTINUE_MIN_SECS }
            .sortedByDescending { it.updatedAt }
            .mapNotNull { p ->
                val item = itemById[p.movieId] ?: return@mapNotNull null
                val pct = ((p.positionSecs / p.durationSecs.coerceAtLeast(1.0)) * 100.0).toInt().coerceIn(0, 100)
                ContinueEntry(
                    item = item,
                    progress = p,
                    percent = pct,
                    remainingSecs = (p.durationSecs - p.positionSecs).coerceAtLeast(0.0),
                )
            }
            .take(12)

        val vietnameseMovies = movies.filter(::isVietnameseMovie)

        // Build unified playable library cards (movies + shows) for recommendations & top rated.
        val allCards: List<BrowseCard> =
            movies.map { BrowseCard.MovieCard(it, progressById[it.id]) } +
                shows.map { BrowseCard.ShowCard(it) }

        val recommendedCards = computeRecommendations(
            allCards = allCards,
            items = items,
            progressById = progressById,
            forYou = forYou,
        )

        val topRatedCards = allCards
            .filter { (it.score ?: 0f) >= 6.5f }
            .sortedByDescending { it.score ?: 0f }
            .take(16)

        val featuredCard = pickFeatured(continueEntries, recommendedCards, allCards)

        return LibrarySnapshot(
            items = items,
            movies = movies,
            shows = shows,
            progressById = progressById,
            continueEntries = continueEntries,
            recommendedCards = recommendedCards,
            vietnameseMovies = vietnameseMovies,
            topRatedCards = topRatedCards,
            featuredCard = featuredCard,
        )
    }

    /**
     * Rank playable library titles by:
     * 1. Server Explore `for-you` match (matched by tmdb_id or imdb_id) when available
     * 2. User's watched genre affinity (from progress history)
     * 3. TMDB score & recency
     * Already-finished movies are deprioritized so fresh recommendations rise to the top.
     */
    private fun computeRecommendations(
        allCards: List<BrowseCard>,
        items: List<LibraryItem>,
        progressById: Map<String, ProgressResponse>,
        forYou: ExploreForYouResponse?,
    ): List<BrowseCard> {
        if (allCards.isEmpty()) return emptyList()

        val genreWeights = mutableMapOf<String, Double>()
        for (item in items) {
            val p = progressById[item.id] ?: continue
            val weight = if (p.finished) 2.5 else if (p.positionSecs >= CONTINUE_MIN_SECS) 1.5 else 0.5
            for (g in item.title?.genres.orEmpty()) {
                val key = g.lowercase(Locale.ROOT)
                genreWeights[key] = (genreWeights[key] ?: 0.0) + weight
            }
        }

        val forYouByTmdb = mutableMapOf<String, Int>()
        val forYouByImdb = mutableMapOf<String, Int>()
        for (item in forYou?.items.orEmpty()) {
            val score = item.matchPct.coerceAtLeast(60)
            if (item.tmdbId.isNotBlank()) forYouByTmdb[item.tmdbId] = score
            if (item.imdbId.isNotBlank()) forYouByImdb[item.imdbId] = score
        }

        fun cardScore(card: BrowseCard): Double {
            val titleMeta = when (card) {
                is BrowseCard.MovieCard -> card.item.title
                is BrowseCard.ShowCard -> card.show.title
            }
            val finishedPenalty = when (card) {
                is BrowseCard.MovieCard -> if (progressById[card.item.id]?.finished == true) -4.0 else 0.0
                is BrowseCard.ShowCard -> if (card.show.episodes.all { progressById[it.id]?.finished == true }) -4.0 else 0.0
            }
            val tasteBoost = titleMeta?.genres.orEmpty().sumOf { genreWeights[it.lowercase(Locale.ROOT)] ?: 0.0 }.coerceAtMost(8.0)
            val serverBoost = listOfNotNull(
                titleMeta?.tmdbId?.let { forYouByTmdb[it] },
                titleMeta?.imdbId?.let { forYouByImdb[it] },
            ).maxOrNull()?.let { it / 15.0 } ?: 0.0
            val ratingScore = (card.score ?: 6.2f).toDouble()
            val artBonus = if (card.wideUrl != null) 0.5 else 0.0
            return ratingScore + tasteBoost + serverBoost + artBonus + finishedPenalty
        }

        return allCards
            .sortedByDescending(::cardScore)
            .take(16)
    }

    private fun pickFeatured(
        continueEntries: List<ContinueEntry>,
        recommended: List<BrowseCard>,
        allCards: List<BrowseCard>,
    ): BrowseCard? {
        // Prefer a rich artwork title from recommendations or library with a backdrop.
        val pool = (recommended + allCards).distinctBy { it.stableId }
        return pool.firstOrNull { it.wideUrl != null }
            ?: continueEntries.firstOrNull()?.let { entry ->
                if (entry.item.kind == ItemKind.MOVIE) BrowseCard.MovieCard(entry.item, entry.progress)
                else null
            }
            ?: pool.firstOrNull()
    }

    fun similarCards(
        currentStableId: String,
        genres: List<String>,
        snapshot: LibrarySnapshot,
        limit: Int = 10,
    ): List<BrowseCard> {
        val targetGenres = genres.map { it.lowercase(Locale.ROOT) }.toSet()
        val all = snapshot.movies.map { BrowseCard.MovieCard(it, snapshot.progressById[it.id]) } +
            snapshot.shows.map { BrowseCard.ShowCard(it) }
        return all
            .filter { it.stableId != currentStableId }
            .sortedByDescending { card ->
                val cardGenres = when (card) {
                    is BrowseCard.MovieCard -> card.item.title?.genres.orEmpty()
                    is BrowseCard.ShowCard -> card.show.genres
                }.map { it.lowercase(Locale.ROOT) }.toSet()
                val overlap = cardGenres.intersect(targetGenres).size
                overlap * 10.0 + (card.score ?: 5.0f)
            }
            .take(limit)
    }
}
