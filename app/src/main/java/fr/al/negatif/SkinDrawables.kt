package fr.al.negatif

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlin.math.min

private fun IntArray.has(attr: Int) = contains(attr)

/** Fond de base des dessins de thème : opaque, sans filtre. */
abstract class SkinDrawable : Drawable() {
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val rect = RectF()
    protected var pressed = false
    protected var chosen = false
    protected var enabled = true

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        pressed = state.has(android.R.attr.state_pressed)
        chosen = state.has(android.R.attr.state_selected) || state.has(android.R.attr.state_activated)
        enabled = state.has(android.R.attr.state_enabled)
        changed()
        invalidateSelf()
        return true
    }

    protected open fun changed() {}

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Bouton carré. [animated] (profils seulement) : il se remplit par le bas quand on appuie ou qu'il est
 * choisi, et un appui bref finit de monter avant de redescendre. Sinon le fond change d'un coup.
 */
class FillDrawable(
    private val base: Int,
    private val pressFill: Int,
    private val chosenFill: Int,
    private val animated: Boolean = false,
) : SkinDrawable() {

    private var from = 0f
    private var to = 0f
    private var start = 0L
    private var dur = 0L
    private var drainAfter = false
    private var color = pressFill

    private fun value(now: Long): Float {
        if (dur <= 0L) return to
        val t = ((now - start).toFloat() / dur).coerceIn(0f, 1f)
        val e = 1f - (1f - t) * (1f - t) * (1f - t)
        return from + (to - from) * e
    }

    override fun changed() {
        if (chosen) color = chosenFill else if (pressed) color = pressFill
        val target = if (pressed || chosen) 1f else 0f
        if (!animated) {
            from = target
            to = target
            dur = 0L
            drainAfter = false
            return
        }
        val now = SystemClock.uptimeMillis()
        val cur = value(now)
        if (target == to) {
            if (target == 1f) drainAfter = false
            return
        }
        if (target == 0f && cur < 0.999f) {
            drainAfter = true
            return
        }
        drainAfter = false
        from = cur
        to = target
        start = now
        dur = if (target > cur) 170L else 300L
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val now = SystemClock.uptimeMillis()
        val v = value(now)
        paint.color = base
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
        if (v > 0.001f) {
            paint.color = color
            val top = b.bottom - b.height() * v
            canvas.drawRect(b.left.toFloat(), top, b.right.toFloat(), b.bottom.toFloat(), paint)
        }
        if (dur > 0L && now - start < dur) {
            invalidateSelf()
        } else if (drainAfter) {
            drainAfter = false
            from = 1f
            to = 0f
            start = now
            dur = 300L
            invalidateSelf()
        }
    }
}

/** Déclencheur : disque or entouré d'un trait or continu ; carré or quand le mode auto tourne. */
class ShutterDrawable(
    private val gold: Int,
    private val goldDark: Int,
    private val density: Float,
) : SkinDrawable() {

    private fun dp(v: Float) = v * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = min(b.width(), b.height()) / 2f - dp(2f)
        val alpha = if (enabled) 255 else 90
        // Trait continu
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.color = gold
        paint.alpha = alpha
        canvas.drawCircle(cx, cy, r, paint)
        // Disque, ou carré quand le déclenchement automatique est lancé
        paint.style = Paint.Style.FILL
        paint.color = if (pressed) goldDark else gold
        paint.alpha = alpha
        if (chosen) {
            val s = r * 0.42f
            rect.set(cx - s, cy - s, cx + s, cy + s)
            canvas.drawRect(rect, paint)
        } else {
            canvas.drawCircle(cx, cy, r - if (pressed) dp(11f) else dp(8f), paint)
        }
        paint.alpha = 255
    }
}
