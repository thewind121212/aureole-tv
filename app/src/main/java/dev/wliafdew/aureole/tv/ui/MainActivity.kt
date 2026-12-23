package dev.wliafdew.aureole.tv.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.ApiException
import dev.wliafdew.aureole.tv.data.CrossRowLedger
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ContinueEntry
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogs
import dev.wliafdew.aureole.tv.data.model.ExploreCollectionSpec
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.data.model.LibraryItem
import dev.wliafdew.aureole.tv.data.model.LibrarySnapshot
import dev.wliafdew.aureole.tv.data.model.MoodCollection
import dev.wliafdew.aureole.tv.data.model.StreamingPlatform
import dev.wliafdew.aureole.tv.databinding.ActivityMainBinding
import dev.wliafdew.aureole.tv.ui.common.PosterCardAdapter
import dev.wliafdew.aureole.tv.ui.common.TvUi
import dev.wliafdew.aureole.tv.ui.detail.DetailActivity
import dev.wliafdew.aureole.tv.ui.explore.CollectionActivity
import dev.wliafdew.aureole.tv.ui.explore.ExploreDetailActivity
import dev.wliafdew.aureole.tv.ui.login.LoginActivity
import dev.wliafdew.aureole.tv.ui.player.PlayerActivity
import dev.wliafdew.aureole.tv.ui.search.SearchActivity
import dev.wliafdew.aureole.tv.ui.settings.SettingsActivity
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private enum class Tab { HOME, MOVIES, SHOWS }

    private data class FilterChip(val key: String, val label: String, val selected: Boolean)

    private data class StageInfo(
        val key: String,
        val title: String,
        val meta: String,
        val overview: String,
        val genres: String,
        val backdropUrl: String?,
        val logoUrl: String?,
    )

    private lateinit var binding: ActivityMainBinding
    private lateinit var homeAdapter: HomeAdapter
    private lateinit var gridAdapter: PosterCardAdapter
    private lateinit var filterAdapter: FilterChipAdapter

    private var activeTab: Tab = Tab.HOME
    private var activeFilterKey: String = FILTER_ALL
    private var loading = false
    private var gridToTop = false
    private var chromeHidden = false
    private val chromeRunnable = Runnable { updateChrome() }
    private var lastRenderedSnapshot: LibrarySnapshot? = null
    private var lastStageKey: String? = null
    private var pendingBackdropRunnable: Runnable? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = AureoleApp.from(this)
        if (!app.sessionStore.isSignedIn()) {
            openLogin()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupNavigation()
        setupLists()
        setupBackBehavior()

        val cached = app.libraryRepository.snapshot
        if (cached != null) {
            renderActiveTab(cached)
        } else {
            loadLibrary(showSpinner = true)
        }
    }

    override fun onResume() {
        super.onResume()
        val app = AureoleApp.from(this)
        if (!app.sessionStore.isSignedIn()) {
            openLogin()
            return
        }
        if (app.libraryRepository.snapshot != null && !loading) {
            lifecycleScope.launch {
                val updated = app.libraryRepository.refreshProgressOnly()
                val discoveryChanged = app.libraryRepository.refreshDiscoveryOnly()
                if (updated != null && (updated != lastRenderedSnapshot || discoveryChanged)) {
                    renderActiveTab(updated)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
    }

    private fun setupNavigation() {
        listOf(
            binding.tabHome,
            binding.tabMovies,
            binding.tabShows,
            binding.searchBtn,
            binding.refreshBtn,
            binding.settingsBtn,
        ).forEach { TvUi.applyFocusScale(it, scale = 1.04f) }

        TooltipCompat.setTooltipText(binding.searchBtn, getString(R.string.action_search))
        TooltipCompat.setTooltipText(binding.refreshBtn, getString(R.string.action_refresh))

        binding.tabHome.setOnClickListener { selectTab(Tab.HOME) }
        binding.tabMovies.setOnClickListener { selectTab(Tab.MOVIES) }
        binding.tabShows.setOnClickListener { selectTab(Tab.SHOWS) }
        binding.searchBtn.setOnClickListener {
            startActivity(SearchActivity.createIntent(this))
        }
        binding.refreshBtn.setOnClickListener { loadLibrary(showSpinner = true) }
        binding.settingsBtn.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.retryBtn.setOnClickListener { loadLibrary(showSpinner = true) }
        TvUi.applyFocusScale(binding.retryBtn, scale = 1.04f)
        updateAvatarInitial()
        updateTabHighlight()
        binding.root.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> postChrome() }
    }

    private fun updateAvatarInitial() {
        val app = AureoleApp.from(this)
        val name = app.libraryRepository.currentUser?.name ?: app.sessionStore.userName
        binding.avatarInitial.text = name?.trim()?.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    }

    private fun setupBackBehavior() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val focusInTopBar = binding.topBar.hasFocus()
                if (!focusInTopBar) {
                    if (activeTab == Tab.HOME) {
                        binding.homeGrid.selectedPosition = 0
                    } else {
                        binding.posterGrid.selectedPosition = 0
                    }
                    activeTabView().requestFocus()
                    return
                }
                if (activeTab != Tab.HOME) {
                    selectTab(Tab.HOME)
                    binding.tabHome.requestFocus()
                    return
                }
                finish()
            }
        })
    }

    private fun activeTabView(): View = when (activeTab) {
        Tab.HOME -> binding.tabHome
        Tab.MOVIES -> binding.tabMovies
        Tab.SHOWS -> binding.tabShows
    }

    private fun setupLists() {
        val density = resources.displayMetrics.density

        homeAdapter = HomeAdapter(
            onFocusCard = ::updateStageFromCard,
            onFocusContinue = ::updateStageFromContinue,
            onFocusExplore = ::updateStageFromExplore,
            onOpenCard = ::openCardDetail,
            onContinueClick = ::resumeContinueEntry,
            onOpenExplore = ::openExploreDetail,
            onOpenPlatform = ::openPlatformCollection,
            onOpenMood = ::openMoodCollection,
            onOpenCollection = ::openCollection,
        )
        val chromeListener = object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: RecyclerView,
                child: RecyclerView.ViewHolder?,
                position: Int,
                subposition: Int,
            ) = postChrome()
        }
        binding.homeGrid.apply {
            setNumColumns(1)
            addOnChildViewHolderSelectedListener(chromeListener)
            setVerticalSpacing((6 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (16 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = homeAdapter
        }

        filterAdapter = FilterChipAdapter { chip ->
            if (activeFilterKey != chip.key) {
                activeFilterKey = chip.key
                gridToTop = true
                AureoleApp.from(this).libraryRepository.snapshot?.let(::renderGrid)
            }
        }
        binding.filterGrid.apply {
            setHorizontalSpacing((8 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (36 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = filterAdapter
        }

        gridAdapter = PosterCardAdapter(onFocusCard = null, onClick = ::openCardDetail)
        TvUi.clipTop(binding.posterGrid)
        binding.posterGrid.apply {
            setNumColumns(GRID_COLUMNS)
            addOnChildViewHolderSelectedListener(chromeListener)
            setHorizontalSpacing((6 * density).toInt())
            setVerticalSpacing((12 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (12 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = gridAdapter
        }
    }

    private fun postChrome() {
        uiHandler.removeCallbacks(chromeRunnable)
        uiHandler.post(chromeRunnable)
    }

    /** The menu stays for the first row and leaves the screen to the rows below it. */
    private fun updateChrome() {
        val home = activeTab == Tab.HOME
        val hide = if (home) {
            binding.homeGrid.hasFocus() && binding.homeGrid.selectedPosition >= 1
        } else {
            binding.posterGrid.hasFocus() && binding.posterGrid.selectedPosition >= GRID_COLUMNS
        }
        if (hide == chromeHidden) return
        chromeHidden = hide
        val lift = -(if (home) HOME_LIFT_DP else GRID_LIFT_DP) * resources.displayMetrics.density
        val moving = if (home) listOf(binding.homeStage, binding.homeGrid) else listOf(binding.posterGrid)
        val leaving = if (home) listOf(binding.topBar) else listOf(binding.topBar, binding.filterGrid)
        for (view in moving + leaving) {
            val fades = view in leaving
            view.animate()
                .alpha(if (hide && fades) 0f else 1f)
                .translationY(if (hide) lift else 0f)
                .setDuration(if (hide && fades) 140L else 220L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    private fun selectTab(tab: Tab) {
        if (activeTab == tab && AureoleApp.from(this).libraryRepository.snapshot != null) return
        activeTab = tab
        activeFilterKey = FILTER_ALL
        gridToTop = true
        updateTabHighlight()
        AureoleApp.from(this).libraryRepository.snapshot?.let(::renderActiveTab)
    }

    private fun updateTabHighlight() {
        binding.tabHome.isSelected = activeTab == Tab.HOME
        binding.tabMovies.isSelected = activeTab == Tab.MOVIES
        binding.tabShows.isSelected = activeTab == Tab.SHOWS

        // Keep topBar <-> active content grid vertical focus links exact on every tab.
        val downTarget = if (activeTab == Tab.HOME) R.id.homeGrid else R.id.filterGrid
        listOf(
            binding.tabHome,
            binding.tabMovies,
            binding.tabShows,
            binding.searchBtn,
            binding.refreshBtn,
            binding.settingsBtn,
        ).forEach { it.nextFocusDownId = downTarget }

        binding.homeGrid.nextFocusUpId = R.id.tabHome
        binding.filterGrid.nextFocusUpId = when (activeTab) {
            Tab.MOVIES -> R.id.tabMovies
            Tab.SHOWS -> R.id.tabShows
            Tab.HOME -> R.id.tabHome
        }
    }

    private fun loadLibrary(showSpinner: Boolean) {
        if (loading) return
        loading = true
        if (showSpinner) {
            binding.loadingView.visibility = View.VISIBLE
            binding.homeContainer.visibility = View.GONE
            binding.gridContainer.visibility = View.GONE
            binding.backdropLayer.visibility = View.GONE
            binding.messageView.visibility = View.GONE
        }

        lifecycleScope.launch {
            try {
                val snapshot = AureoleApp.from(this@MainActivity).libraryRepository.refreshAll()
                binding.loadingView.visibility = View.GONE
                binding.messageView.visibility = View.GONE
                renderActiveTab(snapshot)
            } catch (e: ApiException) {
                binding.loadingView.visibility = View.GONE
                if (e.isUnauthorized) {
                    AureoleApp.from(this@MainActivity).sessionStore.clearSession()
                    AureoleApp.from(this@MainActivity).libraryRepository.clear()
                    openLogin()
                    return@launch
                }
                showMessage(e.message)
            } catch (e: Exception) {
                binding.loadingView.visibility = View.GONE
                showMessage(e.message ?: getString(R.string.state_error_generic))
            } finally {
                loading = false
            }
        }
    }

    private fun renderActiveTab(snapshot: LibrarySnapshot) {
        lastRenderedSnapshot = snapshot
        updateAvatarInitial()
        binding.loadingView.visibility = View.GONE
        binding.messageView.visibility = View.GONE
        when (activeTab) {
            Tab.HOME -> renderHome(snapshot)
            Tab.MOVIES, Tab.SHOWS -> renderGrid(snapshot)
        }
    }

    private fun renderHome(snapshot: LibrarySnapshot) {
        binding.gridContainer.visibility = View.GONE
        val repo = AureoleApp.from(this).libraryRepository
        val shelves = repo.exploreShelves
        val hasExplore = repo.canExplore && shelves?.hasAnyContent == true
        val sections = mutableListOf<HomeSection>()

        if (snapshot.continueEntries.isNotEmpty()) {
            sections += HomeSection.ContinueRow(
                title = getString(R.string.row_continue),
                subtitle = "Chạm để phát tiếp từ vị trí dừng",
                entries = snapshot.continueEntries,
            )
        }

        if (repo.canExplore && shelves != null && shelves.hasAnyContent) {
            // HolyArrs-inspired per-page deduplication ledger:
            // Streaming Top 10 rows stay 100% intact, and non-streaming Home rows
            // skip already-shown canonical `kind:tmdbId` titles (with safe minItems backfill).
            val ledger = CrossRowLedger()
            shelves.streaming.forEach { ledger.record(it.items.take(10)) }

            // 2 dynamic taste-driven rows (by learned year/era & by highest rating) placed BEFORE Streaming.
            listOfNotNull(shelves.discovery?.byYear, shelves.discovery?.byRating).forEach { shelf ->
                val unique = ledger.filter(shelf.items, minItems = 6)
                if (unique.isNotEmpty()) {
                    sections += HomeSection.ExploreRow(
                        sectionId = shelf.id.ifBlank { "taste_${sections.size}" },
                        title = shelf.title,
                        subtitle = shelf.subtitle.takeIf { it.isNotBlank() },
                        seeAllLabel = "Xem tất cả →",
                        seeAllSpec = ExploreCatalogs.specForShelf(shelf),
                        items = unique,
                    )
                }
            }

            // Streaming platform movie shelves directly on Home (no clunky platform button strip, no going deeper).
            for (shelf in shelves.streaming) {
                if (shelf.items.isNotEmpty()) {
                    val p = shelf.platform
                    sections += HomeSection.ExploreRow(
                        sectionId = "streaming:${p.id}",
                        title = p.name,
                        subtitle = p.subtitle,
                        brandLogoAssetPath = p.assetPath,
                        seeAllLabel = "Xem tất cả →",
                        seeAllSpec = ExploreCatalogs.specForPlatform(p),
                        showRankNumbers = true,
                        items = shelf.items,
                    )
                }
            }

            val trending = ledger.filter(shelves.discovery?.trending.orEmpty(), minItems = 6)
            if (trending.isNotEmpty()) {
                sections += HomeSection.ExploreRow(
                    sectionId = "explore_trending",
                    title = "Xu hướng & Phim mới nổi",
                    subtitle = "Phim nổi bật 2025–2026 xếp theo độ hợp gu",
                    seeAllLabel = "Xem tất cả →",
                    seeAllSpec = ExploreCatalogs.specTrending(),
                    items = trending,
                )
            }

            val forYou = shelves.forYou
            val forYouItems = ledger.filter(forYou?.items.orEmpty(), minItems = 6)
            if (forYou != null && forYouItems.isNotEmpty()) {
                sections += HomeSection.ExploreRow(
                    sectionId = "explore_for_you",
                    title = "Gợi ý cho bạn",
                    subtitle = forYou.tasteSummary.takeIf { it.isNotEmpty() }?.joinToString(" · ")
                        ?: "Phim lẻ & phim bộ hợp gu nhất",
                    seeAllLabel = "Xem tất cả →",
                    seeAllSpec = ExploreCatalogs.specForYou(),
                    items = forYouItems,
                )
            }

            val because = shelves.because
            val becauseItems = ledger.filter(because?.items.orEmpty(), minItems = 6)
            if (because != null && becauseItems.isNotEmpty()) {
                sections += HomeSection.ExploreRow(
                    sectionId = "explore_because",
                    title = because.seedName,
                    eyebrow = "VÌ BẠN ĐÃ XEM",
                    seedPosterUrl = because.seedPoster?.takeIf { it.isNotBlank() },
                    items = becauseItems,
                )
            }

            val hiddenGems = ledger.filter(shelves.discovery?.hiddenGems.orEmpty(), minItems = 6)
            if (hiddenGems.isNotEmpty()) {
                sections += HomeSection.ExploreRow(
                    sectionId = "explore_hidden_gems",
                    title = "Phim hay ít người biết",
                    subtitle = "Phim điểm cao ★ 7.4+ hợp gu của bạn",
                    seeAllLabel = "Xem tất cả →",
                    seeAllSpec = ExploreCatalogs.specHiddenGems(),
                    items = hiddenGems,
                )
            }

            val acclaimed = ledger.filter(shelves.discovery?.acclaimed.orEmpty(), minItems = 6)
            if (acclaimed.isNotEmpty()) {
                sections += HomeSection.ExploreRow(
                    sectionId = "explore_acclaimed",
                    title = "Kinh điển điểm cao",
                    subtitle = "Tác phẩm đạt điểm đánh giá 8.0+",
                    seeAllLabel = "Xem tất cả 8.0+ →",
                    seeAllSpec = ExploreCatalogs.specAcclaimed(),
                    items = acclaimed,
                )
            }

            sections += HomeSection.MoodsRow(
                title = "Chọn theo tâm trạng",
                subtitle = "Bộ sưu tập theo chủ đề & cảm xúc",
                moods = ExploreCatalogs.MOOD_COLLECTIONS,
            )

            if (snapshot.shows.isNotEmpty()) {
                val showCards = snapshot.shows.take(20).map { BrowseCard.ShowCard(it) }
                sections += HomeSection.PosterRow(
                    sectionId = "server_shows",
                    title = "Phim bộ trên máy chủ",
                    subtitle = "Có sẵn ngay trên máy chủ Aureole",
                    showAvailableBadge = true,
                    cards = showCards,
                )
            }
        } else {
            // Fallback for accounts without Explore permission or offline Explore catalog.
            if (snapshot.recommendedCards.isNotEmpty()) {
                sections += HomeSection.PosterRow(
                    sectionId = "recommended",
                    title = getString(R.string.row_recommended),
                    cards = snapshot.recommendedCards,
                )
            }
            if (snapshot.movies.isNotEmpty()) {
                val movieCards = snapshot.movies.take(20).map { BrowseCard.MovieCard(it, snapshot.progressById[it.id]) }
                sections += HomeSection.PosterRow(
                    sectionId = "movies",
                    title = getString(R.string.row_movies),
                    cards = movieCards,
                )
            }
            if (snapshot.shows.isNotEmpty()) {
                val showCards = snapshot.shows.take(20).map { BrowseCard.ShowCard(it) }
                sections += HomeSection.PosterRow(
                    sectionId = "shows",
                    title = getString(R.string.row_shows),
                    cards = showCards,
                )
            }
            if (snapshot.vietnameseMovies.isNotEmpty()) {
                val vnCards = snapshot.vietnameseMovies.take(18).map { BrowseCard.MovieCard(it, snapshot.progressById[it.id]) }
                sections += HomeSection.PosterRow(
                    sectionId = "vietnamese",
                    title = getString(R.string.row_vietnamese),
                    cards = vnCards,
                )
            }
            if (snapshot.topRatedCards.isNotEmpty()) {
                sections += HomeSection.PosterRow(
                    sectionId = "top_rated",
                    title = getString(R.string.row_top_rated),
                    cards = snapshot.topRatedCards,
                )
            }
        }

        if (sections.isEmpty()) {
            binding.homeContainer.visibility = View.GONE
            binding.backdropLayer.visibility = View.GONE
            showMessage(getString(R.string.state_empty_library))
            return
        }

        binding.backdropLayer.visibility = View.VISIBLE
        binding.homeContainer.visibility = View.VISIBLE

        // Seed the top cinema stage with the first item if not yet set.
        if (lastStageKey == null) {
            val firstContinue = snapshot.continueEntries.firstOrNull()
            val firstExplore = shelves?.discovery?.byYear?.items?.firstOrNull()
                ?: shelves?.discovery?.byRating?.items?.firstOrNull()
                ?: shelves?.streaming?.firstOrNull()?.items?.firstOrNull()
                ?: shelves?.discovery?.spotlight?.firstOrNull()
                ?: shelves?.discovery?.trending?.firstOrNull()
                ?: shelves?.forYou?.items?.firstOrNull()
            when {
                firstContinue != null -> updateStageFromContinue(firstContinue)
                hasExplore && firstExplore != null -> updateStageFromExplore(firstExplore)
                else -> (snapshot.recommendedCards.firstOrNull() ?: snapshot.featuredCard)?.let(::updateStageFromCard)
            }
        }

        homeAdapter.submitList(sections) {
            if (!binding.topBar.hasFocus() && !binding.homeGrid.hasFocus()) {
                binding.homeGrid.requestFocus()
            }
        }
    }

    private fun updateStageFromExplore(title: ExploreTitle) {
        val meta = mutableListOf<String>()
        meta += if (title.isShow) "Phim bộ" else "Phim lẻ"
        if (title.year > 0) meta += title.year.toString()
        if (title.duration.isNotBlank()) meta += title.duration
        if (title.quality.isNotBlank()) meta += title.quality
        if (title.primaryLang.isNotBlank()) meta += title.primaryLang
        if (title.rating > 0f) meta += String.format(Locale.US, "★ %.1f", title.rating)

        applyStage(
            StageInfo(
                key = "exp:${title.slug}",
                title = title.name,
                meta = meta.joinToString("  ·  "),
                overview = title.overview.takeIf { it.isNotBlank() }
                    ?: title.originName.takeIf { it.isNotBlank() }
                    ?: title.name,
                genres = title.genres.map { it.name }.filter { it.isNotBlank() }.joinToString("  ·  "),
                backdropUrl = title.wideUrl ?: title.posterUrl,
                logoUrl = null,
            ),
        )
    }

    private fun updateStageFromCard(card: BrowseCard) {
        val meta = mutableListOf<String>()
        val overview: String
        val genres: List<String>
        when (card) {
            is BrowseCard.MovieCard -> {
                meta += "Phim lẻ"
                card.item.year?.let { meta += it.toString() }
                card.item.runtimeMins?.let { meta += "$it phút" }
                card.item.quality?.let { meta += it }
                overview = card.item.overview.orEmpty()
                genres = card.item.title?.genres.orEmpty()
            }
            is BrowseCard.ShowCard -> {
                meta += "Phim bộ"
                card.show.year?.let { meta += it.toString() }
                if (card.show.seasons.size > 1) meta += "${card.show.seasons.size} mùa"
                meta += "${card.show.episodes.size} tập"
                card.show.quality?.let { meta += it }
                overview = card.show.overview.orEmpty()
                genres = card.show.genres
            }
        }
        card.score?.takeIf { it > 0f }?.let { meta += String.format(Locale.US, "★ %.1f", it) }

        applyStage(
            StageInfo(
                key = card.stableId,
                title = card.title,
                meta = meta.joinToString("  ·  "),
                overview = overview.ifBlank { card.subtitle },
                genres = genres.joinToString("  ·  "),
                backdropUrl = card.wideUrl ?: card.posterUrl,
                logoUrl = card.logoUrl,
            ),
        )
    }

    private fun updateStageFromContinue(entry: ContinueEntry) {
        val item = entry.item
        val meta = mutableListOf<String>()
        if (item.episodeCode != null) {
            meta += "Đang xem ${item.episodeCode}"
        } else {
            meta += "Đang xem"
        }
        item.year?.let { meta += it.toString() }
        item.quality?.let { meta += it }
        item.title?.score?.takeIf { it > 0f }?.let { meta += String.format(Locale.US, "★ %.1f", it) }

        applyStage(
            StageInfo(
                key = "c:${item.id}",
                title = item.headline,
                meta = meta.joinToString("  ·  "),
                overview = item.overview?.takeIf { it.isNotBlank() }
                    ?: item.title?.overview?.takeIf { it.isNotBlank() }
                    ?: item.name,
                genres = item.title?.genres.orEmpty().joinToString("  ·  "),
                backdropUrl = item.backdropUrl ?: item.posterUrl,
                logoUrl = item.logoUrl,
            ),
        )
    }

    private fun applyStage(info: StageInfo) {
        if (info.key == lastStageKey) return
        lastStageKey = info.key
        binding.stageMeta.text = info.meta
        binding.stageTitle.text = info.title
        binding.stageOverview.text = info.overview
        binding.stageGenres.text = info.genres
        binding.stageGenres.visibility = if (info.genres.isBlank()) View.GONE else View.VISIBLE

        // Debounce backdrop & logo load by 140 ms so rapid Left/Right scrolling stays 60fps on weak TVs.
        pendingBackdropRunnable?.let { uiHandler.removeCallbacks(it) }
        val r = Runnable {
            TvUi.loadArt(binding.stageBackdrop, info.backdropUrl, 1280, 720)
            TvUi.loadLogo(binding.stageLogo, binding.stageTitle, info.logoUrl)
        }
        pendingBackdropRunnable = r
        uiHandler.postDelayed(r, 140L)
    }

    private fun renderGrid(snapshot: LibrarySnapshot) {
        binding.homeContainer.visibility = View.GONE
        binding.backdropLayer.visibility = View.GONE
        val chips = mutableListOf<FilterChip>()
        val cards: List<BrowseCard>

        fun addChip(key: String, label: String) {
            chips += FilterChip(key, label, selected = key == activeFilterKey)
        }

        if (activeTab == Tab.MOVIES) {
            addChip(FILTER_ALL, getString(R.string.filter_all))
            addChip(FILTER_NEWEST, getString(R.string.filter_newest))
            addChip(FILTER_TOP, getString(R.string.filter_top_rated))
            if (snapshot.vietnameseMovies.isNotEmpty()) {
                addChip(FILTER_VN, getString(R.string.filter_vietnamese))
            }
            addChip(FILTER_AZ, getString(R.string.filter_az))

            val topGenres = snapshot.movies
                .flatMap { it.title?.genres.orEmpty() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(6)
                .map { it.key }
            for (g in topGenres) {
                addChip("$FILTER_GENRE_PREFIX$g", g)
            }

            val filtered = when {
                activeFilterKey == FILTER_VN -> snapshot.vietnameseMovies
                activeFilterKey.startsWith(FILTER_GENRE_PREFIX) -> {
                    val genre = activeFilterKey.removePrefix(FILTER_GENRE_PREFIX)
                    snapshot.movies.filter { m -> m.title?.genres?.any { it.equals(genre, ignoreCase = true) } == true }
                }
                else -> snapshot.movies
            }
            val sorted = when (activeFilterKey) {
                FILTER_TOP -> filtered.sortedByDescending { it.title?.score ?: 0f }
                FILTER_AZ -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
                else -> filtered.sortedWith(
                    compareByDescending<LibraryItem> { it.year ?: 0 }
                        .thenByDescending { it.title?.score ?: 0f },
                )
            }
            cards = sorted.map { BrowseCard.MovieCard(it, snapshot.progressById[it.id]) }
        } else {
            addChip(FILTER_ALL, getString(R.string.filter_all))
            addChip(FILTER_TOP, getString(R.string.filter_top_rated))
            addChip(FILTER_NEWEST, getString(R.string.filter_newest))
            addChip(FILTER_AZ, getString(R.string.filter_az))

            val sorted = when (activeFilterKey) {
                FILTER_TOP -> snapshot.shows.sortedByDescending { it.score ?: 0f }
                FILTER_NEWEST -> snapshot.shows.sortedByDescending { it.year ?: 0 }
                FILTER_AZ -> snapshot.shows.sortedBy { it.name.lowercase(Locale.ROOT) }
                else -> snapshot.shows
            }
            cards = sorted.map { BrowseCard.ShowCard(it) }
        }

        if (cards.isEmpty()) {
            binding.gridContainer.visibility = View.GONE
            showMessage(
                getString(if (activeTab == Tab.MOVIES) R.string.state_empty_movies else R.string.state_empty_shows),
            )
            return
        }

        binding.gridContainer.visibility = View.VISIBLE
        filterAdapter.submitList(chips)
        gridAdapter.submitList(cards) {
            if (gridToTop) binding.posterGrid.selectedPosition = 0
            gridToTop = false
        }
    }

    private fun openCardDetail(card: BrowseCard) {
        when (card) {
            is BrowseCard.MovieCard -> startActivity(DetailActivity.forMovie(this, card.item.id))
            is BrowseCard.ShowCard -> startActivity(DetailActivity.forShow(this, card.show.key))
        }
    }

    private fun openExploreDetail(title: ExploreTitle) {
        startActivity(ExploreDetailActivity.createIntent(this, title.slug, title.name))
    }

    private fun openPlatformCollection(platform: StreamingPlatform) {
        openCollection(ExploreCatalogs.specForPlatform(platform))
    }

    private fun openMoodCollection(mood: MoodCollection) {
        openCollection(ExploreCatalogs.specForMood(mood))
    }

    private fun openCollection(spec: ExploreCollectionSpec) {
        startActivity(CollectionActivity.createIntent(this, spec))
    }

    private fun resumeContinueEntry(entry: ContinueEntry) {
        startActivity(PlayerActivity.createIntent(this, entry.item.id, entry.progress.resumeSecs))
    }

    private fun showMessage(text: String) {
        binding.messageText.text = text
        binding.messageView.visibility = View.VISIBLE
        binding.retryBtn.requestFocus()
    }

    private fun openLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            },
        )
        finish()
    }

    private inner class FilterChipAdapter(
        private val onSelect: (FilterChip) -> Unit,
    ) : ListAdapter<FilterChip, FilterChipAdapter.VH>(CHIP_DIFF) {

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = getItem(position).key.hashCode().toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_filter_chip, parent, false) as TextView
            TvUi.applyFocusScale(tv, scale = 1.04f)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val chip = getItem(position)
            holder.textView.text = chip.label
            holder.textView.isSelected = chip.selected
            holder.textView.setOnClickListener { onSelect(chip) }
        }

        inner class VH(val textView: TextView) : RecyclerView.ViewHolder(textView)
    }

    companion object {
        private const val GRID_COLUMNS = 6

        /** Home's title moves from below the menu (56dp) to the safe area (24dp). */
        private const val HOME_LIFT_DP = 32f

        /** From below the filters (104dp) to the top of the screen (16dp); see activity_main.xml. */
        private const val GRID_LIFT_DP = 88f

        private const val FILTER_ALL = "all"
        private const val FILTER_NEWEST = "newest"
        private const val FILTER_TOP = "top"
        private const val FILTER_VN = "vn"
        private const val FILTER_AZ = "az"
        private const val FILTER_GENRE_PREFIX = "genre:"

        private val CHIP_DIFF = object : DiffUtil.ItemCallback<FilterChip>() {
            override fun areItemsTheSame(oldItem: FilterChip, newItem: FilterChip): Boolean =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: FilterChip, newItem: FilterChip): Boolean =
                oldItem == newItem
        }
    }
}
