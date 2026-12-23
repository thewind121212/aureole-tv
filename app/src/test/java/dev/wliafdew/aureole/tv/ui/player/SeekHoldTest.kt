package dev.wliafdew.aureole.tv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekHoldTest {
    private val movie = 7_200_000L

    /** Holds Right for [heldMs] the way Android repeats a key, and returns the distance. */
    private fun hold(heldMs: Long, durationMs: Long = movie, stepMs: Long = 50): Long {
        val seek = SeekHold()
        var moved = seek.press(1, isRepeat = false, now = 0)
        for (t in stepMs..heldMs step stepMs) {
            if (t >= 500) moved += seek.press(1, isRepeat = true, now = t)
            moved += seek.tick(durationMs, t)
        }
        seek.release(heldMs)
        moved += seek.tick(durationMs, heldMs + 1)
        moved += seek.tick(durationMs, heldMs + 300)
        assertFalse(seek.isActive)
        return moved
    }

    @Test
    fun aTapMovesTenSeconds() {
        val seek = SeekHold()
        assertEquals(-10_000L, seek.press(-1, isRepeat = false, now = 0))
        seek.release(80)
        assertEquals(0L, seek.tick(movie, 100))
        assertEquals(0L, seek.tick(movie, 400))
        assertFalse(seek.isActive)
    }

    @Test
    fun quickTapsAddUp() {
        val seek = SeekHold()
        var moved = 0L
        for (t in 0L..900L step 180) {
            moved += seek.press(1, isRepeat = false, now = t)
            moved += seek.tick(movie, t + 50)
            seek.release(t + 80)
            moved += seek.tick(movie, t + 130)
        }
        assertEquals(60_000L, moved)
        assertEquals(-10_000L, seek.press(-1, isRepeat = false, now = 1_100))
    }

    @Test
    fun everySecondHeldMovesFurther() {
        val steps = (1L..5L).map { hold(it * 1_000) }.zipWithNext { a, b -> b - a }
        assertTrue("$steps", steps.zipWithNext().all { (a, b) -> b > a })
        assertTrue(hold(1_000) < 40_000)
    }

    @Test
    fun aWholeMovieTakesUnderTwentySecondsAndShortOnesStayControllable() {
        assertTrue(hold(18_000) >= movie)
        assertEquals(50_000L, SeekHold.speed(20_000, durationMs = 600_000))
    }

    @Test
    fun tickRateDoesNotChangeTheDistance() {
        val fine = hold(4_000, stepMs = 25)
        assertEquals(fine.toDouble(), hold(4_000, stepMs = 100).toDouble(), fine * 0.06)
    }

    @Test
    fun aKeySentAsQuickTapsStillSpeedsUp() {
        val seek = SeekHold()
        var moved = 0L
        for (t in 0L..3_000L step 110) {
            moved += seek.press(1, isRepeat = false, now = t)
            seek.release(t + 10)
            moved += seek.tick(movie, t + 50)
        }
        assertTrue("$moved", moved > 100_000)
        seek.tick(movie, 3_400)
        assertFalse(seek.isActive)
    }

    @Test
    fun aKeyThatNeverRepeatsStillRuns() {
        val seek = SeekHold()
        var moved = seek.press(1, isRepeat = false, now = 0)
        for (t in 50L..4_000L step 50) moved += seek.tick(movie, t)
        assertTrue(seek.isActive)
        assertEquals(hold(4_000).toDouble(), moved.toDouble(), 1_000.0)
    }

    @Test
    fun aStutterDoesNotLeapAhead() {
        val seek = SeekHold()
        seek.press(1, isRepeat = false, now = 0)
        assertTrue(seek.tick(movie, 3_000) <= SeekHold.speed(2_600, movie) * 150 / 1_000)
    }

    @Test
    fun aStutterOrDropoutDoesNotEndTheHold() {
        val seek = SeekHold()
        seek.press(1, isRepeat = false, now = 0)
        for (t in 500L..2_000L step 50) {
            seek.press(1, isRepeat = true, now = t)
            seek.tick(movie, t)
        }
        // The screen freezes, and the tick runs before the waiting key repeats.
        assertTrue(seek.tick(movie, 3_200) > 0)
        assertEquals(0L, seek.press(1, isRepeat = true, now = 3_201))
        // The remote drops out for a moment.
        seek.release(3_250)
        assertEquals(0L, seek.tick(movie, 3_300))
        assertEquals(0L, seek.press(1, isRepeat = false, now = 3_450))
        assertTrue(seek.tick(movie, 3_500) >= SeekHold.speed(3_000, movie) * 50 / 1_000)
    }

    @Test
    fun aLostKeyUpDoesNotRunForever() {
        val seek = SeekHold()
        seek.press(1, isRepeat = false, now = 0)
        seek.press(1, isRepeat = true, now = 500)
        for (t in 550L..1_700L step 50) seek.tick(movie, t)
        assertFalse(seek.isActive)
    }
}
