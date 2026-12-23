package dev.wliafdew.aureole.tv.ui.common

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.BrowseCard
import dev.wliafdew.aureole.tv.data.model.ContinueEntry
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.data.model.LanguageLabels
import dev.wliafdew.aureole.tv.data.model.MoodCollection
import dev.wliafdew.aureole.tv.data.model.StreamingPlatform
import dev.wliafdew.aureole.tv.databinding.ItemContinueCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemMoodCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemPlatformCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemPosterCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemSeeAllCardBinding
import java.util.Locale

class PosterCardAdapter(
    private val onFocusCard: ((BrowseCard) -> Unit)? = null,
    private val showAvailableBadge: Boolean = false,
    private val onClick: (BrowseCard) -> Unit,
) : ListAdapter<BrowseCard, PosterCardAdapter.VH>(DIFF) {

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = getItem(position).stableId.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemPosterCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        TvUi.clipRounded(binding.posterImage, 8f)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    inner class VH(private val binding: ItemPosterCardBinding) : RecyclerView.ViewHolder(binding.root) {
        private var currentCard: BrowseCard? = null

        init {
            TvUi.applyFocusScale(binding.root, scale = 1.045f) { hasFocus ->
                binding.titleText.alpha = if (hasFocus) 1.0f else 0.78f
                if (hasFocus) {
                    currentCard?.let { onFocusCard?.invoke(it) }
                }
            }
            binding.titleText.alpha = 0.78f
        }

        fun bind(card: BrowseCard) {
            currentCard = card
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

            if (showAvailableBadge) {
                binding.sourceBadge.text = "Có sẵn"
                binding.sourceBadge.setBackgroundResource(R.drawable.bg_source_library)
                binding.sourceBadge.setTextColor(binding.root.context.getColor(R.color.success))
                binding.sourceBadge.visibility = View.VISIBLE
            } else {
                binding.sourceBadge.visibility = View.GONE
            }

            TvUi.loadArt(binding.posterImage, card.posterUrl ?: card.wideUrl, 240, 350)
            binding.root.setOnClickListener { onClick(card) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<BrowseCard>() {
            override fun areItemsTheSame(oldItem: BrowseCard, newItem: BrowseCard): Boolean =
                oldItem.stableId == newItem.stableId

            override fun areContentsTheSame(oldItem: BrowseCard, newItem: BrowseCard): Boolean =
                oldItem == newItem
        }
    }
}

class ExplorePosterAdapter(
    private val onFocusTitle: ((ExploreTitle) -> Unit)? = null,
    private val showExploreBadge: Boolean = false,
    private val onClick: (ExploreTitle) -> Unit,
) : ListAdapter<ExplorePosterAdapter.Entry, RecyclerView.ViewHolder>(DIFF) {

    sealed class Entry {
        abstract val stableId: Long
        data class Poster(val title: ExploreTitle, val rank: Int? = null) : Entry() {
            override val stableId: Long = title.slug.hashCode().toLong()
        }
        data class SeeAll(val label: String) : Entry() {
            override val stableId: Long = SEE_ALL_STABLE_ID
        }
    }

    private var onSeeAllClick: (() -> Unit)? = null

    init {
        setHasStableIds(true)
    }

    fun submitTitles(
        items: List<ExploreTitle>,
        seeAllLabel: String? = null,
        showRankNumbers: Boolean = false,
        onSeeAll: (() -> Unit)? = null,
        onCommitted: (() -> Unit)? = null,
    ) {
        onSeeAllClick = if (onSeeAll != null && items.isNotEmpty()) onSeeAll else null
        val entries = ArrayList<Entry>(items.size + 1)
        items.forEachIndexed { idx, t ->
            val rank = if (showRankNumbers && idx < 10) idx + 1 else null
            entries.add(Entry.Poster(t, rank))
        }
        if (onSeeAllClick != null) {
            entries.add(Entry.SeeAll(seeAllLabel ?: "Xem thêm"))
        }
        if (onCommitted != null) {
            submitList(entries) { onCommitted() }
        } else {
            submitList(entries)
        }
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is Entry.Poster -> TYPE_POSTER
        is Entry.SeeAll -> TYPE_SEE_ALL
    }

    override fun getItemId(position: Int): Long = getItem(position).stableId

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        if (viewType == TYPE_SEE_ALL) {
            val b = ItemSeeAllCardBinding.inflate(inflater, parent, false)
            TvUi.applyFocusScale(b.root, scale = 1.045f)
            return SeeAllVH(b)
        }
        val binding = ItemPosterCardBinding.inflate(inflater, parent, false)
        TvUi.clipRounded(binding.posterImage, 8f)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val entry = getItem(position)) {
            is Entry.Poster -> (holder as VH).bind(entry.title, entry.rank)
            is Entry.SeeAll -> (holder as SeeAllVH).bind(entry.label, onSeeAllClick)
        }
    }

    class SeeAllVH(private val binding: ItemSeeAllCardBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(label: String, onClick: (() -> Unit)?) {
            binding.seeAllTitle.text = "Thêm nữa"
            binding.root.contentDescription = label
            binding.root.setOnClickListener { onClick?.invoke() }
        }
    }

    inner class VH(private val binding: ItemPosterCardBinding) : RecyclerView.ViewHolder(binding.root) {
        private var currentTitle: ExploreTitle? = null

        init {
            TvUi.applyFocusScale(binding.root, scale = 1.045f) { hasFocus ->
                binding.titleText.alpha = if (hasFocus) 1.0f else 0.78f
                if (hasFocus) {
                    currentTitle?.let { onFocusTitle?.invoke(it) }
                }
            }
            binding.titleText.alpha = 0.78f
        }

        fun bind(title: ExploreTitle, rank: Int?) {
            currentTitle = title
            binding.titleText.text = title.name
            binding.subtitleText.text = title.cardSubtitle.ifBlank { " " }

            if (rank != null) {
                binding.rankBadge.text = "#$rank"
                if (rank <= 3) {
                    binding.rankBadge.setBackgroundResource(R.drawable.bg_playing_pill)
                    binding.rankBadge.setTextColor(binding.root.context.getColor(R.color.white))
                } else {
                    binding.rankBadge.setBackgroundResource(R.drawable.bg_badge)
                    binding.rankBadge.setTextColor(binding.root.context.getColor(R.color.glow))
                }
                binding.rankBadge.visibility = View.VISIBLE
            } else {
                binding.rankBadge.visibility = View.GONE
            }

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

            if (showExploreBadge) {
                binding.sourceBadge.text = "Khám phá"
                binding.sourceBadge.setBackgroundResource(R.drawable.bg_source_explore)
                binding.sourceBadge.setTextColor(binding.root.context.getColor(R.color.glow))
                binding.sourceBadge.visibility = View.VISIBLE
            } else {
                binding.sourceBadge.visibility = View.GONE
            }

            TvUi.loadArt(binding.posterImage, title.posterUrl, 240, 350)
            binding.root.setOnClickListener { onClick(title) }
        }
    }

    companion object {
        const val TYPE_POSTER = 0
        const val TYPE_SEE_ALL = 1
        private const val SEE_ALL_STABLE_ID = -999_123L

        private val DIFF = object : DiffUtil.ItemCallback<Entry>() {
            override fun areItemsTheSame(oldItem: Entry, newItem: Entry): Boolean =
                oldItem.stableId == newItem.stableId

            override fun areContentsTheSame(oldItem: Entry, newItem: Entry): Boolean =
                oldItem == newItem
        }
    }
}

