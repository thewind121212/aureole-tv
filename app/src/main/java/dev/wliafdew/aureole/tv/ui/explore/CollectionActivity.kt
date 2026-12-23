package dev.wliafdew.aureole.tv.ui.explore

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.leanback.widget.BaseGridView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import coil.load
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.ExploreCollectionSpec
import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import dev.wliafdew.aureole.tv.databinding.ActivityCollectionBinding
import dev.wliafdew.aureole.tv.ui.common.ExplorePosterAdapter
import dev.wliafdew.aureole.tv.ui.common.TvUi
import kotlinx.coroutines.launch

class CollectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCollectionBinding
    private lateinit var adapter: ExplorePosterAdapter
    private lateinit var spec: ExploreCollectionSpec

    private val loadedItems = mutableListOf<ExploreTitle>()
    private var nextPage = 1
    private var totalPages = 1
    private var isLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCollectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val passed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_SPEC, ExploreCollectionSpec::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra(EXTRA_SPEC) as? ExploreCollectionSpec
        }
        if (passed == null) {
            finish()
            return
        }
        spec = passed

        TvUi.applyFocusScale(binding.backBtn, scale = 1.07f)
        TooltipCompat.setTooltipText(binding.backBtn, getString(R.string.action_back))
        binding.backBtn.setOnClickListener { finish() }

        binding.eyebrowText.text = spec.eyebrow
        binding.subtitleText.text = spec.subtitle
        if (!spec.logoAssetPath.isNullOrBlank()) {
            binding.platformLogo.visibility = View.VISIBLE
            binding.titleText.visibility = View.GONE
            binding.platformLogo.load(spec.logoAssetPath)
        } else {
            binding.platformLogo.visibility = View.GONE
            binding.titleText.visibility = View.VISIBLE
            binding.titleText.text = spec.title
        }

        val density = resources.displayMetrics.density
        adapter = ExplorePosterAdapter(
            onFocusTitle = { title ->
                TvUi.loadArt(binding.backdropImage, title.wideUrl, 1280, 720)
            },
            showExploreBadge = false,
            onClick = { title ->
                startActivity(ExploreDetailActivity.createIntent(this, title.slug, title.name))
            },
        )
        TvUi.clipTop(binding.collectionGrid)
        binding.collectionGrid.apply {
            setNumColumns(6)
            setHorizontalSpacing((6 * density).toInt())
            setVerticalSpacing((12 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (12 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = this@CollectionActivity.adapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (dy > 0 && !isLoading && nextPage <= totalPages) {
                        val lastPos = binding.collectionGrid.selectedPosition
                        if (lastPos >= loadedItems.size - 12) {
                            loadNextPage()
                        }
                    }
                }
            })
        }

        loadNextPage(initial = true)
    }

    private fun loadNextPage(initial: Boolean = false) {
        if (isLoading) return
        isLoading = true
        if (initial) {
            binding.loadingSpinner.visibility = View.VISIBLE
            binding.emptyText.visibility = View.GONE
        }

        lifecycleScope.launch {
            try {
                val res = AureoleApp.from(this@CollectionActivity).api.exploreCatalog(
                    spec.query.copy(page = nextPage),
                )
                totalPages = res.totalPages.coerceAtLeast(1)
                nextPage += 1
                val existing = loadedItems.mapTo(HashSet()) { it.slug }
                res.items.filterTo(loadedItems) { existing.add(it.slug) }

                adapter.submitTitles(loadedItems.toList(), onCommitted = {
                    if (initial && loadedItems.isNotEmpty()) {
                        TvUi.loadArt(binding.backdropImage, loadedItems.first().wideUrl, 1280, 720)
                        binding.collectionGrid.requestFocus()
                    }
                })

                if (res.totalItems > 0) {
                    binding.countBadge.text = "${res.totalItems} phim"
                    binding.countBadge.visibility = View.VISIBLE
                }

                if (loadedItems.isEmpty()) {
                    binding.emptyText.text = "Chưa có phim nào trong danh sách này."
                    binding.emptyText.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                if (loadedItems.isEmpty()) {
                    binding.emptyText.text = e.message ?: "Không tải được danh sách phim."
                    binding.emptyText.visibility = View.VISIBLE
                }
            } finally {
                binding.loadingSpinner.visibility = View.GONE
                isLoading = false
            }
        }
    }

    companion object {
        private const val EXTRA_SPEC = "collection_spec"

        fun createIntent(context: Context, spec: ExploreCollectionSpec): Intent =
            Intent(context, CollectionActivity::class.java).putExtra(EXTRA_SPEC, spec)
    }
}
