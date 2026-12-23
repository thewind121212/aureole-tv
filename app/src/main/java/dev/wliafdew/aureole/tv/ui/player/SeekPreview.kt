package dev.wliafdew.aureole.tv.ui.player

import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.LanguageLabels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The picture and time above the seek dot.
 *
 * While the dot moves it shows the pictures the server has ready, one a minute. Once
 * the dot rests it asks for the exact place, which the server may have to make first.
 */
class SeekPreview(
    private val box: View,
    private val image: ImageView,
    private val time: TextView,
    private val bar: SeekBar,
    private val barRow: View,
    private val scope: CoroutineScope,
    /** Address of the picture at a second of the movie; null when there are none. */
    private val urlFor: (secs: Long, readyOnly: Boolean) -> String?,
) {
    private val moving = Channel<Long>(Channel.CONFLATED)
    private var exact: Job? = null
    private var askedMinute = -1L

    init {
        val radius = box.resources.getDimension(R.dimen.seek_preview_radius)
        image.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        image.clipToOutline = true
        // One at a time: cancelling each for the next would show none in a fast seek.
        scope.launch {
            for (minute in moving) {
                val loaded = load(minute * 60, readyOnly = true)
                // The dot may have come to rest, or the seek ended, in the meantime.
                if (minute == askedMinute && !loaded) image.visibility = View.GONE
            }
        }
    }

    fun moveTo(targetMs: Long) {
        exact?.cancel()
        time.text = LanguageLabels.formatDuration(targetMs / 1000.0)
        box.visibility = View.VISIBLE
        // The first press shows the bar as well, which has no place before it is laid out.
        box.doOnPreDraw { place() }
        box.invalidate()
        val minute = nearestMinute(targetMs)
        if (minute != askedMinute) {
            askedMinute = minute
            moving.trySend(minute)
        }
    }

    fun restAt(targetMs: Long) {
        exact?.cancel()
        exact = scope.launch {
            if (load(targetMs / 1000, readyOnly = false)) askedMinute = -1L
        }
    }

    fun hide() {
        exact?.cancel()
        askedMinute = -1L
        box.visibility = View.GONE
        image.visibility = View.GONE
        image.setImageDrawable(null)
    }

    private suspend fun load(secs: Long, readyOnly: Boolean): Boolean {
        val url = urlFor(secs, readyOnly) ?: return false
        val request = ImageRequest.Builder(box.context).data(url).build()
        val result = box.context.imageLoader.execute(request) as? SuccessResult ?: return false
        if (box.visibility == View.VISIBLE) {
            image.setImageDrawable(result.drawable)
            image.visibility = View.VISIBLE
        }
        return true
    }

    /** Centred on the dot, but never past the ends of the row. */
    private fun place() {
        val parent = box.parent as? ViewGroup ?: return
        val row = IntArray(2).also(barRow::getLocationInWindow)
        val track = IntArray(2).also(bar::getLocationInWindow)
        val origin = IntArray(2).also(parent::getLocationInWindow)
        if (parent.width == 0 || bar.width == 0) return
        val dot = track[0] - origin[0] + bar.paddingLeft - bar.thumbOffset + bar.thumb.bounds.exactCenterX()
        val left = (row[0] - origin[0]).toFloat()
        val right = left + barRow.width - box.layoutParams.width
        box.translationX = (dot - box.layoutParams.width / 2f).coerceIn(left, maxOf(left, right))
        box.translationY = (row[1] - origin[1] - parent.height).toFloat()
    }

    companion object {
        fun nearestMinute(targetMs: Long): Long = (targetMs / 60_000.0).roundToInt().toLong()
    }
}
