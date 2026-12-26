package fr.al.negatif

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

/**
 * Niveau à bulle posé sur l'aperçu : la bulle part du côté qui est trop haut et devient or quand le
 * téléphone est parallèle à la table (moins de [FLAT] degrés). L'angle s'affiche dessous.
 */
class LevelView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var gold = 0xFFE1A25B.toInt()
    var face: Typeface = Typeface.MONOSPACE
        set(value) {
            field = value
            text.typeface = value
        }

    private val density = resources.displayMetrics.density
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
        color = 0xFFFFFFFF.toInt()
    }

    /** Inclinaison en degrés : vers la droite (x) et vers le haut de l'écran (y). */
    private var ax = 0f
    private var ay = 0f
    private var flat = false

    fun set(degX: Float, degY: Float) {
        ax = degX
        ay = degY
        val nowFlat = hypot(ax, ay) < FLAT
        if (nowFlat && !flat) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        flat = nowFlat
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width.toFloat(), height - 16f * density)
        val cx = width / 2f
        val cy = size / 2f
        val r = size / 2f - density
        canvas.drawCircle(cx, cy, r, disc)
        ring.color = if (flat) gold else 0x66FFFFFF
        canvas.drawCircle(cx, cy, r, ring)
        // Cercle de tolérance au centre
        val br = 6f * density
        val reach = r - br - 2f * density
        val tol = reach * FLAT / (FLAT + SPREAD) + br
        ring.color = if (flat) gold else 0x99FFFFFF.toInt()
        canvas.drawCircle(cx, cy, tol, ring)
        // Bulle : écart compressé (précis près du centre, borné au bord)
        val d = hypot(ax, ay)
        val k = if (d < 1e-3f) 0f else reach * (d / (d + SPREAD)) / d
        bubble.color = if (flat) gold else 0xE6FFFFFF.toInt()
        canvas.drawCircle(cx + ax * k, cy - ay * k, br, bubble)
        text.color = if (flat) gold else 0xFFFFFFFF.toInt()
        canvas.drawText(String.format(Locale.getDefault(), "%.1f°", d), cx, height - 3f * density, text)
    }

    companion object {
        /** En dessous : parallèle. */
        const val FLAT = 0.7f

        /** Écart (degrés) qui place la bulle à mi-chemin du bord. */
        const val SPREAD = 4f
    }
}
