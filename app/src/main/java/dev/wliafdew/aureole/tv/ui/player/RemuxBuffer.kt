package dev.wliafdew.aureole.tv.ui.player

/**
 * Which movie times a remuxed stream already has in the buffer.
 *
 * Remuxed segments are cut at the source's own keyframes and can run over 10 s,
 * while the playlist lists every one as 4 s. ExoPlayer finds segments by playlist
 * time, so a seek it answers with a segment (not with buffered samples) can land
 * half a minute away. Seeks that do not fit in here must restart the stream instead.
 */
class RemuxBuffer {
    private var fromMs = 0L

    /** The server starts a new run on the keyframe at or before [startMs]. */
    fun restartedAt(startMs: Long) {
        fromMs = startMs
    }

    fun holds(targetMs: Long, currentMs: Long, bufferedMs: Long): Boolean {
        // What is further behind than the back buffer is gone, also after a rewind.
        fromMs = maxOf(fromMs, currentMs - BACK_BUFFER_MS)
        return targetMs in fromMs..(bufferedMs - END_MARGIN_MS)
    }

    companion object {
        const val BACK_BUFFER_MS = 20_000

        /** Audio and video do not end at quite the same time. */
        private const val END_MARGIN_MS = 1_000L
    }
}
