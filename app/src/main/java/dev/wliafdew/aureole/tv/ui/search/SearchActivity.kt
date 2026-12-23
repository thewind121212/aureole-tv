package dev.wliafdew.aureole.tv.ui.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.leanback.widget.BaseGridView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ExploreCatalogQuery
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.databinding.ActivitySearchBinding
import dev.wliafdew.aureole.tv.databinding.ItemPosterCardBinding
import dev.wliafdew.aureole.tv.ui.common.TvUi
import dev.wliafdew.aureole.tv.ui.detail.DetailActivity
import dev.wliafdew.aureole.tv.ui.explore.ExploreDetailActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

class SearchActivity : AppCompatActivity() {

    private enum class Scope { ALL, LIBRARY, EXPLORE }

    private sealed class SearchResult {
        abstract val stableId: String
        data class Library(val card: BrowseCard) : SearchResult() {
            override val stableId: String = "lib:${card.stableId}"
        }
        data class Explore(val title: ExploreTitle) : SearchResult() {
            override val stableId: String = "exp:${title.slug}"
        }
    }

    private lateinit var binding: ActivitySearchBinding
    private lateinit var resultsAdapter: SearchResultsAdapter

    private var query: String = ""
    private var scope: Scope = Scope.ALL
    private var libraryResults: List<BrowseCard> = emptyList()
    private var exploreResults: List<ExploreTitle> = emptyList()
    private var exploreSearchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        TvUi.applyFocusScale(binding.backBtn, scale = 1.07f)
        TooltipCompat.setTooltipText(binding.backBtn, getString(R.string.action_back))
        binding.backBtn.setOnClickListener { finish() }

        listOf(binding.scopeAllBtn, binding.scopeLibraryBtn, binding.scopeExploreBtn).forEach {
            TvUi.applyFocusScale(it, scale = 1.04f)
        }
        binding.scopeAllBtn.setOnClickListener { selectScope(Scope.ALL) }
        binding.scopeLibraryBtn.setOnClickListener { selectScope(Scope.LIBRARY) }
        binding.scopeExploreBtn.setOnClickListener { selectScope(Scope.EXPLORE) }

        setupKeyboard()
        setupPresets()
        setupResultsGrid()

