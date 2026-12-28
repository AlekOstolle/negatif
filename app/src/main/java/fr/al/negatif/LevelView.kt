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
        /**
         * Écart entre la position du téléphone et la référence (à plat, ou calée sur la table) :
         * deux angles en degrés, vers la droite et vers le haut de l'écran. [gravity] = capteur de gravité
         * (repère du téléphone), [ref] = gravité normalisée de la référence (null = posé à plat, écran en l'air).
         */
        fun angles(gravity: FloatArray, ref: FloatArray?): FloatArray? {
            val g = unit(gravity) ?: return null
            val r = ref ?: floatArrayOf(0f, 0f, 1f)
            // Repère autour de la référence : e1 suit le bord droit du téléphone, e2 = r x e1 suit le haut.
            val axis = if (kotlin.math.abs(r[0]) < 0.9f) floatArrayOf(1f, 0f, 0f) else floatArrayOf(0f, 1f, 0f)
            val d = axis[0] * r[0] + axis[1] * r[1] + axis[2] * r[2]
            val e1 = unit(floatArrayOf(axis[0] - d * r[0], axis[1] - d * r[1], axis[2] - d * r[2])) ?: return null
            val e2 = floatArrayOf(r[1] * e1[2] - r[2] * e1[1], r[2] * e1[0] - r[0] * e1[2], r[0] * e1[1] - r[1] * e1[0])
            fun deg(e: FloatArray) = Math.toDegrees(
                kotlin.math.asin((g[0] * e[0] + g[1] * e[1] + g[2] * e[2]).coerceIn(-1f, 1f).toDouble())
            ).toFloat()
            return floatArrayOf(deg(e1), deg(e2))
        }

        fun unit(v: FloatArray): FloatArray? {
            val n = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            return if (n < 1e-3f) null else floatArrayOf(v[0] / n, v[1] / n, v[2] / n)
        }

        /** En dessous : parallèle. */
        const val FLAT = 0.7f

        /** Écart (degrés) qui place la bulle à mi-chemin du bord. */
        const val SPREAD = 4f
    }
}
