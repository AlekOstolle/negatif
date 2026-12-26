package fr.al.negatif

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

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
 * Reichenbach : bouton carré qui se remplit par le bas quand on appuie (ou quand il est choisi).
 * Un appui bref finit de monter avant de redescendre, pour qu'on voie toujours le remplissage.
 */
class FillDrawable(
    private val base: Int,
    private val pressFill: Int,
    private val chosenFill: Int,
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

/**
 * Portfolio : cellule pleine d'une bande, filet d'1 px à droite si elle a une voisine.
 * Appui = cellule inversée (crème), choisie = pavé rouge à l'intérieur.
 */
class CellDrawable(
    private val fill: Int,
    private val pressFill: Int,
    private val pad: Int,
    private val padInset: Float,
    private val padRadius: Float,
    private val line: Int,
    private val rightLine: Boolean,
    private val lineWidth: Float,
) : SkinDrawable() {

    override fun draw(canvas: Canvas) {
        val b = bounds
        rect.set(b)
        paint.color = if (pressed) pressFill else fill
        canvas.drawRect(rect, paint)
        if (chosen && !pressed) {
            paint.color = pad
            rect.inset(padInset, padInset)
            canvas.drawRoundRect(rect, padRadius, padRadius, paint)
        }
        if (rightLine) {
            paint.color = line
            canvas.drawRect(b.right - lineWidth, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
        }
    }
}

/** Portfolio : pavé rouge arrondi (bouton principal). */
class PadDrawable(private val color: Int, private val pressColor: Int, private val radius: Float) : SkinDrawable() {
    override fun draw(canvas: Canvas) {
        rect.set(bounds)
        paint.color = if (pressed) pressColor else color
        if (!enabled) paint.alpha = 90
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.alpha = 255
    }
}

/**
 * Juice : bouton épais avec une tranche dessous. Enfoncé, la face descend sur la tranche
 * (la vue est décalée d'autant par l'écouteur de toucher).
 */
class LipDrawable(
    private val face: Int,
    private val lip: Int,
    private val chosenFace: Int,
    private val chosenLip: Int,
    private val radius: Float,
    private val lipPx: Float,
) : SkinDrawable() {

    override fun draw(canvas: Canvas) {
        val b = bounds
        val f = if (chosen) chosenFace else face
        val l = if (chosen) chosenLip else lip
        val r = min(radius, (b.height() - lipPx) / 2f)
        if (!pressed) {
            paint.color = l
            rect.set(b.left.toFloat(), b.top + lipPx, b.right.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(rect, r, r, paint)
        }
        paint.color = f
        if (!enabled) paint.alpha = 110
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom - lipPx)
        canvas.drawRoundRect(rect, r, r, paint)
        paint.alpha = 255
    }
}

/** Déclencheur dessiné selon la direction artistique (états : appuyé, en cours, désactivé). */
class ShutterDrawable(
    private val look: Look,
    private val accent: Int,
    private val accentDark: Int,
    private val light: Int,
    private val density: Float,
) : SkinDrawable() {

    private fun dp(v: Float) = v * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = min(b.width(), b.height()) / 2f - dp(1f)
        when (look) {
            Look.CINEMA -> drawLens(canvas, cx, cy, r)
            Look.PORTFOLIO -> drawPortfolio(canvas, cx, cy, r)
            else -> drawJuice(canvas, cx, cy, r)
        }
    }

    /** Bague moletée d'objectif, index doré, disque blanc. */
    private fun drawLens(c: Canvas, cx: Float, cy: Float, r: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeWidth = dp(2f)
        paint.color = light
        paint.alpha = if (enabled) 150 else 60
        val n = 60
        for (i in 0 until n) {
            val a = (i * 2.0 * Math.PI / n).toFloat()
            val ca = cos(a)
            val sa = sin(a)
            c.drawLine(cx + ca * r, cy + sa * r, cx + ca * (r - dp(6f)), cy + sa * (r - dp(6f)), paint)
        }
        paint.alpha = 255
        paint.color = accent
        paint.strokeWidth = dp(3f)
        c.drawLine(cx, cy - r, cx, cy - r + dp(10f), paint)
        paint.style = Paint.Style.FILL
        if (chosen) {
            val s = r * 0.42f
            paint.color = accent
            c.drawRect(cx - s, cy - s, cx + s, cy + s, paint)
            return
        }
        paint.color = if (pressed) 0xFFBDBDBD.toInt() else light
        if (!enabled) paint.alpha = 90
        c.drawCircle(cx, cy, r - if (pressed) dp(15f) else dp(12f), paint)
        paint.alpha = 255
    }

    /** Disque crème, filet de fond, pastille rouge. */
    private fun drawPortfolio(c: Canvas, cx: Float, cy: Float, r: Float) {
        paint.style = Paint.Style.FILL
        paint.color = light
        if (!enabled) paint.alpha = 90
        c.drawCircle(cx, cy, r, paint)
        paint.alpha = 255
        paint.color = 0xFF150B0B.toInt()
        c.drawCircle(cx, cy, r - dp(3f), paint)
        paint.color = if (pressed) accentDark else accent
        if (!enabled) paint.alpha = 90
        if (chosen) {
            val s = r * 0.38f
            rect.set(cx - s, cy - s, cx + s, cy + s)
            c.drawRoundRect(rect, dp(4f), dp(4f), paint)
        } else {
            c.drawCircle(cx, cy, r - if (pressed) dp(11f) else dp(8f), paint)
        }
        paint.alpha = 255
    }

    /** Gros bouton jaune à tranche, carré sombre quand le mode auto tourne. */
    private fun drawJuice(c: Canvas, cx: Float, cy: Float, r: Float) {
        paint.style = Paint.Style.FILL
        val lip = dp(5f)
        val rr = r - lip / 2f
        val face = if (enabled) accent else 0xFF5A5A62.toInt()
        val edge = if (enabled) accentDark else 0xFF3A3A40.toInt()
        if (!pressed) {
            paint.color = edge
            c.drawCircle(cx, cy + lip / 2f, rr, paint)
        }
        paint.color = face
        val fy = if (pressed) cy + lip / 2f else cy - lip / 2f
        c.drawCircle(cx, fy, rr, paint)
        if (chosen) {
            val s = rr * 0.36f
            paint.color = 0xFF141418.toInt()
            rect.set(cx - s, fy - s, cx + s, fy + s)
            c.drawRoundRect(rect, dp(6f), dp(6f), paint)
        }
    }
}

/** Juice : onde qui part du déclencheur. [progress] de 0 à 1. */
class BurstDrawable(private val color: Int, private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    var progress = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val p = progress
        val r0 = b.width() * 0.25f
        val r = r0 + (b.width() / 2f - r0) * p
        paint.color = color
        paint.alpha = ((1f - p) * 255).toInt().coerceIn(0, 255)
        paint.strokeWidth = (1f - p) * 8f * density + 1f
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
