package dev.wliafdew.aureole.tv.ui.explore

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
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.ExploreEpisodeItem
import dev.wliafdew.aureole.tv.data.model.ExploreRadioResponse
import dev.wliafdew.aureole.tv.data.model.ExploreSeasonSummary
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.databinding.ActivityExploreDetailBinding
import dev.wliafdew.aureole.tv.databinding.ItemEpisodeCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemExploreDetailHeaderBinding
import dev.wliafdew.aureole.tv.ui.common.DetailGridAdapter
import dev.wliafdew.aureole.tv.ui.common.TvUi
import dev.wliafdew.aureole.tv.ui.detail.DetailActivity
import dev.wliafdew.aureole.tv.ui.player.PlayerActivity
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale

class ExploreDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityExploreDetailBinding
    private lateinit var header: ItemExploreDetailHeaderBinding
    private lateinit var gridAdapter: DetailGridAdapter
    private lateinit var seasonAdapter: ExploreSeasonAdapter
    private lateinit var episodeAdapter: ExploreEpisodeAdapter

    private var slug: String = ""
    private var activeSlug: String = ""
    private var radioData: ExploreRadioResponse? = null
    private var currentEpisodes: List<ExploreEpisodeItem> = emptyList()
    private val similarItems = mutableListOf<ExploreTitle>()
    private var similarPage = 1
    private var similarHasMore = false
    private var loadingMoreSimilar = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideToastRunnable = Runnable { TvUi.fadeOut(binding.toastBadge, 150L) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExploreDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        slug = intent.getStringExtra(EXTRA_SLUG).orEmpty()
        activeSlug = slug
        val initialTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (slug.isBlank()) {
            finish()
            return
        }

        DetailGridAdapter.configureGrid(binding.contentGrid)
        header = ItemExploreDetailHeaderBinding.inflate(layoutInflater, binding.contentGrid, false)
        header.titleText.text = initialTitle

        TvUi.clipRounded(header.posterImage, 10f)
        TvUi.applyFocusScale(header.backBtn, scale = 1.07f)
        TooltipCompat.setTooltipText(header.backBtn, getString(R.string.action_back))
        TvUi.applyFocusScale(header.watchNowBtn, scale = 1.04f)
        TvUi.applyFocusScale(header.trailerBtn, scale = 1.04f)
        TvUi.applyFocusScale(header.downloadBtn, scale = 1.04f)
        header.backBtn.setOnClickListener { finish() }

        val density = resources.displayMetrics.density

        seasonAdapter = ExploreSeasonAdapter { season ->
            if (season.slug.isNotBlank() && season.slug != activeSlug) {
                activeSlug = season.slug
                loadSeasonEpisodes(season.slug, season.seasonNum)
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

        episodeAdapter = ExploreEpisodeAdapter { ep ->
            playEpisode(ep)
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
            onNearEnd = ::loadMoreSimilar,
            onClickExplore = ::openSimilarTitle,
        )
        DetailGridAdapter.attachTo(binding.contentGrid, gridAdapter)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!header.root.hasFocus()) {
                    binding.contentGrid.scrollToPosition(0)
                    binding.contentGrid.post { header.watchNowBtn.requestFocus() }
                    return
                }
                finish()
            }
        })

        loadDetails()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(hideToastRunnable)
    }

    private fun loadDetails() {
        binding.loadingOverlay.visibility = View.VISIBLE
        lifecycleScope.launch {
            val app = AureoleApp.from(this@ExploreDetailActivity)
            try {
                val radioDeferred = async { app.api.exploreRadio(slug, limit = 24, page = 1) }
                val epsDeferred = async { runCatching { app.api.exploreEpisodes(slug) }.getOrNull() }
                val radio = radioDeferred.await()
                val eps = epsDeferred.await()
                radioData = radio
                bindSeed(radio)
                if (eps != null && eps.episodes.isNotEmpty()) {
                    bindEpisodes(radio, eps.episodes, eps.serverName)
                }
                binding.contentGrid.post { header.watchNowBtn.requestFocus() }
            } catch (e: Exception) {
                showToast(e.message ?: "Không tải được thông tin phim")
            } finally {
                binding.loadingOverlay.visibility = View.GONE
            }
        }
    }

    private fun loadSeasonEpisodes(seasonSlug: String, seasonNum: Int) {
        val radio = radioData ?: return
        seasonAdapter.submit(radio.seasons, activeSlug)
        lifecycleScope.launch {
            val eps = runCatching {
                AureoleApp.from(this@ExploreDetailActivity).api.exploreEpisodes(seasonSlug, seasonNum)
            }.getOrNull()
            if (eps != null) {
                bindEpisodes(radio, eps.episodes, eps.serverName)
            }
        }
    }

    private fun bindSeed(radio: ExploreRadioResponse) {
        val seed = radio.seed
        header.titleText.text = seed.name
        if (seed.originName.isNotBlank() && seed.originName != seed.name) {
            header.originTitleText.text = seed.originName
            header.originTitleText.visibility = View.VISIBLE
        } else {
            header.originTitleText.visibility = View.GONE
        }

        val meta = buildList {
            if (seed.year > 0) add(seed.year.toString())
            if (seed.quality.isNotBlank()) add(seed.quality)
            if (seed.lang.isNotBlank()) add(seed.lang)
            if (seed.episodeCurrent.isNotBlank()) add(seed.episodeCurrent)
            if (seed.rating > 0f) add(String.format(Locale.US, "★ %.1f", seed.rating))
        }
        header.metaText.text = meta.joinToString("  ·  ")

        val tags = seed.genres.map { it.name } + seed.countries.map { it.name }
        header.genresText.text = tags.joinToString(" · ")
        header.genresText.visibility = if (tags.isEmpty()) View.GONE else View.VISIBLE

        header.overviewText.text = seed.overview.ifBlank { getString(R.string.detail_no_overview) }
        TvUi.loadArt(binding.backdropImage, seed.wideUrl, 1280, 720)
        TvUi.loadArt(header.posterImage, seed.posterUrl, 260, 380)

        header.watchNowBtn.setOnClickListener {
            val firstEp = currentEpisodes.firstOrNull()
            if (firstEp != null) {
                playEpisode(firstEp)
            } else {
                startActivity(
                    PlayerActivity.createExploreIntent(
                        context = this,
                        slug = activeSlug,
                        episodeIndex = 0,
                        title = seed.name,
                        subtitle = listOfNotNull(
                            seed.lang.takeIf { it.isNotBlank() },
                            seed.quality.takeIf { it.isNotBlank() },
                        ).joinToString(" · "),
                    ),
                )
            }
        }

        header.trailerBtn.visibility = View.VISIBLE
        header.trailerBtn.isEnabled = true
        header.trailerBtn.text = "Trailer"
        header.trailerBtn.setOnClickListener {
            openExploreTrailer(seed.name)
        }

        val repo = AureoleApp.from(this).libraryRepository
        val status = radio.holyarrsStatus
        if (repo.canDownload) {
            header.downloadBtn.visibility = View.VISIBLE
            when {
                status?.inLibrary == true -> {
                    header.downloadBtn.text = "Đã có trong thư viện"
                    header.downloadBtn.isEnabled = false
                }
                status?.downloading == true -> {
                    header.downloadBtn.text = "Đang tải về máy chủ…"
                    header.downloadBtn.isEnabled = false
                }
                else -> {
                    header.downloadBtn.text = "Tải về thư viện"
                    header.downloadBtn.isEnabled = true
                    header.downloadBtn.setOnClickListener { triggerDownload(seed) }
                }
            }
        } else {
            header.downloadBtn.visibility = View.GONE
        }

        similarItems.clear()
        similarItems.addAll(radio.radio)
        similarPage = 1
        similarHasMore = radio.hasMore
        if (similarItems.isNotEmpty()) {
            header.similarHeading.visibility = View.VISIBLE
            gridAdapter.submitExplore(similarItems.toList())
        } else {
            header.similarHeading.visibility = View.GONE
            gridAdapter.clearSimilar()
        }
    }

    private fun loadMoreSimilar() {
        if (loadingMoreSimilar || !similarHasMore) return
        loadingMoreSimilar = true
        val nextPage = similarPage + 1
        lifecycleScope.launch {
            try {
                val res = AureoleApp.from(this@ExploreDetailActivity)
                    .api
                    .exploreRadio(slug, limit = 24, page = nextPage)
                val existing = similarItems.map { it.slug }.toHashSet()
                val added = res.radio.filter { existing.add(it.slug) }
                if (added.isNotEmpty()) {
                    similarItems.addAll(added)
                    gridAdapter.submitExplore(similarItems.toList())
                }
                similarPage = nextPage
                similarHasMore = res.hasMore && added.isNotEmpty()
            } catch (_: Exception) {
                similarHasMore = false
            } finally {
                loadingMoreSimilar = false
            }
        }
    }

    private fun openSimilarTitle(title: ExploreTitle) {
        val snapshot = AureoleApp.from(this).libraryRepository.snapshot
        if (snapshot != null && title.tmdbId.isNotBlank()) {
            if (!title.isShow) {
                val localMovie = snapshot.movies.firstOrNull { it.title?.tmdbId == title.tmdbId }
                if (localMovie != null) {
                    startActivity(DetailActivity.forMovie(this, localMovie.id))
                    return
                }
            } else {
                val localShow = snapshot.shows.firstOrNull { it.title?.tmdbId == title.tmdbId }
                if (localShow != null) {
                    startActivity(DetailActivity.forShow(this, localShow.key))
                    return
                }
            }
        }
        startActivity(createIntent(this, title.slug, title.name))
    }

    private fun bindEpisodes(
        radio: ExploreRadioResponse,
        episodes: List<ExploreEpisodeItem>,
        serverName: String,
    ) {
        currentEpisodes = episodes
        if (episodes.size <= 1 && !radio.seed.isShow) {
            header.episodesSection.visibility = View.GONE
            return
        }
        header.episodesSection.visibility = View.VISIBLE
        header.episodesHeading.text = if (serverName.isNotBlank()) {
            "Danh sách tập · $serverName"
        } else {
            getString(R.string.detail_episodes_heading)
        }

        val seasons = if (radio.seasons.isNotEmpty()) {
            radio.seasons
        } else {
            listOf(ExploreSeasonSummary(slug = activeSlug, seasonNum = 1, label = "Mùa 1"))
        }
        header.seasonsRecycler.visibility = View.VISIBLE
        seasonAdapter.submit(seasons, activeSlug)
        episodeAdapter.submit(episodes, radio.seed.wideUrl)
    }

    private fun playEpisode(ep: ExploreEpisodeItem) {
        val localId = ep.localMovieId
        if (!localId.isNullOrBlank()) {
            val p = AureoleApp.from(this).libraryRepository.snapshot?.progressById?.get(localId)
            val startSecs = if (p != null && !p.finished) p.resumeSecs else 0.0
            startActivity(PlayerActivity.createIntent(this, localId, startSecs))
            return
        }
        val title = radioData?.seed?.name ?: header.titleText.text.toString()
        val label = buildString {
            if (ep.label.isNotBlank()) append(ep.label) else append("Tập ${ep.number}")
            if (!ep.name.isNullOrBlank()) append(" · ${ep.name}")
        }
        startActivity(
            PlayerActivity.createExploreIntent(
                context = this,
                slug = activeSlug,
                episodeIndex = ep.index,
                title = title,
                subtitle = label,
            ),
        )
    }

    private fun openExploreTrailer(titleName: String) {
        header.trailerBtn.isEnabled = false
        header.trailerBtn.text = "Đang tải…"
        lifecycleScope.launch {
            try {
                val res = AureoleApp.from(this@ExploreDetailActivity).api.exploreTrailer(activeSlug)
                val hls = res.hlsUrl?.takeIf { it.isNotBlank() }
                val yt = res.youtubeKey?.takeIf { it.isNotBlank() }
                when {
                    hls != null -> startActivity(PlayerActivity.createTrailerIntent(this@ExploreDetailActivity, hls, titleName))
                    yt != null -> {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$yt")))
                        } catch (_: Exception) {
                            showToast("Không có ứng dụng YouTube trên TV để mở trailer")
                        }
                    }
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

    private fun triggerDownload(seed: ExploreTitle) {
        header.downloadBtn.isEnabled = false
        header.downloadBtn.text = "Đang gửi yêu cầu…"
        lifecycleScope.launch {
            try {
                AureoleApp.from(this@ExploreDetailActivity).api.exploreDownload(activeSlug)
                header.downloadBtn.text = "Đã gửi tải về thư viện"
                showToast("Đã bắt đầu tải \"${seed.name}\" về thư viện máy chủ")
            } catch (e: Exception) {
                header.downloadBtn.isEnabled = true
                header.downloadBtn.text = "Tải về thư viện"
                showToast(e.message ?: "Không thể gửi yêu cầu tải")
            }
        }
    }

    private fun showToast(msg: String) {
        binding.toastBadge.text = msg
        TvUi.fadeIn(binding.toastBadge, 110L)
        uiHandler.removeCallbacks(hideToastRunnable)
        uiHandler.postDelayed(hideToastRunnable, 2800L)
    }

    private class ExploreSeasonAdapter(
        private val onClick: (ExploreSeasonSummary) -> Unit,
    ) : RecyclerView.Adapter<ExploreSeasonAdapter.VH>() {

        private var items: List<ExploreSeasonSummary> = emptyList()
        private var currentSlug: String = ""

        fun submit(list: List<ExploreSeasonSummary>, active: String) {
            items = list
            currentSlug = active
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_filter_chip, parent, false) as TextView
            TvUi.applyFocusScale(tv, scale = 1.05f)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = items[position]
            holder.tv.text = s.label.ifBlank { "Mùa ${s.seasonNum}" }
            holder.tv.isSelected = s.slug == currentSlug
            holder.tv.setOnClickListener { onClick(s) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }

    private class ExploreEpisodeAdapter(
        private val onClick: (ExploreEpisodeItem) -> Unit,
    ) : RecyclerView.Adapter<ExploreEpisodeAdapter.VH>() {

        private var items: List<ExploreEpisodeItem> = emptyList()
        private var fallbackStill: String? = null

        fun submit(list: List<ExploreEpisodeItem>, fallback: String?) {
            items = list
            fallbackStill = fallback
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemEpisodeCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.clipRounded(b.stillClip, 8f)
            TvUi.applyFocusScale(b.root, scale = 1.045f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ep = items[position]
            val b = holder.binding
            b.codeBadge.text = ep.label.ifBlank { "Tập ${ep.number}" }
            b.episodeTitle.text = ep.name?.takeIf { it.isNotBlank() } ?: "Tập ${ep.number}"
            b.episodeOverview.text = ep.overview?.takeIf { it.isNotBlank() } ?: "Phát trực tuyến từ nguồn Khám phá"
            if (ep.runtimeMins != null && ep.runtimeMins > 0) {
                b.durationBadge.text = "${ep.runtimeMins} phút"
                b.durationBadge.visibility = View.VISIBLE
            } else {
                b.durationBadge.visibility = View.GONE
            }
            b.playingBadge.visibility = View.GONE
            b.watchedBadge.visibility = View.GONE
            b.episodeProgress.visibility = View.GONE
            TvUi.loadArt(b.stillImage, ep.stillUrl ?: fallbackStill, 380, 214)
            b.root.setOnClickListener { onClick(ep) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val binding: ItemEpisodeCardBinding) : RecyclerView.ViewHolder(binding.root)
    }

    companion object {
        private const val EXTRA_SLUG = "explore_slug"
        private const val EXTRA_TITLE = "explore_title"

        fun createIntent(context: Context, slug: String, title: String = ""): Intent =
            Intent(context, ExploreDetailActivity::class.java)
                .putExtra(EXTRA_SLUG, slug)
                .putExtra(EXTRA_TITLE, title)
    }
}
