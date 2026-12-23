package dev.wliafdew.aureole.tv.ui.player

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import dev.wliafdew.aureole.tv.data.model.ChapterResponse

/** Colours the intro, recap and credits on the seek bar, as the web player does. */
class SeekMarksDrawable(private val barHeight: Float) : Drawable() {
    class Mark(val from: Float, val to: Float, val color: Int)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var marks: List<Mark> = emptyList()
    private var shown: Pair<List<ChapterResponse>, Long>? = null

    fun show(chapters: List<ChapterResponse>, durationMs: Long) {
        val next = chapters to durationMs
        if (next == shown) return
        shown = next
        marks = marksOf(chapters, durationMs)
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val top = bounds.exactCenterY() - barHeight / 2f
        for (mark in marks) {
            paint.color = mark.color
            val left = bounds.left + mark.from * bounds.width()
            val right = bounds.left + mark.to * bounds.width()
            canvas.drawRect(left, top, right, top + barHeight, paint)
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private val COLORS = mapOf(
            "intro" to 0xFFFFCE5C.toInt(),
            "recap" to 0xFF55E6FF.toInt(),
            "credits" to 0xFFFF8A65.toInt(),
        )

        /** Places are parts of the bar, 0 to 1. */
        fun marksOf(chapters: List<ChapterResponse>, durationMs: Long): List<Mark> {
            if (durationMs <= 0L) return emptyList()
            return chapters.mapNotNull { chapter ->
                val color = COLORS[chapter.kind.lowercase()] ?: return@mapNotNull null
                val from = (chapter.startSecs * 1000.0 / durationMs).coerceIn(0.0, 1.0).toFloat()
                val to = (chapter.endSecs * 1000.0 / durationMs).coerceIn(0.0, 1.0).toFloat()
                if (to > from) Mark(from, to, color) else null
            }
        }
    }
}
