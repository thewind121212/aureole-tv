package dev.wliafdew.aureole.tv.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemuxBufferTest {
    private val buffer = RemuxBuffer().apply { restartedAt(100_000) }

    @Test
    fun holdsWhatWasLoadedSinceTheRestart() {
        assertTrue(buffer.holds(100_000, currentMs = 110_000, bufferedMs = 150_000))
        assertTrue(buffer.holds(149_000, currentMs = 110_000, bufferedMs = 150_000))
        assertFalse(buffer.holds(99_999, currentMs = 110_000, bufferedMs = 150_000))
        assertFalse(buffer.holds(149_500, currentMs = 110_000, bufferedMs = 150_000))
    }

    @Test
    fun forgetsWhatFellOutOfTheBackBuffer() {
        assertTrue(buffer.holds(130_000, currentMs = 140_000, bufferedMs = 170_000))
        // Back at 130 s, what was dropped while playing at 140 s is still gone.
        assertFalse(buffer.holds(115_000, currentMs = 130_000, bufferedMs = 170_000))
        assertTrue(buffer.holds(121_000, currentMs = 130_000, bufferedMs = 170_000))
    }

    @Test
    fun startsOverAfterARestart() {
        buffer.holds(300_000, currentMs = 300_000, bufferedMs = 330_000)
        buffer.restartedAt(50_000)
        assertTrue(buffer.holds(55_000, currentMs = 60_000, bufferedMs = 90_000))
    }
}
