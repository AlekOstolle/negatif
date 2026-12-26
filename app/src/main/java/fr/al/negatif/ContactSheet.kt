package fr.al.negatif

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** Planche contact 9:16 : toutes les vues d'une série, serrées, numéro juste sous chaque vue. */
object ContactSheet {

    const val W = 2160
    const val H = 3840
    private const val MARGIN = 72
    private const val HEADER = 150
    private const val GAP = 14        // entre deux vues
    private const val LABEL = 40      // numéro sous la vue (collé à elle)

    /** Disposition choisie : colonnes, taille d'une case (largeur, hauteur). */
    data class Layout(val cols: Int, val rows: Int, val boxW: Int, val boxH: Int)

    /**
     * Nombre de colonnes qui donne les plus grandes vues dans la page, pour des vues de
     * proportion [aspect] (largeur / hauteur).
     */
    fun layout(n: Int, aspect: Float): Layout {
        val availW = W - 2 * MARGIN
        val availH = H - 2 * MARGIN - HEADER
        var best = Layout(1, n, 1, 1)
        var bestArea = -1.0
        for (cols in 1..10) {
            val rows = ceil(n / cols.toDouble()).toInt().coerceAtLeast(1)
            var boxW = (availW - (cols - 1) * GAP) / cols.toDouble()
            var boxH = boxW / aspect
            val needH = rows * (boxH + LABEL) + (rows - 1) * GAP
            if (needH > availH) {
                boxH = (availH - rows * LABEL - (rows - 1) * GAP) / rows.toDouble()
                boxW = boxH * aspect
            }
            if (boxW <= 0 || boxH <= 0) continue
            val area = boxW * boxH
            if (area > bestArea) {
                bestArea = area
                best = Layout(cols, rows, boxW.toInt(), boxH.toInt())
            }
        }
        return best
    }

    fun build(context: Context, title: String, countLabel: String, frames: List<Media.Item>): Bitmap {
        val n = frames.size
        // Proportion la plus courante des vues (paysage ou portrait)
        val aspects = frames.mapNotNull { Media.size(context, it.uri) }
            .map { (w, h) -> w.toFloat() / h.coerceAtLeast(1) }
            .sorted()
        val aspect = if (aspects.isEmpty()) 1.5f else aspects[aspects.size / 2].coerceIn(0.4f, 2.5f)
        val lay = layout(n, aspect)

        val sheet = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF0B0B0B.toInt())

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 64f
            typeface = Fonts.title(context)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE1A25B.toInt()
            textSize = 30f
            typeface = Fonts.mono(context)
            letterSpacing = 0.08f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE1A25B.toInt()
            textSize = 26f
            typeface = Fonts.mono(context)
            textAlign = Paint.Align.LEFT
        }
        val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(title, MARGIN.toFloat(), MARGIN + 60f, titlePaint)
        canvas.drawText(countLabel.uppercase(Locale.getDefault()), MARGIN.toFloat(), MARGIN + 108f, subPaint)

        // Grille centrée dans la place qui reste
        val gridW = lay.cols * lay.boxW + (lay.cols - 1) * GAP
        val gridH = lay.rows * (lay.boxH + LABEL) + (lay.rows - 1) * GAP
        val left = (W - gridW) / 2
        val top = MARGIN + HEADER + ((H - 2 * MARGIN - HEADER - gridH) / 2).coerceAtLeast(0)

        frames.forEachIndexed { i, item ->
            val x0 = left + (i % lay.cols) * (lay.boxW + GAP)
            val y0 = top + (i / lay.cols) * (lay.boxH + LABEL + GAP)
            val bmp = runCatching {
                Media.decode(context, item.uri, maxSide = maxOf(lay.boxW, lay.boxH))
            }.getOrNull()
            var imgLeft = x0.toFloat()
            var imgBottom = (y0 + lay.boxH).toFloat()
            if (bmp != null) {
                val s = min(lay.boxW / bmp.width.toFloat(), lay.boxH / bmp.height.toFloat())
                val w = (bmp.width * s).roundToInt()
                val h = (bmp.height * s).roundToInt()
                imgLeft = x0 + (lay.boxW - w) / 2f
                val imgTop = y0 + (lay.boxH - h) / 2f
                imgBottom = imgTop + h
                canvas.drawBitmap(bmp, null, android.graphics.RectF(imgLeft, imgTop, imgLeft + w, imgBottom), imagePaint)
                bmp.recycle()
            }
            // Numéro collé sous l'image, aligné sur son bord gauche
            canvas.drawText(String.format(Locale.US, "%02d", item.index), imgLeft, imgBottom + 30f, numPaint)
        }
        return sheet
    }
}
