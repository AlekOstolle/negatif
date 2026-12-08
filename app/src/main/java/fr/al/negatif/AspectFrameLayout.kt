package fr.al.negatif

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/** Cadre au format 3:4 (portrait), centré : l'aperçu remplit exactement la zone, comme la photo. */
class AspectFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** largeur / hauteur */
    var ratio = 3f / 4f
        set(value) {
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        var tw = w
        var th = (w / ratio).toInt()
        if (th > h) {
            th = h
            tw = (h * ratio).toInt()
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(tw, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(th, MeasureSpec.EXACTLY),
        )
    }
}