class PlatformCardAdapter(
    private val onClick: (StreamingPlatform) -> Unit,
) : RecyclerView.Adapter<PlatformCardAdapter.VH>() {

    private var items: List<StreamingPlatform> = emptyList()

    fun submit(list: List<StreamingPlatform>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemPlatformCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        TvUi.applyFocusScale(b.root, scale = 1.05f)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = items[position]
        holder.binding.platformSubtitle.text = p.subtitle
        holder.binding.platformLogo.load(p.assetPath)
        holder.binding.root.contentDescription = p.name
        holder.binding.root.setOnClickListener { onClick(p) }
    }

    override fun getItemCount(): Int = items.size

    class VH(val binding: ItemPlatformCardBinding) : RecyclerView.ViewHolder(binding.root)
}

class MoodCardAdapter(
    private val onClick: (MoodCollection) -> Unit,
) : ListAdapter<MoodCollection, MoodCardAdapter.VH>(DIFF) {

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = getItem(position).id.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemMoodCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        TvUi.applyFocusScale(b.root, scale = 1.04f)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val m = getItem(position)
        val accent = when (m.tone) {
            "crimson" -> Color.parseColor("#F87171")
            "cobalt" -> Color.parseColor("#60A5FA")
            "emerald" -> Color.parseColor("#34D399")
            "amber" -> Color.parseColor("#FBBF24")
            "rose" -> Color.parseColor("#F472B6")
            else -> Color.parseColor("#C084FC")
        }
        holder.binding.moodEyebrow.text = m.eyebrow
        holder.binding.moodEyebrow.setTextColor(accent)
        holder.binding.moodTitle.text = m.title
        holder.binding.moodSubtitle.text = m.subtitle
        holder.binding.moodCta.setTextColor(accent)
        holder.binding.root.setOnClickListener { onClick(m) }
    }

    class VH(val binding: ItemMoodCardBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<MoodCollection>() {
            override fun areItemsTheSame(oldItem: MoodCollection, newItem: MoodCollection): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: MoodCollection, newItem: MoodCollection): Boolean =
                oldItem == newItem
        }
    }
}

