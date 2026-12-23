package dev.wliafdew.aureole.tv.data

import dev.wliafdew.aureole.tv.data.model.ExploreTitle
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossRowLedgerTest {
    private fun item(slug: String, tmdbId: String = "", kind: String = "movie") =
        ExploreTitle(slug = slug, name = slug, kind = kind, tmdbId = tmdbId)

    @Test
    fun deduplicatesAcrossRowsByCanonicalTmdbKey() {
        val ledger = CrossRowLedger()
        ledger.record(listOf(item("the-grinch", "360920"), item("bad-day", "1515392")))

        val trending = ledger.filter(
            listOf(
                item("ha-movie-360920", "360920"),
                item("fresh-1", "1"),
                item("fresh-2", "2"),
                item("fresh-3", "3"),
                item("fresh-4", "4"),
                item("fresh-5", "5"),
                item("fresh-6", "6"),
            ),
            minItems = 6,
        )
        assertEquals(
            listOf("fresh-1", "fresh-2", "fresh-3", "fresh-4", "fresh-5", "fresh-6"),
            trending.map { it.slug },
        )

        // Same TMDB id with kind="show" is distinct from movie
        val showRow = ledger.filter(listOf(item("grinch-show", "360920", kind = "show")), minItems = 1)
        assertEquals(listOf("grinch-show"), showRow.map { it.slug })
    }

    @Test
    fun backfillsSkippedItemsWhenBelowMinItems() {
        val ledger = CrossRowLedger()
        ledger.record(listOf(item("a", "1"), item("b", "2"), item("c", "3")))

        val row = ledger.filter(
            listOf(item("a", "1"), item("new-1", "10"), item("b", "2"), item("new-2", "20"), item("c", "3")),
            minItems = 4,
        )
        assertEquals(listOf("new-1", "new-2", "a", "b"), row.map { it.slug })
    }
}
