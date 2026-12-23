package dev.wliafdew.aureole.tv.ui.common

import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import coil.load
import coil.size.Precision
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R

object TvUi {
    private val focusInterpolator = DecelerateInterpolator(1.8f)

    fun applyFocusScale(view: View, scale: Float = 1.045f, onFocusChanged: ((Boolean) -> Unit)? = null) {
        view.setOnFocusChangeListener { v, hasFocus ->
            val target = if (hasFocus) scale else 1.0f
            val duration = if (hasFocus) 120L else 95L
            v.animate().cancel()
            v.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(duration)
                .setInterpolator(focusInterpolator)
                .start()
            v.translationZ = if (hasFocus) 1f else 0f
            onFocusChanged?.invoke(hasFocus)
        }
    }

    /** Zero-cost hardware corner clipping (API 21+, no bitmap allocation or software layer). */
    fun clipRounded(view: View, radiusDp: Float) {
        val radiusPx = radiusDp * view.resources.displayMetrics.density
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    /** Cuts scrolled rows off at the top edge only, so focused cards can still grow past the sides. */
    fun clipTop(view: View) {
        view.addOnLayoutChangeListener { v, left, _, right, _, _, _, _, _ ->
            val width = right - left
            v.clipBounds = Rect(-width, 0, width * 2, v.resources.displayMetrics.heightPixels * 2)
        }
    }

    fun fadeIn(view: View, durationMs: Long = 140L) {
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        }
        view.animate()
            .alpha(1f)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction(null)
            .start()
    }

    fun fadeOut(view: View, durationMs: Long = 120L) {
        if (view.visibility != View.VISIBLE) return
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction {
                view.visibility = View.GONE
                view.alpha = 1f
            }
            .start()
    }

    fun slideInFromEnd(view: View, durationMs: Long = 160L) {
        view.animate().cancel()
        val offset = 48f * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationX = offset
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction(null)
            .start()
    }

    fun slideOutToEnd(view: View, durationMs: Long = 130L) {
        if (view.visibility != View.VISIBLE) return
        view.animate().cancel()
        val offset = 40f * view.resources.displayMetrics.density
        view.animate()
            .alpha(0f)
            .translationX(offset)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction {
                view.visibility = View.GONE
                view.alpha = 1f
                view.translationX = 0f
            }
            .start()
    }

    fun slideInFromBottom(view: View, durationMs: Long = 160L) {
        view.animate().cancel()
        val offset = 36f * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = offset
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction(null)
            .start()
    }

    fun slideOutToBottom(view: View, durationMs: Long = 130L) {
        if (view.visibility != View.VISIBLE) return
        view.animate().cancel()
        val offset = 32f * view.resources.displayMetrics.density
        view.animate()
            .alpha(0f)
            .translationY(offset)
            .setDuration(durationMs)
            .setInterpolator(focusInterpolator)
            .withEndAction {
                view.visibility = View.GONE
                view.alpha = 1f
                view.translationY = 0f
            }
            .start()
    }

    /**
     * Loads a title's transparent PNG logo when available, showing `fallbackTitleView`
     * until loaded and whenever `logo_url` is absent or fails to load.
     */
    fun loadLogo(
        logoView: ImageView,
        fallbackTitleView: View,
        pathOrUrl: String?,
    ) {
        val url = AureoleApp.from(logoView.context).api.resolveUrl(pathOrUrl)
        if (url == null) {
            logoView.visibility = View.GONE
            logoView.setImageDrawable(null)
            fallbackTitleView.visibility = View.VISIBLE
            return
        }
        logoView.visibility = View.GONE
        fallbackTitleView.visibility = View.VISIBLE
        logoView.load(url) {
            size(520, 140)
            precision(Precision.INEXACT)
            listener(
                onSuccess = { _, _ ->
                    logoView.visibility = View.VISIBLE
                    fallbackTitleView.visibility = View.GONE
                },
                onError = { _, _ ->
                    logoView.visibility = View.GONE
                    fallbackTitleView.visibility = View.VISIBLE
                },
            )
        }
    }

    /**
     * Loads artwork with explicit downsampled pixel dimensions so low-RAM Android TVs
     * never decode full-res 4K posters/backdrops into small cards.
     */
    fun loadArt(
        imageView: ImageView,
        pathOrUrl: String?,
        widthPx: Int,
        heightPx: Int,
    ) {
        val url = AureoleApp.from(imageView.context).api.resolveUrl(pathOrUrl)
        if (url == null) {
            imageView.setImageResource(R.color.bg_surface_elevated)
            return
        }
        imageView.load(url) {
            size(widthPx, heightPx)
            precision(Precision.INEXACT)
            placeholder(R.color.bg_surface_elevated)
            error(R.color.bg_surface_elevated)
        }
    }
}
