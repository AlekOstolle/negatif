package fr.al.negatif

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/** Cadre en pointillés montrant le recadrage automatique prévu. */
class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xFF00E5FF.toInt()
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }

    /** Couleur du cadre (selon la direction artistique). */
    var color: Int
        get() = paint.color
        set(value) {
            paint.color = value
            invalidate()
        }

    /** [gauche, haut, droite, bas] normalisés, ou null pour ne rien afficher. */
    var rect: FloatArray? = null
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = rect ?: return
        canvas.drawRect(r[0] * width, r[1] * height, r[2] * width, r[3] * height, paint)
    }
}
