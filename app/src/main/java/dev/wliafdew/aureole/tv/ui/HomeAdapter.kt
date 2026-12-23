package dev.wliafdew.aureole.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.leanback.widget.BaseGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.size.Precision
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ContinueEntry
import dev.wliafdew.aureole.tv.data.model.ExploreCollectionSpec
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.data.model.MoodCollection
import dev.wliafdew.aureole.tv.data.model.StreamingPlatform
import dev.wliafdew.aureole.tv.databinding.ItemHomeRowBinding
import dev.wliafdew.aureole.tv.ui.common.ContinueCardAdapter
import dev.wliafdew.aureole.tv.ui.common.ExplorePosterAdapter
import dev.wliafdew.aureole.tv.ui.common.MoodCardAdapter
import dev.wliafdew.aureole.tv.ui.common.PlatformCardAdapter
import dev.wliafdew.aureole.tv.ui.common.PosterCardAdapter
import dev.wliafdew.aureole.tv.ui.common.TvUi

sealed class HomeSection {
    abstract val sectionId: String

    data class ContinueRow(
        val title: String,
        val subtitle: String? = null,
        val entries: List<ContinueEntry>,
    ) : HomeSection() {
        override val sectionId: String = "continue"
    }

    data class PlatformsRow(
        val title: String,
        val subtitle: String?,
        val platforms: List<StreamingPlatform>,
    ) : HomeSection() {
        override val sectionId: String = "platforms"
    }

    data class ExploreRow(
        override val sectionId: String,
        val title: String,
        val eyebrow: String? = null,
        val subtitle: String? = null,
        val brandLogoAssetPath: String? = null,
        val seedPosterUrl: String? = null,
        val seeAllLabel: String = "Xem tất cả →",
        val seeAllSpec: ExploreCollectionSpec? = null,
        val showRankNumbers: Boolean = false,
        val items: List<ExploreTitle>,
    ) : HomeSection()

    data class MoodsRow(
        val title: String,
        val subtitle: String?,
        val moods: List<MoodCollection>,
    ) : HomeSection() {
        override val sectionId: String = "moods"
    }

    data class PosterRow(
        override val sectionId: String,
        val title: String,
        val subtitle: String? = null,
        val showAvailableBadge: Boolean = false,
        val cards: List<BrowseCard>,
    ) : HomeSection()
}

/**
 * Home rows matching the Aureole web app, backed by Leanback HorizontalGridViews:
 * - Clean single-row-per-step D-pad vertical navigation under the pinned dynamic cinema banner.
 * - Symmetric WINDOW_ALIGN_BOTH_EDGE (50%/50%) smooth horizontal scrolling forward & backward.
 * - Unified 18dp visual artwork spacing across every card row.
 */
