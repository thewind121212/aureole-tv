package dev.wliafdew.aureole.tv.ui.detail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.leanback.widget.BaseGridView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.data.model.LanguageLabels
import dev.wliafdew.aureole.tv.data.model.LibraryBuilder
import dev.wliafdew.aureole.tv.data.model.LibraryItem
import dev.wliafdew.aureole.tv.data.model.LibrarySnapshot
import dev.wliafdew.aureole.tv.data.model.ProgressResponse
import dev.wliafdew.aureole.tv.data.model.ShowGroup
import dev.wliafdew.aureole.tv.databinding.ActivityDetailBinding
import dev.wliafdew.aureole.tv.databinding.ItemDetailHeaderBinding
import dev.wliafdew.aureole.tv.databinding.ItemEpisodeCardBinding
import dev.wliafdew.aureole.tv.ui.common.DetailGridAdapter
import dev.wliafdew.aureole.tv.ui.common.TvUi
import dev.wliafdew.aureole.tv.ui.explore.ExploreDetailActivity
import dev.wliafdew.aureole.tv.ui.player.PlayerActivity
import kotlinx.coroutines.launch
import java.util.Locale

class DetailActivity : AppCompatActivity() {

    private data class SeasonChip(val season: Int, val selected: Boolean)
    private data class EpisodeRowItem(val episode: LibraryItem, val progress: ProgressResponse?)

    private lateinit var binding: ActivityDetailBinding
    private lateinit var header: ItemDetailHeaderBinding
    private lateinit var gridAdapter: DetailGridAdapter
    private lateinit var seasonAdapter: SeasonChipAdapter
    private lateinit var episodeAdapter: EpisodeCardAdapter

    private var movieId: String? = null
    private var showKey: String? = null
    private var selectedSeason: Int = 1
    private var lastSnapshot: LibrarySnapshot? = null

    private var radioSeedSlug: String? = null
    private val radioSimilarItems = mutableListOf<ExploreTitle>()
    private var radioPage = 1
    private var radioHasMore = false
    private var radioLoading = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideToastRunnable = Runnable { TvUi.fadeOut(binding.toastBadge, 150L) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        movieId = intent.getStringExtra(EXTRA_MOVIE_ID)
        showKey = intent.getStringExtra(EXTRA_SHOW_KEY)
        if (movieId == null && showKey == null) {
            finish()
            return
        }

        DetailGridAdapter.configureGrid(binding.contentGrid)
        header = ItemDetailHeaderBinding.inflate(layoutInflater, binding.contentGrid, false)

        TvUi.clipRounded(header.posterImage, 10f)
        TvUi.applyFocusScale(header.backBtn, scale = 1.07f)
        TooltipCompat.setTooltipText(header.backBtn, getString(R.string.action_back))
        TvUi.applyFocusScale(header.playBtn, scale = 1.045f)
        TvUi.applyFocusScale(header.startOverBtn, scale = 1.045f)
        TvUi.applyFocusScale(header.trailerBtn, scale = 1.045f)
        header.backBtn.setOnClickListener { finish() }

        val density = resources.displayMetrics.density

        seasonAdapter = SeasonChipAdapter { season ->
            if (selectedSeason != season) {
                selectedSeason = season
                val snap = AureoleApp.from(this).libraryRepository.snapshot ?: return@SeasonChipAdapter
                showKey?.let { key -> snap.showByKey[key] }?.let { renderEpisodes(it, snap.progressById) }
            }
        }
        header.seasonsRecycler.apply {
            setHorizontalSpacing((8 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = 0
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = seasonAdapter
        }

        episodeAdapter = EpisodeCardAdapter { ep ->
            val p = AureoleApp.from(this).libraryRepository.snapshot?.progressById?.get(ep.id)
            val startSecs = if (p != null && !p.finished) p.resumeSecs else 0.0
            startActivity(PlayerActivity.createIntent(this, ep.id, startSecs))
        }
        header.episodesRecycler.apply {
            setHorizontalSpacing((8 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
            windowAlignmentOffset = 0
            windowAlignmentOffsetPercent = 50f
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 50f
            itemAnimator = null
            adapter = episodeAdapter
        }

        gridAdapter = DetailGridAdapter(
            headerView = header.root,
            onNearEnd = ::loadMoreRadioSimilar,
            onClickExplore = ::openExploreOrLocal,
            onClickLocal = { card ->
                when (card) {
                    is BrowseCard.MovieCard -> startActivity(forMovie(this, card.item.id))
                    is BrowseCard.ShowCard -> startActivity(forShow(this, card.show.key))
                }
            },
        )
        DetailGridAdapter.attachTo(binding.contentGrid, gridAdapter)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!header.root.hasFocus()) {
                    binding.contentGrid.scrollToPosition(0)
                    binding.contentGrid.post { header.playBtn.requestFocus() }
                    return
                }
                finish()
            }
        })

        renderFromSnapshot(force = true)
        binding.contentGrid.post { header.playBtn.requestFocus() }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(hideToastRunnable)
    }

