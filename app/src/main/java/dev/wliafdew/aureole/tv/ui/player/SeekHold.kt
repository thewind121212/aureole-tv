package dev.wliafdew.aureole.tv.ui.player

import kotlin.math.pow

/**
 * How far Left/Right moves through a movie: 10 s for a tap, and faster the longer the
 * key stays down. It counts time instead of key repeats, which differ between remotes.
 */
class SeekHold {
    private var direction = 0
    private var startedAt = 0L
    private var pressedAt = 0L
    private var releasedAt: Long? = null
    private var lastTickAt = 0L
    private var silentMs = 0L
    private var repeats = false

    val isActive: Boolean get() = direction != 0

    /** Returns the distance to move right away. */
    fun press(dir: Int, isRepeat: Boolean, now: Long): Long {
        silentMs = 0L
        if (dir != direction || (!isRepeat && releasedAt == null)) {
            direction = dir
            startedAt = now
            pressedAt = now
            lastTickAt = now
            releasedAt = null
            repeats = isRepeat
            return dir * TAP_MS
        }
        releasedAt = null
        if (isRepeat) repeats = true
        // A held key that dropped out for a moment just goes on.
        if (repeats) return 0L
        // Taps in a row. Some remotes send a held key like this, so they speed up as well.
        val sinceLast = now - pressedAt
        pressedAt = now
        return dir * maxOf(TAP_MS, speed(now - startedAt - HOLD_AFTER_MS, Long.MAX_VALUE) * sinceLast / 1_000L)
    }

    fun release(now: Long) {
        if (isActive) releasedAt = now
    }

    fun stop() {
        direction = 0
        releasedAt = null
    }

    /** Distance to move since the last tick; stops by itself shortly after the key is let go. */
    fun tick(durationMs: Long, now: Long): Long {
        if (!isActive) return 0L
        // After a stutter, do not leap over what the viewer never saw go by.
        val elapsed = minOf(now - lastTickAt, MAX_STEP_MS)
        lastTickAt = now
        releasedAt?.let {
            if (now - it >= RETURN_MS) stop()
            return 0L
        }
        // The key up can be lost. Counted in ticks, because in a stutter the repeats are only late.
        silentMs += elapsed
        if (silentMs > if (repeats) LOST_AFTER_MS else LOST_WITHOUT_REPEATS_MS) {
            stop()
            return 0L
        }
        val held = now - pressedAt - HOLD_AFTER_MS
        if (held <= 0L) return 0L
        return direction * speed(held, durationMs) * minOf(elapsed, held) / 1_000L
    }

    companion object {
        const val TAP_MS = 10_000L
        const val HOLD_AFTER_MS = 400L

        /** A key that is back within this time was not really let go. */
        const val RETURN_MS = 300L
        private const val LOST_AFTER_MS = 1_000L
        private const val LOST_WITHOUT_REPEATS_MS = 20_000L
        private const val MAX_STEP_MS = 150L
        private const val START_SPEED = 30_000L

        /** Movie ms per second: doubles every second held, up to the whole movie in 12 s. */
        fun speed(heldMs: Long, durationMs: Long): Long {
            val top = (durationMs / 12).coerceIn(START_SPEED, 600_000L)
            return (START_SPEED * 2.0.pow(heldMs / 1_000.0)).toLong().coerceAtMost(top)
        }
    }
}