class HomeAdapter(
    private val onFocusCard: (BrowseCard) -> Unit,
    private val onFocusContinue: (ContinueEntry) -> Unit,
    private val onFocusExplore: (ExploreTitle) -> Unit,
    private val onOpenCard: (BrowseCard) -> Unit,
    private val onContinueClick: (ContinueEntry) -> Unit,
    private val onOpenExplore: (ExploreTitle) -> Unit,
    private val onOpenPlatform: (StreamingPlatform) -> Unit,
    private val onOpenMood: (MoodCollection) -> Unit,
    private val onOpenCollection: (ExploreCollectionSpec) -> Unit,
) : ListAdapter<HomeSection, RecyclerView.ViewHolder>(DIFF) {

    private val posterPool = RecyclerView.RecycledViewPool().apply {
        setMaxRecycledViews(0, 24)
    }
    private val explorePool = RecyclerView.RecycledViewPool().apply {
        setMaxRecycledViews(ExplorePosterAdapter.TYPE_POSTER, 48)
        setMaxRecycledViews(ExplorePosterAdapter.TYPE_SEE_ALL, 12)
    }

    private val selectedPositions = HashMap<String, Int>()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = getItem(position).sectionId.hashCode().toLong()

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HomeSection.ContinueRow -> TYPE_CONTINUE
        is HomeSection.PlatformsRow -> TYPE_PLATFORMS
        is HomeSection.ExploreRow -> TYPE_EXPLORE
        is HomeSection.MoodsRow -> TYPE_MOODS
        is HomeSection.PosterRow -> TYPE_POSTER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemHomeRowBinding.inflate(inflater, parent, false)
        TvUi.clipRounded(binding.becausePoster, 6f)
        TvUi.applyFocusScale(binding.seeAllBtn, scale = 1.05f)
        return when (viewType) {
            TYPE_CONTINUE -> ContinueRowVH(binding)
            TYPE_PLATFORMS -> PlatformsRowVH(binding)
            TYPE_EXPLORE -> ExploreRowVH(binding)
            TYPE_MOODS -> MoodsRowVH(binding)
            else -> PosterRowVH(binding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val section = getItem(position)) {
            is HomeSection.ContinueRow -> (holder as ContinueRowVH).bind(section)
            is HomeSection.PlatformsRow -> (holder as PlatformsRowVH).bind(section)
            is HomeSection.ExploreRow -> (holder as ExploreRowVH).bind(section)
            is HomeSection.MoodsRow -> (holder as MoodsRowVH).bind(section)
            is HomeSection.PosterRow -> (holder as PosterRowVH).bind(section)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        when (holder) {
            is ContinueRowVH -> holder.saveSelected()
            is PlatformsRowVH -> holder.saveSelected()
            is ExploreRowVH -> holder.saveSelected()
            is MoodsRowVH -> holder.saveSelected()
            is PosterRowVH -> holder.saveSelected()
        }
    }

    private fun configureHorizontalGrid(grid: androidx.leanback.widget.HorizontalGridView, spacingDp: Int) {
        val density = grid.resources.displayMetrics.density
        grid.setHorizontalSpacing((spacingDp * density).toInt())
        grid.windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
        grid.windowAlignmentOffset = 0
        grid.windowAlignmentOffsetPercent = 50f
        grid.itemAlignmentOffset = 0
        grid.itemAlignmentOffsetPercent = 50f
        grid.itemAnimator = null
        grid.setHasFixedSize(true)
    }

    private fun bindHeader(
        binding: ItemHomeRowBinding,
        title: String,
        count: Int?,
        eyebrow: String? = null,
        subtitle: String? = null,
        brandLogoAssetPath: String? = null,
        seedPosterUrl: String? = null,
        seeAllLabel: String = "Xem tất cả →",
        seeAllSpec: ExploreCollectionSpec? = null,
    ) {
        if (!brandLogoAssetPath.isNullOrBlank()) {
            binding.rowBrandLogo.visibility = View.VISIBLE
            binding.rowBrandLogo.contentDescription = title
            binding.rowTitle.visibility = View.GONE
            if (binding.rowBrandLogo.tag != brandLogoAssetPath) {
                binding.rowBrandLogo.tag = brandLogoAssetPath
                binding.rowBrandLogo.load(brandLogoAssetPath) {
                    size(260, 56)
                    precision(Precision.INEXACT)
                }
            }
        } else {
            binding.rowBrandLogo.visibility = View.GONE
            binding.rowBrandLogo.tag = null
            binding.rowTitle.visibility = View.VISIBLE
            binding.rowTitle.text = title
        }
        // Keep row titles clean on TV without noisy item-count badges (20, 30, etc.).
        binding.rowCount.visibility = View.GONE

        if (!eyebrow.isNullOrBlank()) {
            binding.rowEyebrow.text = eyebrow
            binding.rowEyebrow.visibility = View.VISIBLE
        } else {
            binding.rowEyebrow.visibility = View.GONE
        }

        if (!subtitle.isNullOrBlank()) {
            binding.rowSubtitle.text = subtitle
            binding.rowSubtitle.visibility = View.VISIBLE
        } else {
            binding.rowSubtitle.visibility = View.GONE
        }

        if (!seedPosterUrl.isNullOrBlank()) {
            binding.becausePoster.visibility = View.VISIBLE
            TvUi.loadArt(binding.becausePoster, seedPosterUrl, 100, 150)
        } else {
            binding.becausePoster.visibility = View.GONE
        }

        // Never show a focusable corner button above rows (steals DPAD_UP mid-row);
        // "Xem thêm →" lives cleanly as the trailing card at the end of each horizontal rail.
        binding.seeAllBtn.visibility = View.GONE
        binding.seeAllBtn.setOnClickListener(null)
    }

    inner class ContinueRowVH(private val binding: ItemHomeRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private val adapter = ContinueCardAdapter(
            onFocusEntry = onFocusContinue,
            onClick = onContinueClick,
        )
        private var boundId: String? = null

        init {
            configureHorizontalGrid(binding.rowGrid, spacingDp = 8)
            val h = (146 * binding.root.resources.displayMetrics.density).toInt()
            binding.rowGrid.layoutParams = binding.rowGrid.layoutParams.apply { height = h }
            binding.rowGrid.adapter = adapter
        }

        fun bind(section: HomeSection.ContinueRow) {
            val changed = boundId != section.sectionId
            boundId = section.sectionId
            bindHeader(binding, section.title, section.entries.size, subtitle = section.subtitle)
            adapter.submitList(section.entries)
            if (changed) {
                selectedPositions[section.sectionId]?.let { pos ->
                    if (pos in section.entries.indices) binding.rowGrid.selectedPosition = pos
                }
            }
        }

        fun saveSelected() {
            boundId?.let { selectedPositions[it] = binding.rowGrid.selectedPosition }
        }
    }

    inner class PlatformsRowVH(private val binding: ItemHomeRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private val adapter = PlatformCardAdapter(onClick = onOpenPlatform)
        private var boundId: String? = null

        init {
            configureHorizontalGrid(binding.rowGrid, spacingDp = 10)
            val h = (108 * binding.root.resources.displayMetrics.density).toInt()
            binding.rowGrid.layoutParams = binding.rowGrid.layoutParams.apply { height = h }
            binding.rowGrid.adapter = adapter
        }

        fun bind(section: HomeSection.PlatformsRow) {
            boundId = section.sectionId
            bindHeader(binding, section.title, section.platforms.size, subtitle = section.subtitle)
            adapter.submit(section.platforms)
            selectedPositions[section.sectionId]?.let { pos ->
                if (pos in section.platforms.indices) binding.rowGrid.selectedPosition = pos
            }
        }

        fun saveSelected() {
            boundId?.let { selectedPositions[it] = binding.rowGrid.selectedPosition }
        }
    }

    inner class ExploreRowVH(private val binding: ItemHomeRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private val adapter = ExplorePosterAdapter(
            onFocusTitle = onFocusExplore,
            showExploreBadge = false,
            onClick = onOpenExplore,
        )
        private var boundId: String? = null

        init {
            configureHorizontalGrid(binding.rowGrid, spacingDp = 6)
            val h = (236 * binding.root.resources.displayMetrics.density).toInt()
            binding.rowGrid.layoutParams = binding.rowGrid.layoutParams.apply { height = h }
            binding.rowGrid.setRecycledViewPool(explorePool)
            binding.rowGrid.adapter = adapter
        }

        fun bind(section: HomeSection.ExploreRow) {
            val changed = boundId != section.sectionId
            boundId = section.sectionId
            bindHeader(
                binding = binding,
                title = section.title,
                count = if (section.brandLogoAssetPath != null) null else section.items.size,
                eyebrow = section.eyebrow,
                subtitle = section.subtitle,
                brandLogoAssetPath = section.brandLogoAssetPath,
                seedPosterUrl = section.seedPosterUrl,
                seeAllLabel = section.seeAllLabel,
                seeAllSpec = section.seeAllSpec,
            )
            val spec = section.seeAllSpec
            adapter.submitTitles(
                items = section.items,
                seeAllLabel = section.seeAllLabel,
                showRankNumbers = section.showRankNumbers,
                onSeeAll = if (spec != null) ({ onOpenCollection(spec) }) else null,
            )
            if (changed) {
                selectedPositions[section.sectionId]?.let { pos ->
                    if (pos in section.items.indices) binding.rowGrid.selectedPosition = pos
                }
            }
        }

        fun saveSelected() {
            boundId?.let { selectedPositions[it] = binding.rowGrid.selectedPosition }
        }
    }

    inner class MoodsRowVH(private val binding: ItemHomeRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private val adapter = MoodCardAdapter(onClick = onOpenMood)
        private var boundId: String? = null

        init {
            configureHorizontalGrid(binding.rowGrid, spacingDp = 10)
            val h = (140 * binding.root.resources.displayMetrics.density).toInt()
            binding.rowGrid.layoutParams = binding.rowGrid.layoutParams.apply { height = h }
            binding.rowGrid.adapter = adapter
        }

        fun bind(section: HomeSection.MoodsRow) {
            val changed = boundId != section.sectionId
            boundId = section.sectionId
            bindHeader(binding, section.title, null, subtitle = section.subtitle)
            adapter.submitList(section.moods)
            if (changed) {
                selectedPositions[section.sectionId]?.let { pos ->
                    if (pos in section.moods.indices) binding.rowGrid.selectedPosition = pos
                }
            }
        }

        fun saveSelected() {
            boundId?.let { selectedPositions[it] = binding.rowGrid.selectedPosition }
        }
    }

    inner class PosterRowVH(private val binding: ItemHomeRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private var boundId: String? = null
        private var badgeShown: Boolean = false
        private var adapter = PosterCardAdapter(
            onFocusCard = onFocusCard,
            showAvailableBadge = false,
            onClick = onOpenCard,
        )

        init {
            configureHorizontalGrid(binding.rowGrid, spacingDp = 6)
            val h = (236 * binding.root.resources.displayMetrics.density).toInt()
            binding.rowGrid.layoutParams = binding.rowGrid.layoutParams.apply { height = h }
            binding.rowGrid.setRecycledViewPool(posterPool)
            binding.rowGrid.adapter = adapter
        }

        fun bind(section: HomeSection.PosterRow) {
            val changed = boundId != section.sectionId
            boundId = section.sectionId
            if (badgeShown != section.showAvailableBadge) {
                badgeShown = section.showAvailableBadge
                adapter = PosterCardAdapter(
                    onFocusCard = onFocusCard,
                    showAvailableBadge = badgeShown,
                    onClick = onOpenCard,
                )
                binding.rowGrid.adapter = adapter
            }
            bindHeader(binding, section.title, section.cards.size, subtitle = section.subtitle)
            adapter.submitList(section.cards)
            if (changed) {
                selectedPositions[section.sectionId]?.let { pos ->
                    if (pos in section.cards.indices) binding.rowGrid.selectedPosition = pos
                }
            }
        }

        fun saveSelected() {
            boundId?.let { selectedPositions[it] = binding.rowGrid.selectedPosition }
        }
    }

    companion object {
        private const val TYPE_CONTINUE = 1
        private const val TYPE_PLATFORMS = 2
        private const val TYPE_EXPLORE = 3
        private const val TYPE_MOODS = 4
        private const val TYPE_POSTER = 5

        private val DIFF = object : DiffUtil.ItemCallback<HomeSection>() {
            override fun areItemsTheSame(oldItem: HomeSection, newItem: HomeSection): Boolean =
                oldItem.sectionId == newItem.sectionId

            override fun areContentsTheSame(oldItem: HomeSection, newItem: HomeSection): Boolean =
                oldItem == newItem
        }
    }
}