        updateScopeUi()
        updateQueryUi()
        triggerSearch(immediate = true)
        binding.keyboardGrid.post {
            binding.keyboardGrid.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
        }
    }

    private fun setupKeyboard() {
        val keys = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".map { it.toString() }
        binding.keyboardGrid.layoutManager = GridLayoutManager(this, 6)
        binding.keyboardGrid.itemAnimator = null
        binding.keyboardGrid.adapter = KeyboardAdapter(keys) { key ->
            appendQuery(key.lowercase(Locale.ROOT))
        }

        listOf(binding.keySpaceBtn, binding.keyBackBtn, binding.keyClearBtn).forEach {
            TvUi.applyFocusScale(it, scale = 1.04f)
        }
        binding.keySpaceBtn.setOnClickListener { appendQuery(" ") }
        binding.keyBackBtn.setOnClickListener { backspaceQuery() }
        binding.keyClearBtn.setOnClickListener { clearQuery() }
    }

    private fun setupPresets() {
        val presets = listOf("Squid", "Boys", "Việt Nam", "Hàn Quốc", "2026", "Hành động")
        val density = resources.displayMetrics.density
        binding.presetsGrid.apply {
            setHorizontalSpacing((6 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = 0
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = PresetAdapter(presets) { preset ->
                query = preset
                updateQueryUi()
                triggerSearch(immediate = true)
            }
        }
    }

    private fun setupResultsGrid() {
        val density = resources.displayMetrics.density
        resultsAdapter = SearchResultsAdapter { result ->
            when (result) {
                is SearchResult.Library -> when (val c = result.card) {
                    is BrowseCard.MovieCard -> startActivity(DetailActivity.forMovie(this, c.item.id))
                    is BrowseCard.ShowCard -> startActivity(DetailActivity.forShow(this, c.show.key))
                }
                is SearchResult.Explore -> {
                    startActivity(ExploreDetailActivity.createIntent(this, result.title.slug, result.title.name))
                }
            }
        }
        TvUi.clipTop(binding.resultsGrid)
        binding.resultsGrid.apply {
            setNumColumns(4)
            setHorizontalSpacing((6 * density).toInt())
            setVerticalSpacing((12 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (12 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = resultsAdapter
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Allow Bluetooth / USB physical keyboard typing on TV directly too.
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                if (query.isNotEmpty()) {
                    backspaceQuery()
                    return true
                }
            } else {
                val ch = event.unicodeChar
                if (ch in 32..126) {
                    appendQuery(ch.toChar().toString())
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun appendQuery(str: String) {
        if (query.length >= 36) return
        query += str
        updateQueryUi()
        triggerSearch(immediate = false)
    }

    private fun backspaceQuery() {
        if (query.isEmpty()) return
        query = query.dropLast(1)
        updateQueryUi()
        triggerSearch(immediate = false)
    }

    private fun clearQuery() {
        query = ""
        updateQueryUi()
        triggerSearch(immediate = true)
    }

    private fun selectScope(next: Scope) {
        if (scope == next) return
        scope = next
        updateScopeUi()
        renderMergedResults()
    }

    private fun updateScopeUi() {
        binding.scopeAllBtn.isSelected = scope == Scope.ALL
        binding.scopeLibraryBtn.isSelected = scope == Scope.LIBRARY
        binding.scopeExploreBtn.isSelected = scope == Scope.EXPLORE
    }

    private fun updateQueryUi() {
        if (query.isBlank()) {
            binding.queryDisplay.text = "Nhập tên phim, thể loại…"
            binding.queryDisplay.setTextColor(getColor(R.color.text_muted))
        } else {
            binding.queryDisplay.text = query
            binding.queryDisplay.setTextColor(getColor(R.color.text_primary))
        }
    }

    private fun triggerSearch(immediate: Boolean) {
        val repo = AureoleApp.from(this).libraryRepository
        val trimmed = query.trim()

        // 1. Instant local server library search (Vietnamese diacritic-insensitive)
        val snap = repo.snapshot
        libraryResults = if (snap == null) {
            emptyList()
        } else if (trimmed.isEmpty()) {
            snap.recommendedCards.take(4)
        } else {
            val needle = normalize(trimmed)
            val allCards: List<BrowseCard> =
                snap.movies.map { BrowseCard.MovieCard(it, snap.progressById[it.id]) } +
                    snap.shows.map { BrowseCard.ShowCard(it) }
            allCards.filter { card ->
                val haystack = when (card) {
                    is BrowseCard.MovieCard -> "${card.title} ${card.item.title?.name.orEmpty()} ${card.item.title?.genres.orEmpty().joinToString(" ")} ${card.item.year ?: ""}"
                    is BrowseCard.ShowCard -> "${card.title} ${card.show.title?.name.orEmpty()} ${card.show.genres.joinToString(" ")} ${card.show.year ?: ""}"
                }
                normalize(haystack).contains(needle)
            }.take(24)
        }

        // 2. Explore search (cached trending when empty; debounced live API query when non-empty)
        exploreSearchJob?.cancel()
        if (!repo.canExplore) {
            exploreResults = emptyList()
            binding.searchSpinner.visibility = View.GONE
            renderMergedResults()
            return
        }

        if (trimmed.isEmpty()) {
            exploreResults = repo.exploreShelves?.discovery?.trending.orEmpty().take(12)
            binding.searchSpinner.visibility = View.GONE
            renderMergedResults()
            return
        }

        renderMergedResults()
        exploreSearchJob = lifecycleScope.launch {
            if (!immediate) delay(280L)
            binding.searchSpinner.visibility = View.VISIBLE
            try {
                val res = AureoleApp.from(this@SearchActivity).api.exploreCatalog(
                    ExploreCatalogQuery(q = trimmed, limit = 24),
                )
                exploreResults = res.items
            } catch (_: Exception) {
                exploreResults = emptyList()
            } finally {
                binding.searchSpinner.visibility = View.GONE
                renderMergedResults()
            }
        }
    }

    private fun renderMergedResults() {
        val libCount = libraryResults.size
        val expCount = exploreResults.size
        binding.scopeAllBtn.text = "Tất cả (${libCount + expCount})"
        binding.scopeLibraryBtn.text = "Thư viện ($libCount)"
        binding.scopeExploreBtn.text = "Khám phá ($expCount)"

        val merged = mutableListOf<SearchResult>()
        if (scope == Scope.ALL || scope == Scope.LIBRARY) {
            libraryResults.mapTo(merged) { SearchResult.Library(it) }
        }
        if (scope == Scope.ALL || scope == Scope.EXPLORE) {
            exploreResults.mapTo(merged) { SearchResult.Explore(it) }
        }

        val trimmed = query.trim()
        binding.resultsHeading.text = if (trimmed.isEmpty()) {
            "Xu hướng & Nổi bật"
        } else {
            "Kết quả cho \"$trimmed\" (${merged.size})"
        }

        resultsAdapter.submitList(merged)
        if (merged.isEmpty() && binding.searchSpinner.visibility != View.VISIBLE) {
            binding.emptyResultsText.text = if (trimmed.isEmpty()) {
                "Nhập tên phim bằng bàn phím bên trái."
            } else {
                "Không tìm thấy phim phù hợp với \"$trimmed\"."
            }
            binding.emptyResultsText.visibility = View.VISIBLE
        } else {
            binding.emptyResultsText.visibility = View.GONE
        }
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .replace('đ', 'd')

    private class KeyboardAdapter(
        private val keys: List<String>,
        private val onKey: (String) -> Unit,
    ) : RecyclerView.Adapter<KeyboardAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_kbd_key, parent, false) as TextView
            val lp = tv.layoutParams as ViewGroup.MarginLayoutParams
            val m = (2 * parent.resources.displayMetrics.density).toInt()
            lp.setMargins(m, m, m, m)
            TvUi.applyFocusScale(tv, scale = 1.07f)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val k = keys[position]
            holder.tv.text = k
            holder.tv.setOnClickListener { onKey(k) }
        }

        override fun getItemCount(): Int = keys.size

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }

    private class PresetAdapter(
        private val items: List<String>,
        private val onClick: (String) -> Unit,
    ) : RecyclerView.Adapter<PresetAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_filter_chip, parent, false) as TextView
            TvUi.applyFocusScale(tv, scale = 1.05f)
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val label = items[position]
            holder.tv.text = label
            holder.tv.setOnClickListener { onClick(label) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }

    private class SearchResultsAdapter(
        private val onClick: (SearchResult) -> Unit,
    ) : ListAdapter<SearchResult, SearchResultsAdapter.VH>(DIFF) {

        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = getItem(position).stableId.hashCode().toLong()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemPosterCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.clipRounded(b.posterImage, 8f)
            TvUi.applyFocusScale(b.root, scale = 1.045f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = getItem(position)
            val b = holder.binding
            when (item) {
                is SearchResult.Library -> {
                    val c = item.card
                    b.titleText.text = c.title
                    b.subtitleText.text = c.subtitle.ifBlank { " " }
                    if (!c.badge.isNullOrBlank()) {
                        b.qualityBadge.text = c.badge
                        b.qualityBadge.visibility = View.VISIBLE
                    } else {
                        b.qualityBadge.visibility = View.GONE
                    }
                    val sc = c.score
                    if (sc != null && sc > 0f) {
                        b.scoreBadge.text = String.format(Locale.US, "★ %.1f", sc)
                        b.scoreBadge.visibility = View.VISIBLE
                    } else {
                        b.scoreBadge.visibility = View.GONE
                    }
                    b.sourceBadge.text = "Có sẵn"
                    b.sourceBadge.setBackgroundResource(R.drawable.bg_source_library)
                    b.sourceBadge.setTextColor(b.root.context.getColor(R.color.success))
                    b.sourceBadge.visibility = View.VISIBLE
                    TvUi.loadArt(b.posterImage, c.posterUrl ?: c.wideUrl, 240, 350)
                }
                is SearchResult.Explore -> {
                    val t = item.title
                    b.titleText.text = t.name
                    b.subtitleText.text = t.cardSubtitle.ifBlank { " " }
                    val badge = t.cardBadge
                    if (!badge.isNullOrBlank()) {
                        b.qualityBadge.text = badge
                        b.qualityBadge.visibility = View.VISIBLE
                    } else {
                        b.qualityBadge.visibility = View.GONE
                    }
                    if (t.rating > 0f) {
                        b.scoreBadge.text = String.format(Locale.US, "★ %.1f", t.rating)
                        b.scoreBadge.visibility = View.VISIBLE
                    } else {
                        b.scoreBadge.visibility = View.GONE
                    }
                    b.sourceBadge.text = "Khám phá"
                    b.sourceBadge.setBackgroundResource(R.drawable.bg_source_explore)
                    b.sourceBadge.setTextColor(b.root.context.getColor(R.color.glow))
                    b.sourceBadge.visibility = View.VISIBLE
                    TvUi.loadArt(b.posterImage, t.posterUrl, 240, 350)
                }
            }
            b.root.setOnClickListener { onClick(item) }
        }

        class VH(val binding: ItemPosterCardBinding) : RecyclerView.ViewHolder(binding.root)

        companion object {
            private val DIFF = object : DiffUtil.ItemCallback<SearchResult>() {
                override fun areItemsTheSame(oldItem: SearchResult, newItem: SearchResult): Boolean =
                    oldItem.stableId == newItem.stableId

                override fun areContentsTheSame(oldItem: SearchResult, newItem: SearchResult): Boolean =
                    oldItem == newItem
            }
        }
    }

    companion object {
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

        fun createIntent(context: Context): Intent = Intent(context, SearchActivity::class.java)
    }
}
