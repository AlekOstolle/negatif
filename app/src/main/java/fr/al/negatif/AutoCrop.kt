package fr.al.negatif

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Recadrage automatique d'une vue de négatif photographiée sur une source lumineuse.
 *
 * Travaille sur la luminance (0..255) d'une image réduite, AVANT inversion :
 *  - la source lumineuse est la zone la plus claire (ignorée) ;
 *  - le support du film (bords, inter-vues, zone des perforations) est un peu plus sombre ;
 *  - l'image elle-même est plus dense (plus sombre) que le support.
 * On garde la plage continue de lignes et de colonnes contenant de l'image autour du centre :
 * c'est la vue centrale, sans les bords du film ni les vues voisines.
 */
object AutoCrop {

    /** Pixel "image" s'il est plus dense que le support d'au moins 10 %. */
    private const val CONTENT = 0.10f

    /** Ligne ou colonne "image" si au moins 5 % de ses pixels sont de l'image. */
    private const val PROFILE = 0.05f

    /** Retourne [gauche, haut, droite, bas] normalisés (0..1), ou null si rien de fiable. */
    fun detect(lum: IntArray, w: Int, h: Int): FloatArray? {
        val n = w * h
        if (w < 16 || h < 16 || lum.size < n) return null

        val hist = IntArray(256)
        for (i in 0 until n) hist[lum[i].coerceIn(0, 255)]++
        val light = percentile(hist, n, 0.99f)
        if (light < 60) return null // pas de source lumineuse derrière

        val lightT = (light * 0.88f).toInt()  // au-dessus : source lumineuse, perforations
        val opaqueT = (light * 0.05f).toInt() // en dessous : cache opaque, passe-vue
        val film = IntArray(256)
        var filmN = 0
        for (v in (opaqueT + 1) until lightT) {
            film[v] = hist[v]
            filmN += hist[v]
        }
        if (filmN < n * 0.05f) return null

        // Support du film ~ partie la plus claire du film (légèrement sous-estimé, c'est voulu).
        val base = max(1, percentile(film, filmN, 0.85f))
        val contentT = base * (1f - CONTENT)
        val content = BooleanArray(n) { i -> lum[i] > opaqueT && lum[i] < contentT }

        var x0 = 0
        var x1 = w
        var y0 = 0
        var y1 = h
        repeat(2) {
            val rows = FloatArray(h)
            val cw = (x1 - x0).toFloat()
            for (y in 0 until h) {
                var c = 0
                val row = y * w
                for (x in x0 until x1) if (content[row + x]) c++
                rows[y] = c / cw
            }
            val ry = pickRun(rows) ?: return null
            y0 = ry.first
            y1 = ry.second

            val cols = FloatArray(w)
            val ch = (y1 - y0).toFloat()
            for (x in 0 until w) {
                var c = 0
                for (y in y0 until y1) if (content[y * w + x]) c++
                cols[x] = c / ch
            }
            val rx = pickRun(cols) ?: return null
            x0 = rx.first
            x1 = rx.second
        }
        if (x1 - x0 < w * 0.2f || y1 - y0 < h * 0.2f) return null
        return floatArrayOf(x0.toFloat() / w, y0.toFloat() / h, x1.toFloat() / w, y1.toFloat() / h)
    }

    /** Marge en % de la taille du cadre : positive = plus large, négative = rogne plus. */
    fun withMargin(r: FloatArray, marginPct: Float): FloatArray {
        val mx = (r[2] - r[0]) * marginPct / 100f
        val my = (r[3] - r[1]) * marginPct / 100f
        return floatArrayOf(
            (r[0] - mx).coerceIn(0f, 1f),
            (r[1] - my).coerceIn(0f, 1f),
            (r[2] + mx).coerceIn(0f, 1f),
            (r[3] + my).coerceIn(0f, 1f),
        )
    }

    private fun percentile(hist: IntArray, n: Int, q: Float): Int {
        val target = (n * q).toLong()
        var acc = 0L
        for (v in 0..255) {
            acc += hist[v]
            if (acc > target) return v
        }
        return 255
    }

    /** Plage continue "avec image" qui contient le centre (petits trous comblés). */
    private fun pickRun(p: FloatArray): Pair<Int, Int>? {
        val len = p.size
        val on = BooleanArray(len) { p[it] > PROFILE }
        // Comble les trous étroits (zones très sombres de la scène) sans fusionner deux vues.
        val maxGap = max(1, (len * 0.015f).toInt())
        var i = 0
        while (i < len) {
            if (on[i]) {
                i++
                continue
            }
            var j = i
            while (j < len && !on[j]) j++
            if (i > 0 && j < len && j - i <= maxGap) for (k in i until j) on[k] = true
            i = j
        }
        val center = len / 2f
        var best: Pair<Int, Int>? = null
        var bestDist = Float.MAX_VALUE
        i = 0
        while (i < len) {
            if (!on[i]) {
                i++
                continue
            }
            var j = i
            while (j < len && on[j]) j++
            if (j - i >= len * 0.1f) {
                val dist = if (center >= i && center < j) 0f else min(abs(center - i), abs(center - j))
                if (dist < bestDist) {
                    bestDist = dist
                    best = i to j
                }
            }
            i = j
        }
        return best
    }
}
