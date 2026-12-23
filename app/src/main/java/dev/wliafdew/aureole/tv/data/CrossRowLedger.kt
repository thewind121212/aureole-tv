package dev.wliafdew.aureole.tv.data

import dev.wliafdew.aureole.tv.data.model.ExploreTitle

/**
 * HolyArrs-inspired per-page deduplication ledger for Home rows.
 *
 * Tracks canonical `kind:tmdbId` (falling back to `slug`) across shelves so titles
 * shown in Streaming Top 10 or upper shelves do not repeat in Trending, For You,
 * Because You Watched, Hidden Gems, or Acclaimed.
 *
 * Includes a safe [minItems] backfill so a row never renders empty or too short
 * on smaller catalogs.
 */
class CrossRowLedger {
    private val seen = HashSet<String>()

    fun record(items: List<ExploreTitle>) {
        for (item in items) {
            seen.add(keyOf(item))
        }
    }

    fun filter(items: List<ExploreTitle>, minItems: Int = 6): List<ExploreTitle> {
        if (items.isEmpty()) return emptyList()
        val fresh = ArrayList<ExploreTitle>(items.size)
        val skipped = ArrayList<ExploreTitle>()
        val localSeen = HashSet<String>()

        for (item in items) {
            val key = keyOf(item)
            if (!localSeen.add(key)) continue
            if (seen.contains(key)) {
                skipped.add(item)
            } else {
                fresh.add(item)
            }
        }

        val targetMin = minOf(minItems, fresh.size + skipped.size)
        if (fresh.size < targetMin) {
            for (item in skipped) {
                if (fresh.size >= targetMin) break
                fresh.add(item)
            }
        }

        for (item in fresh) {
            seen.add(keyOf(item))
        }
        return fresh
    }

    companion object {
        fun keyOf(item: ExploreTitle): String {
            val tmdb = item.tmdbId?.trim().orEmpty()
            if (tmdb.isNotEmpty()) {
                val kind = item.kind.trim().lowercase().ifEmpty { "movie" }
                return "$kind:$tmdb"
            }
            return item.slug
        }
    }
}