    override fun onResume() {
        super.onResume()
        val repo = AureoleApp.from(this).libraryRepository
        lifecycleScope.launch {
            repo.refreshProgressOnly()
            renderFromSnapshot(force = false)
        }
    }

    private fun renderFromSnapshot(force: Boolean) {
        val snapshot = AureoleApp.from(this).libraryRepository.snapshot
        if (snapshot == null) {
            finish()
            return
        }
        if (!force && snapshot == lastSnapshot) return
        lastSnapshot = snapshot

        val mId = movieId
        val sKey = showKey
        if (mId != null) {
            val item = snapshot.itemById[mId]
            if (item == null) {
                finish()
                return
            }
            bindMovie(item, snapshot)
        } else if (sKey != null) {
            val show = snapshot.showByKey[sKey]
            if (show == null) {
                finish()
                return
            }
            bindShow(show, snapshot)
        } else {
            finish()
        }
    }

    private fun bindMovie(item: LibraryItem, snapshot: LibrarySnapshot) {
        header.titleText.text = item.name
        val meta = mutableListOf<String>()
        item.year?.let { meta += it.toString() }
        item.runtimeMins?.let { meta += getString(R.string.detail_minutes, it) }
        item.quality?.let { meta += it }
        item.title?.score?.takeIf { it > 0f }?.let { meta += String.format(Locale.US, "★ %.1f", it) }
        header.metaText.text = meta.joinToString("  ·  ")

        val genres = item.title?.genres.orEmpty()
        header.genresText.text = genres.joinToString(" · ")
        header.genresText.visibility = if (genres.isEmpty()) View.GONE else View.VISIBLE

        header.overviewText.text = item.overview?.takeIf { it.isNotBlank() }
            ?: getString(R.string.detail_no_overview)

        TvUi.loadArt(binding.backdropImage, item.backdropUrl, 1280, 720)
        TvUi.loadArt(header.posterImage, item.posterUrl ?: item.wideUrl, 260, 380)
        TvUi.loadLogo(header.titleLogo, header.titleText, item.logoUrl)

        val progress = snapshot.progressById[item.id]
        if (progress != null && !progress.finished && progress.positionSecs >= LibraryBuilder.CONTINUE_MIN_SECS) {
            header.playBtn.text = "Tiếp tục (${LanguageLabels.formatDuration(progress.positionSecs)})"
            header.playBtn.setOnClickListener {
                startActivity(PlayerActivity.createIntent(this, item.id, progress.resumeSecs))
            }
            header.startOverBtn.visibility = View.VISIBLE
            header.startOverBtn.setOnClickListener {
                startActivity(PlayerActivity.createIntent(this, item.id, 0.0))
            }
        } else {
            header.playBtn.text = getString(R.string.action_play)
            header.playBtn.setOnClickListener {
                startActivity(PlayerActivity.createIntent(this, item.id, 0.0))
            }
            header.startOverBtn.visibility = View.GONE
        }

        header.episodesSection.visibility = View.GONE
        bindTrailerButton(item.title?.id, item.name)
        bindSimilar("m:${item.id}", "movie", item.title?.tmdbId, genres, snapshot)
    }