class ContinueCardAdapter(
    private val onFocusEntry: ((ContinueEntry) -> Unit)? = null,
    private val onClick: (ContinueEntry) -> Unit,
) : ListAdapter<ContinueEntry, ContinueCardAdapter.VH>(DIFF) {

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = getItem(position).item.id.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemContinueCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        TvUi.clipRounded(binding.thumbClip, 8f)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    inner class VH(private val binding: ItemContinueCardBinding) : RecyclerView.ViewHolder(binding.root) {
        private var currentEntry: ContinueEntry? = null

        init {
            TvUi.applyFocusScale(binding.root, scale = 1.045f) { hasFocus ->
                if (hasFocus) {
                    currentEntry?.let { onFocusEntry?.invoke(it) }
                }
            }
        }

        fun bind(entry: ContinueEntry) {
            currentEntry = entry
            val item = entry.item
            binding.titleText.text = item.headline
            binding.subtitleText.text = if (item.episodeCode != null) {
                "${item.episodeCode} · ${item.name}"
            } else {
                listOfNotNull(item.year?.toString(), item.quality).joinToString(" · ").ifBlank { "Phim lẻ" }
            }

            if (item.episodeCode != null) {
                binding.episodeBadge.text = item.episodeCode
                binding.episodeBadge.visibility = View.VISIBLE
            } else {
                binding.episodeBadge.visibility = View.GONE
            }

            binding.remainingBadge.text = LanguageLabels.formatRemainingVi(entry.remainingSecs)
            binding.watchProgress.progress = entry.percent
            TvUi.loadArt(binding.thumbImage, item.wideUrl, 400, 224)
            binding.root.setOnClickListener { onClick(entry) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ContinueEntry>() {
            override fun areItemsTheSame(oldItem: ContinueEntry, newItem: ContinueEntry): Boolean =
                oldItem.item.id == newItem.item.id

            override fun areContentsTheSame(oldItem: ContinueEntry, newItem: ContinueEntry): Boolean =
                oldItem == newItem
        }
    }
}
