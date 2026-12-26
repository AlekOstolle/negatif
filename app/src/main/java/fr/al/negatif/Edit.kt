package fr.al.negatif

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Retouche d'une vue, appliquée à son négatif enregistré (gardé en entier) :
 * cadre en fractions 0..1 de l'image redressée, redressement en degrés, profil de couleurs.
 */
class FrameEdit(val crop: FloatArray, val angle: Float, val profileId: String?) {

    fun withProfile(id: String?) = FrameEdit(crop.copyOf(), angle, id)

    fun rotated90() = FrameEdit(CropMath.rotated90(crop), angle, profileId)

    fun sameAs(o: FrameEdit) = crop.contentEquals(o.crop) && angle == o.angle && profileId == o.profileId

    fun toJson(): JSONObject = JSONObject().apply {
        put("c", JSONArray().also { a -> crop.forEach { a.put(it.toDouble()) } })
        put("a", angle.toDouble())
        put("p", profileId ?: "")
    }

    companion object {
        fun full(profileId: String? = null) = FrameEdit(CropMath.FULL.copyOf(), 0f, profileId)

        fun fromJson(o: JSONObject): FrameEdit? {
            val a = o.optJSONArray("c") ?: return null
            if (a.length() != 4) return null
            val c = FloatArray(4) { a.optDouble(it, if (it < 2) 0.0 else 1.0).toFloat() }
            return FrameEdit(CropMath.clamp(c), o.optDouble("a", 0.0).toFloat(), o.optString("p", "").ifEmpty { null })
        }
    }
}

/** Calculs du cadre (sans Android, testables à part). */
object CropMath {

    val FULL = floatArrayOf(0f, 0f, 1f, 1f)

    /** Taille minimale du cadre, en fraction de l'image. */
    const val MIN_SIZE = 0.05f

    const val LEFT = 1
    const val TOP = 2
    const val RIGHT = 4
    const val BOTTOM = 8
    const val MOVE = 16

    /**
     * Partie du cadre [c] attrapée au point (x, y) (fractions de l'image) : bords et coins
     * (combinaison de LEFT, TOP, RIGHT, BOTTOM), MOVE à l'intérieur, 0 ailleurs.
     */
    fun hit(c: FloatArray, x: Float, y: Float, tolX: Float, tolY: Float): Int {
        val dl = abs(x - c[0])
        val dr = abs(x - c[2])
        val dt = abs(y - c[1])
        val db = abs(y - c[3])
        val inX = x >= c[0] - tolX && x <= c[2] + tolX
        val inY = y >= c[1] - tolY && y <= c[3] + tolY
        var g = 0
        if (inY) {
            if (dl <= tolX && dl <= dr) g = g or LEFT else if (dr <= tolX) g = g or RIGHT
        }
        if (inX) {
            if (dt <= tolY && dt <= db) g = g or TOP else if (db <= tolY) g = g or BOTTOM
        }
        if (g == 0 && x > c[0] && x < c[2] && y > c[1] && y < c[3]) g = MOVE
        return g
    }

    /** Cadre [s] déplacé de (dx, dy) selon la partie attrapée, gardé dans l'image. */
    fun drag(s: FloatArray, grab: Int, dx: Float, dy: Float): FloatArray {
        var l = s[0]
        var t = s[1]
        var r = s[2]
        var b = s[3]
        if (grab == MOVE) {
            val w = r - l
            val h = b - t
            l = (l + dx).coerceIn(0f, 1f - w)
            t = (t + dy).coerceIn(0f, 1f - h)
            r = l + w
            b = t + h
        } else {
            if (grab and LEFT != 0) l = (l + dx).coerceIn(0f, r - MIN_SIZE)
            if (grab and RIGHT != 0) r = (r + dx).coerceIn(l + MIN_SIZE, 1f)
            if (grab and TOP != 0) t = (t + dy).coerceIn(0f, b - MIN_SIZE)
            if (grab and BOTTOM != 0) b = (b + dy).coerceIn(t + MIN_SIZE, 1f)
        }
        return floatArrayOf(l, t, r, b)
    }

    /** Même cadre après rotation de l'image de 90° dans le sens horaire. */
    fun rotated90(c: FloatArray) = floatArrayOf(1f - c[3], c[0], 1f - c[1], c[2])

    /** Cadre remis dans l'image, avec une taille minimale. */
    fun clamp(c: FloatArray): FloatArray {
        val l = c[0].coerceIn(0f, 1f - MIN_SIZE)
        val t = c[1].coerceIn(0f, 1f - MIN_SIZE)
        return floatArrayOf(l, t, c[2].coerceIn(l + MIN_SIZE, 1f), c[3].coerceIn(t + MIN_SIZE, 1f))
    }
}

/** Rendu d'une retouche en pleine définition, avec les mêmes opérations que l'aperçu de l'éditeur. */
object EditRender {

    /** Redresse [src] autour de son centre, découpe le cadre et applique la matrice (null = aucune). */
    fun render(src: Bitmap, crop: FloatArray, angle: Float, matrix: ColorMatrix?): Bitmap {
        val w = src.width
        val h = src.height
        val l = (crop[0] * w).roundToInt().coerceIn(0, w - 1)
        val t = (crop[1] * h).roundToInt().coerceIn(0, h - 1)
        val r = (crop[2] * w).roundToInt().coerceIn(l + 1, w)
        val b = (crop[3] * h).roundToInt().coerceIn(t + 1, h)
        val out = Bitmap.createBitmap(r - l, b - t, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        canvas.translate(-l.toFloat(), -t.toFloat())
        if (angle != 0f) canvas.rotate(angle, w / 2f, h / 2f)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (matrix != null) paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    /**
     * Cadre de la vue détecté sur un négatif redressé (petite copie, coins vides en blanc comme
     * la table lumineuse), marge comprise ; null si aucune vue n'est trouvée.
     */
    fun detectCrop(negative: Bitmap, angle: Float, marginPct: Float, ratio: Float = 0f): FloatArray? {
        val w = negative.width
        val h = negative.height
        val s = min(1f, 480f / max(w, h))
        val sw = max(16, (w * s).roundToInt())
        val sh = max(16, (h * s).roundToInt())
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(small)
        canvas.drawColor(Color.WHITE)
        canvas.scale(sw / w.toFloat(), sh / h.toFloat())
        if (angle != 0f) canvas.rotate(angle, w / 2f, h / 2f)
        canvas.drawBitmap(negative, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        small.recycle()
        val lum = IntArray(px.size) { i ->
            val c = px[i]
            (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8
        }
        return AutoCrop.detect(lum, sw, sh, ratio)?.let { CropMath.clamp(AutoCrop.withMargin(it, marginPct)) }
    }
}