    private fun bindShow(show: ShowGroup, snapshot: LibrarySnapshot) {
        header.titleText.text = show.name
        val meta = mutableListOf<String>()
        show.year?.let { meta += it.toString() }
        if (show.seasons.size > 1) meta += getString(R.string.detail_season_count, show.seasons.size)
        meta += getString(R.string.detail_episode_count, show.episodes.size)
        show.quality?.let { meta += it }
        show.score?.takeIf { it > 0f }?.let { meta += String.format(Locale.US, "★ %.1f", it) }
        header.metaText.text = meta.joinToString("  ·  ")

        val genres = show.genres
        header.genresText.text = genres.joinToString(" · ")
        header.genresText.visibility = if (genres.isEmpty()) View.GONE else View.VISIBLE

        header.overviewText.text = show.overview?.takeIf { it.isNotBlank() }
            ?: getString(R.string.detail_no_overview)

        TvUi.loadArt(binding.backdropImage, show.backdropUrl, 1280, 720)
        TvUi.loadArt(header.posterImage, show.posterUrl ?: show.backdropUrl, 260, 380)
        TvUi.loadLogo(header.titleLogo, header.titleText, show.logoUrl)

        val next = LibraryBuilder.nextUp(show, snapshot.progressById)
        if (next != null) {
            val code = next.item.episodeCode ?: "Tập ${next.item.episode ?: 1}"
            val p = snapshot.progressById[next.item.id]
            header.playBtn.text = if (next.resume) "Tiếp tục $code" else "Phát $code"
            header.playBtn.setOnClickListener {
                val startSecs = if (next.resume && p != null) p.resumeSecs else 0.0
                startActivity(PlayerActivity.createIntent(this, next.item.id, startSecs))
            }
            if (!show.seasons.contains(selectedSeason)) {
                selectedSeason = next.item.season ?: show.seasons.firstOrNull() ?: 1
            }
        }
        header.startOverBtn.visibility = View.GONE

        header.episodesSection.visibility = View.VISIBLE
        if (!show.seasons.contains(selectedSeason)) {
            selectedSeason = show.seasons.firstOrNull() ?: 1
        }
        renderEpisodes(show, snapshot.progressById)
        bindTrailerButton(show.title?.id, show.name)
        bindSimilar("s:${show.key}", "show", show.title?.tmdbId, genres, snapshot)
    }

    private fun bindTrailerButton(titleId: Long?, titleName: String) {
        if (titleId == null || titleId <= 0L) {
            header.trailerBtn.visibility = View.GONE
            return
        }
        header.trailerBtn.visibility = View.VISIBLE
        header.trailerBtn.isEnabled = true
        header.trailerBtn.text = "Trailer"
        header.trailerBtn.setOnClickListener {
            header.trailerBtn.isEnabled = false
            header.trailerBtn.text = "Đang tải…"
            lifecycleScope.launch {
                try {
                    val res = AureoleApp.from(this@DetailActivity).api.titleTrailer(titleId)
                    val hls = res.hlsUrl?.takeIf { it.isNotBlank() }
                    val yt = res.youtubeKey?.takeIf { it.isNotBlank() }
                    when {
                        hls != null -> startActivity(PlayerActivity.createTrailerIntent(this@DetailActivity, hls, titleName))
                        yt != null -> openYoutubeFallback(yt)
                        else -> showToast("Phim này chưa có trailer")
                    }
                } catch (_: Exception) {
                    showToast("Phim này chưa có trailer")
                } finally {
                    header.trailerBtn.isEnabled = true
                    header.trailerBtn.text = "Trailer"
                }
            }
        }
    }

