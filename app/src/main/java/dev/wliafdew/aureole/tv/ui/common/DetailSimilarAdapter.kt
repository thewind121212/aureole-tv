package dev.wliafdew.aureole.tv.ui.common

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.databinding.ItemPosterCardBinding
import java.util.Locale

sealed class DetailGridItem {
    abstract val stableId: String

    data object Header : DetailGridItem() {
        override val stableId: String = "__detail_header__"
    }

    data class Explore(val title: ExploreTitle) : DetailGridItem() {
        override val stableId: String = "exp:${title.slug}"
    }

    data class Local(val card: BrowseCard) : DetailGridItem() {
        override val stableId: String = "loc:${card.stableId}"
    }
}

/**
 * Single zero-lag 6-column vertical RecyclerView adapter for TV Detail screens:
 * - Position 0 (span 6): persistent detail header (hero info, actions, episodes).
 * - Positions 1..N (span 1): 6-column vertical infinite-loading grid of similar titles.
 * Uses stableIds + DiffUtil so appending pages never flickers or moves focus.
 */
class DetailGridAdapter(
    private val headerView: View,
    private val onNearEnd: () -> Unit,
    private val onClickExplore: (ExploreTitle) -> Unit,
    private val onClickLocal: (BrowseCard) -> Unit = {},
) : ListAdapter<DetailGridItem, RecyclerView.ViewHolder>(DIFF) {

    init {
        setHasStableIds(true)
        submitList(listOf(DetailGridItem.Header))
    }

    override fun getItemId(position: Int): Long = when (val item = getItem(position)) {
        DetailGridItem.Header -> -1L
        else -> item.stableId.hashCode().toLong()
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        DetailGridItem.Header -> TYPE_HEADER
        is DetailGridItem.Explore -> TYPE_EXPLORE
        is DetailGridItem.Local -> TYPE_LOCAL
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == TYPE_HEADER) {
            (headerView.parent as? ViewGroup)?.removeView(headerView)
            return HeaderVH(headerView)
        }
        val binding = ItemPosterCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        TvUi.clipRounded(binding.posterImage, 8f)
        return PosterVH(binding)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            DetailGridItem.Header -> Unit
            is DetailGridItem.Explore -> (holder as PosterVH).bindExplore(item.title)
            is DetailGridItem.Local -> (holder as PosterVH).bindLocal(item.card)
        }
    }

    fun submitExplore(items: List<ExploreTitle>) {
        val list = ArrayList<DetailGridItem>(items.size + 1)
        list.add(DetailGridItem.Header)
        for (t in items) list.add(DetailGridItem.Explore(t))
        submitList(list)
    }

    fun submitLocal(items: List<BrowseCard>) {
        val list = ArrayList<DetailGridItem>(items.size + 1)
        list.add(DetailGridItem.Header)
        for (c in items) list.add(DetailGridItem.Local(c))
        submitList(list)
    }

    fun clearSimilar() {
        submitList(listOf(DetailGridItem.Header))
    }

    private class HeaderVH(view: View) : RecyclerView.ViewHolder(view)

    inner class PosterVH(private val binding: ItemPosterCardBinding) : RecyclerView.ViewHolder(binding.root) {
        init {
            TvUi.applyFocusScale(binding.root, scale = 1.045f) { hasFocus ->
                binding.titleText.alpha = if (hasFocus) 1.0f else 0.78f
                if (hasFocus) {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION && pos >= itemCount - 12) {
                        onNearEnd()
                    }
                }
            }
            binding.titleText.alpha = 0.78f
            binding.sourceBadge.visibility = View.GONE
        }

        fun bindExplore(title: ExploreTitle) {
            binding.titleText.text = title.name
            binding.subtitleText.text = title.cardSubtitle.ifBlank { " " }

            val badge = title.cardBadge
            if (!badge.isNullOrBlank()) {
                binding.qualityBadge.text = badge
                binding.qualityBadge.visibility = View.VISIBLE
            } else {
                binding.qualityBadge.visibility = View.GONE
            }

            if (title.rating > 0f) {
                binding.scoreBadge.text = String.format(Locale.US, "★ %.1f", title.rating)
                binding.scoreBadge.visibility = View.VISIBLE
            } else {
                binding.scoreBadge.visibility = View.GONE
            }

            TvUi.loadArt(binding.posterImage, title.posterUrl, 240, 350)
            binding.root.setOnClickListener { onClickExplore(title) }
        }

        fun bindLocal(card: BrowseCard) {
            binding.titleText.text = card.title
            binding.subtitleText.text = card.subtitle.ifBlank { " " }

            if (!card.badge.isNullOrBlank()) {
                binding.qualityBadge.text = card.badge
                binding.qualityBadge.visibility = View.VISIBLE
            } else {
                binding.qualityBadge.visibility = View.GONE
            }

            val score = card.score
            if (score != null && score > 0f) {
                binding.scoreBadge.text = String.format(Locale.US, "★ %.1f", score)
                binding.scoreBadge.visibility = View.VISIBLE
            } else {
                binding.scoreBadge.visibility = View.GONE
            }

            TvUi.loadArt(binding.posterImage, card.posterUrl ?: card.wideUrl, 240, 350)
            binding.root.setOnClickListener { onClickLocal(card) }
        }
    }

    companion object {
        const val SPAN_COUNT = 6
        private const val TYPE_HEADER = 0
        private const val TYPE_EXPLORE = 1
        private const val TYPE_LOCAL = 2

        private val DIFF = object : DiffUtil.ItemCallback<DetailGridItem>() {
            override fun areItemsTheSame(oldItem: DetailGridItem, newItem: DetailGridItem): Boolean =
                oldItem.stableId == newItem.stableId

            override fun areContentsTheSame(oldItem: DetailGridItem, newItem: DetailGridItem): Boolean =
                oldItem == newItem
        }

        fun configureGrid(recyclerView: RecyclerView) {
            val lm = GridLayoutManager(recyclerView.context, SPAN_COUNT).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int =
                        if (position == 0) SPAN_COUNT else 1
                }
            }
            val density = recyclerView.resources.displayMetrics.density
            recyclerView.layoutManager = lm
            recyclerView.itemAnimator = null
            recyclerView.addItemDecoration(SymmetricGridSpacingDecoration(density))
        }

        fun attachTo(recyclerView: RecyclerView, adapter: DetailGridAdapter) {
            if (recyclerView.layoutManager == null) {
                configureGrid(recyclerView)
            }
            recyclerView.adapter = adapter
        }
    }

    /** Distributes the 6 fixed-width 132dp poster cards evenly across the full padded width. */
    private class SymmetricGridSpacingDecoration(private val density: Float) : RecyclerView.ItemDecoration() {
        private val cardWidthPx = (132f * density).toInt()
        private val bottomGapPx = (12f * density).toInt()

        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State,
        ) {
            val pos = parent.getChildAdapterPosition(view)
            if (pos <= 0) {
                outRect.set(0, 0, 0, 0)
                return
            }
            val col = (pos - 1) % SPAN_COUNT
            val innerWidth = parent.width - parent.paddingLeft - parent.paddingRight
            val leftOffset = if (innerWidth > cardWidthPx * SPAN_COUNT) {
                val cellWidth = innerWidth.toFloat() / SPAN_COUNT
                val step = (innerWidth - cardWidthPx).toFloat() / (SPAN_COUNT - 1)
                ((col * step) - (col * cellWidth)).toInt().coerceAtLeast(0)
            } else {
                0
            }
            outRect.set(leftOffset, 0, 0, bottomGapPx)
        }
    }
}
