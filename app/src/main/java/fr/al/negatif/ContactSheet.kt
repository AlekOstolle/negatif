package fr.al.negatif

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import java.util.Locale
import kotlin.math.max

/** Planche contact : toutes les vues d'une série sur une seule image, numérotées. */
object ContactSheet {

    private const val BOX = 400      // case d'une vue (px)
    private const val GAP = 24
    private const val LABEL = 48     // place du numéro sous la vue
    private const val MARGIN = 56
    private const val HEADER = 120

    fun build(context: Context, title: String, frames: List<Media.Item>): Bitmap {
        val n = frames.size
        val cols = when {
            n <= 4 -> max(1, n)
            n <= 12 -> 4
            n <= 25 -> 5
            else -> 6
        }
        val rows = (n + cols - 1) / cols
        val w = MARGIN * 2 + cols * BOX + (cols - 1) * GAP
        val h = MARGIN * 2 + HEADER + rows * (BOX + LABEL) + (rows - 1) * GAP
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF111111.toInt())

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 56f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9E9E9E.toInt()
            textSize = 32f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFB74D.toInt()
            textSize = 30f
            textAlign = Paint.Align.CENTER
        }
        val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(title, MARGIN.toFloat(), MARGIN + 56f, titlePaint)
        canvas.drawText(if (n > 1) "$n vues" else "$n vue", MARGIN.toFloat(), MARGIN + 104f, subPaint)

        frames.forEachIndexed { i, item ->
            val x0 = MARGIN + (i % cols) * (BOX + GAP)
            val y0 = MARGIN + HEADER + (i / cols) * (BOX + LABEL + GAP)
            val bmp = runCatching { Media.decode(context, item.uri, maxSide = BOX) }.getOrNull()
            if (bmp != null) {
                canvas.drawBitmap(bmp, x0 + (BOX - bmp.width) / 2f, y0 + (BOX - bmp.height) / 2f, imagePaint)
                bmp.recycle()
            }
            canvas.drawText(String.format(Locale.US, "%02d", item.index), x0 + BOX / 2f, y0 + BOX + 36f, numPaint)
        }
        return sheet
    }
}