    private fun openYoutubeFallback(key: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$key")))
        } catch (_: Exception) {
            showToast("Không có ứng dụng YouTube trên TV để mở trailer")
        }
    }

    private fun showToast(msg: String) {
        binding.toastBadge.text = msg
        TvUi.fadeIn(binding.toastBadge, 110L)
        uiHandler.removeCallbacks(hideToastRunnable)
        uiHandler.postDelayed(hideToastRunnable, 2600L)
    }

    private fun renderEpisodes(show: ShowGroup, progressById: Map<String, ProgressResponse>) {
        seasonAdapter.submitList(show.seasons.map { SeasonChip(it, it == selectedSeason) })
        episodeAdapter.submitList(
            show.episodesForSeason(selectedSeason).map { EpisodeRowItem(it, progressById[it.id]) },
        )
    }

    private fun bindSimilar(
        stableId: String,
        kind: String,
        tmdbId: String?,
        genres: List<String>,
        snapshot: LibrarySnapshot,
    ) {
        val repo = AureoleApp.from(this).libraryRepository
        val seedSlug = if (repo.canExplore && !tmdbId.isNullOrBlank()) "ha-$kind-$tmdbId" else null
        if (seedSlug != null) {
            if (radioSeedSlug == seedSlug && radioSimilarItems.isNotEmpty()) {
                return
            }
            radioSeedSlug = seedSlug
            radioSimilarItems.clear()
            radioPage = 1
            radioHasMore = false
            radioLoading = true
            lifecycleScope.launch {
                try {
                    val res = AureoleApp.from(this@DetailActivity)
                        .api
                        .exploreRadio(seedSlug, limit = 24, page = 1)
                    if (res.radio.isNotEmpty()) {
                        radioSimilarItems.clear()
                        radioSimilarItems.addAll(res.radio)
                        radioPage = 1
                        radioHasMore = res.hasMore
                        header.similarHeading.visibility = View.VISIBLE
                        gridAdapter.submitExplore(radioSimilarItems.toList())
                    } else {
                        bindLocalSimilarFallback(stableId, genres, snapshot)
                    }
                } catch (_: Exception) {
                    bindLocalSimilarFallback(stableId, genres, snapshot)
                } finally {
                    radioLoading = false
                }
            }
            return
        }
        bindLocalSimilarFallback(stableId, genres, snapshot)
    }

    private fun loadMoreRadioSimilar() {
        val seedSlug = radioSeedSlug ?: return
        if (radioLoading || !radioHasMore) return
        radioLoading = true
        val nextPage = radioPage + 1
        lifecycleScope.launch {
            try {
                val res = AureoleApp.from(this@DetailActivity)
                    .api
                    .exploreRadio(seedSlug, limit = 24, page = nextPage)
                val existing = radioSimilarItems.map { it.slug }.toHashSet()
                val added = res.radio.filter { existing.add(it.slug) }
                if (added.isNotEmpty()) {
                    radioSimilarItems.addAll(added)
                    gridAdapter.submitExplore(radioSimilarItems.toList())
                }
                radioPage = nextPage
                radioHasMore = res.hasMore && added.isNotEmpty()
            } catch (_: Exception) {
                radioHasMore = false
            } finally {
                radioLoading = false
            }
        }
    }

    private fun bindLocalSimilarFallback(stableId: String, genres: List<String>, snapshot: LibrarySnapshot) {
        val similar = LibraryBuilder.similarCards(stableId, genres, snapshot, limit = 24)
        if (similar.isNotEmpty()) {
            header.similarHeading.visibility = View.VISIBLE
            gridAdapter.submitLocal(similar)
        } else {
            header.similarHeading.visibility = View.GONE
            gridAdapter.clearSimilar()
        }
    }

    private fun openExploreOrLocal(title: ExploreTitle) {
        val snapshot = AureoleApp.from(this).libraryRepository.snapshot
        if (snapshot != null && title.tmdbId.isNotBlank()) {
            if (!title.isShow) {
                val localMovie = snapshot.movies.firstOrNull { it.title?.tmdbId == title.tmdbId }
                if (localMovie != null) {
                    startActivity(forMovie(this, localMovie.id))
                    return
                }
            } else {
                val localShow = snapshot.shows.firstOrNull { it.title?.tmdbId == title.tmdbId }
                if (localShow != null) {
                    startActivity(forShow(this, localShow.key))
                    return
                }
            }
        }
        startActivity(ExploreDetailActivity.createIntent(this, title.slug, title.name))
    }

    private inner class SeasonChipAdapter(
        private val onSelect: (Int) -> Unit,
    ) : ListAdapter<SeasonChip, SeasonChipAdapter.VH>(SEASON_DIFF) {

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = getItem(position).season.toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_filter_chip, parent, false) as TextView
            TvUi.applyFocusScale(tv, scale = 1.04f)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = getItem(position)
            holder.tv.text = getString(R.string.detail_seasons, item.season)
            holder.tv.isSelected = item.selected
            holder.tv.setOnClickListener { onSelect(item.season) }
        }

        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }

    private inner class EpisodeCardAdapter(
        private val onClick: (LibraryItem) -> Unit,
    ) : ListAdapter<EpisodeRowItem, EpisodeCardAdapter.VH>(EPISODE_DIFF) {

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = getItem(position).episode.id.hashCode().toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemEpisodeCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.clipRounded(b.stillClip, 8f)
            TvUi.applyFocusScale(b.root, scale = 1.055f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(getItem(position))
        }

        inner class VH(private val b: ItemEpisodeCardBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(row: EpisodeRowItem) {
                val ep = row.episode
                val p = row.progress
                b.codeBadge.text = ep.episodeCode ?: "Tập ${ep.episode ?: 1}"
                b.episodeTitle.text = ep.name
                b.episodeOverview.text = ep.overview?.takeIf { it.isNotBlank() } ?: " "

                if (ep.runtimeMins != null && ep.runtimeMins > 0) {
                    b.durationBadge.text = getString(R.string.detail_minutes, ep.runtimeMins)
                    b.durationBadge.visibility = View.VISIBLE
                } else {
                    b.durationBadge.visibility = View.GONE
                }

                b.playingBadge.visibility = View.GONE
                val finished = p?.finished == true
                b.watchedBadge.visibility = if (finished) View.VISIBLE else View.GONE

                if (p != null && p.durationSecs > 0.0 && (finished || p.positionSecs >= 10.0)) {
                    b.episodeProgress.progress = if (finished) 100 else ((p.positionSecs / p.durationSecs) * 100).toInt().coerceIn(1, 100)
                    b.episodeProgress.visibility = View.VISIBLE
                } else {
                    b.episodeProgress.visibility = View.GONE
                }

                TvUi.loadArt(b.stillImage, ep.wideUrl, 380, 214)
                b.root.setOnClickListener { onClick(ep) }
            }
        }
    }

    companion object {
        private const val EXTRA_MOVIE_ID = "movie_id"
        private const val EXTRA_SHOW_KEY = "show_key"

        fun forMovie(context: Context, movieId: String): Intent =
            Intent(context, DetailActivity::class.java).putExtra(EXTRA_MOVIE_ID, movieId)

        fun forShow(context: Context, showKey: String): Intent =
            Intent(context, DetailActivity::class.java).putExtra(EXTRA_SHOW_KEY, showKey)

        private val SEASON_DIFF = object : DiffUtil.ItemCallback<SeasonChip>() {
            override fun areItemsTheSame(oldItem: SeasonChip, newItem: SeasonChip): Boolean =
                oldItem.season == newItem.season

            override fun areContentsTheSame(oldItem: SeasonChip, newItem: SeasonChip): Boolean =
                oldItem == newItem
        }

        private val EPISODE_DIFF = object : DiffUtil.ItemCallback<EpisodeRowItem>() {
            override fun areItemsTheSame(oldItem: EpisodeRowItem, newItem: EpisodeRowItem): Boolean =
                oldItem.episode.id == newItem.episode.id

            override fun areContentsTheSame(oldItem: EpisodeRowItem, newItem: EpisodeRowItem): Boolean =
                oldItem == newItem
        }
    }
}
