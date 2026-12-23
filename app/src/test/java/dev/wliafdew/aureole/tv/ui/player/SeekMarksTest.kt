package dev.wliafdew.aureole.tv.ui.player

import dev.wliafdew.aureole.tv.data.model.ChapterResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekMarksTest {
    private fun chapter(kind: String, from: Double, to: Double) =
        ChapterResponse(startSecs = from, endSecs = to, kind = kind)

    @Test
    fun `colours intro and credits and leaves plain chapters out`() {
        val marks = SeekMarksDrawable.marksOf(
            listOf(chapter("Intro", 100.0, 200.0), chapter("chapter", 200.0, 500.0), chapter("credits", 900.0, 1200.0)),
            1_000_000L,
        )
        assertEquals(listOf(0.1f to 0.2f, 0.9f to 1f), marks.map { it.from to it.to })
        assertTrue(marks[0].color != marks[1].color)
    }

    @Test
    fun `shows nothing before the length is known`() {
        assertTrue(SeekMarksDrawable.marksOf(listOf(chapter("intro", 0.0, 9.0)), 0L).isEmpty())
    }

    @Test
    fun `a moving seek uses the nearest prepared minute`() {
        assertEquals(0L, SeekPreview.nearestMinute(29_000L))
        assertEquals(1L, SeekPreview.nearestMinute(31_000L))
        assertEquals(90L, SeekPreview.nearestMinute(5_400_000L))
    }
}
