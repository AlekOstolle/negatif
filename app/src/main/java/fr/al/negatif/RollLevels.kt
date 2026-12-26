package fr.al.negatif

import kotlin.math.min

/**
 * Couleurs calées sur toute la pellicule : on cumule l'histogramme des négatifs de chaque vue,
 * puis on calcule des niveaux communs (au lieu de les caler sur une seule vue).
 */
object RollLevels {

    /** Histogramme R, V, B (3 x 256) de pixels ARGB opaques. */
    fun histogram(px: IntArray): IntArray {
        val h = IntArray(768)
        for (c in px) {
            if ((c ushr 24) != 0xFF) continue
            h[(c shr 16) and 0xFF]++
            h[256 + ((c shr 8) and 0xFF)]++
            h[512 + (c and 0xFF)]++
        }
        return h
    }

    fun add(total: IntArray, frame: IntArray) {
        for (i in 0 until min(total.size, frame.size)) total[i] += frame[i]
    }

    /**
     * Niveaux (lo, hi) à mettre dans un profil de support [base], à partir de l'histogramme
     * des négatifs. Même logique que le bouton Auto (0,2 % et 99,8 %), sur toutes les vues.
     */
    fun levels(hist: IntArray, base: FloatArray, invert: Boolean): Pair<FloatArray, FloatArray>? {
        if (hist.size < 768) return null
        val lo = FloatArray(3)
        val hi = FloatArray(3)
        for (c in 0..2) {
            val b = base[c].coerceAtLeast(0.02f)
            // Plus clair que le support = pas du film (perforations, lumière parasite) : ignoré.
            val maxBin = if (invert) min(255, (b * 1.02f * 255f).toInt()) else 255
            val minBin = 3 // cache opaque
            var n = 0L
            for (v in minBin..maxBin) n += hist[c * 256 + v]
            if (n < 1000) return null
            val vDark = bin(hist, c, minBin, maxBin, n, 0.002)
            val vLight = bin(hist, c, minBin, maxBin, n, 0.998)
            val black: Float
            val white: Float
            if (invert) {
                black = 1f - vLight / 255f / b // négatif le plus clair = noir du positif
                white = 1f - vDark / 255f / b
            } else {
                black = vDark / 255f
                white = vLight / 255f
            }
            if (white - black < 0.05f) return null
            lo[c] = black
            hi[c] = white
        }
        return lo to hi
    }

    private fun bin(hist: IntArray, c: Int, from: Int, to: Int, n: Long, q: Double): Int {
        val target = (n * q).toLong()
        var acc = 0L
        for (v in from..to) {
            acc += hist[c * 256 + v]
            if (acc > target) return v
        }
        return to
    }
}
