package fr.al.negatif

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Recadrage automatique d'une vue de négatif, sur la luminance (0..255) d'une image réduite, AVANT inversion.
 *
 * Ce qui entoure une vue est uniforme et sans image : les deux bandes de séparation entre les vues
 * (le support nu, noires une fois inversées), les bords du film (support, perforations), la source
 * lumineuse ou le cache du porte-négatif. On classe chaque pixel en « bord » (support, plus clair,
 * ou opaque) ou « image », puis on cherche les lignes et colonnes presque entièrement « bord » :
 * la vue est la plage entre elles qui contient le centre.
 *
 * Le niveau du support n'est pas connu d'avance (source visible ou cachée, film couleur ou N&B) :
 * on essaie plusieurs niveaux et on garde le cadre le plus net (bandes franches autour, image dedans,
 * proportions d'une vue de film). Si le format du film est connu, ses proportions sont imposées.
 */
object AutoCrop {

    /** Écart toléré autour du niveau du support (éclairage inégal, bruit). */
    private const val TOL = 0.07f

    /** En dessous de cette fraction du support : opaque (cache, porte-négatif). */
    private const val OPAQUE = 0.10f

    /** Ligne « bande » si au moins cette fraction de ses pixels est du bord. */
    private const val BAND = 0.82f

    /** Proportions des vues (largeur / hauteur) : 24x36, 18x24, 6x4,5, 6x6, 6x7, 6x9, et leurs inverses. */
    private val RATIOS = floatArrayOf(1.5f, 1.333f, 1.2f, 1f, 0.833f, 0.75f, 0.667f)

    private class Found(val rect: FloatArray, val score: Float)

    /**
     * Retourne [gauche, haut, droite, bas] normalisés (0..1), ou null si rien de fiable.
     * [ratio] = grand côté / petit côté de la vue si le format est connu (1,5 pour du 24x36), 0 sinon.
     */
    fun detect(lum: IntArray, w: Int, h: Int, ratio: Float = 0f): FloatArray? = search(lum, w, h, ratio)?.rect

    private fun search(lum: IntArray, w: Int, h: Int, ratio: Float): Found? {
        val ratios = if (ratio > 0f) floatArrayOf(ratio, 1f / ratio) else RATIOS
        val n = w * h
        if (w < 16 || h < 16 || lum.size < n) return null
        val hist = IntArray(256)
        for (i in 0 until n) hist[lum[i].coerceIn(0, 255)]++
        val top = percentile(hist, n, 0.995f)
        if (top < 40) return null

        // Niveaux du support à essayer : des quantiles hauts, sans doublons proches.
        val levels = ArrayList<Int>()
        for (q in floatArrayOf(0.5f, 0.6f, 0.7f, 0.78f, 0.85f, 0.9f, 0.94f, 0.97f, 0.99f)) {
            val v = percentile(hist, n, q)
            if (v < top * 0.3f) continue
            if (levels.isEmpty() || v > levels.last() * 1.04f) levels += v
        }
        val border = BooleanArray(n)
        val film = BooleanArray(n) // support nu : ni source lumineuse, ni cache
        var best: Found? = null
        for (b in levels) {
            val lo = b * (1f - TOL)
            val hi = b * (1f + 2 * TOL)
            val op = b * OPAQUE
            for (i in 0 until n) {
                val v = lum[i]
                border[i] = v >= lo || v <= op
                film[i] = v in lo.toInt()..hi.toInt()
            }
            val r = frame(border, w, h) ?: continue
            balance(border, film, w, h, r)
            if (ratio > 0f) fit(border, film, w, h, r, ratios)
            val s = score(border, w, h, r, ratios, if (ratio > 0f) 3f else 1.5f)
            if (best == null || s > best.score) best = Found(
                floatArrayOf(r[0].toFloat() / w, r[1].toFloat() / h, r[2].toFloat() / w, r[3].toFloat() / h), s
            )
        }
        return best?.takeIf { it.score > 0.35f }
    }

    /** Cadre en pixels [x0, y0, x1, y1] : plages sans bande qui contiennent le centre, affinées deux fois. */
    private fun frame(border: BooleanArray, w: Int, h: Int): IntArray? {
        var x0 = 0
        var x1 = w
        var y0 = 0
        var y1 = h
        repeat(3) {
            val rows = FloatArray(h)
            for (y in 0 until h) rows[y] = fraction(border, w, y, x0, x1, true)
            val ry = pickRun(rows) ?: return null
            y0 = ry.first
            y1 = ry.second
            val cols = FloatArray(w)
            for (x in 0 until w) cols[x] = fraction(border, w, x, y0, y1, false)
            val rx = pickRun(cols) ?: return null
            x0 = rx.first
            x1 = rx.second
        }
        if (x1 - x0 < w * 0.15f || y1 - y0 < h * 0.15f) return null
        return intArrayOf(x0, y0, x1, y1)
    }

    /**
     * Les deux bandes de séparation d'une vue ont la même largeur, les deux bords du film aussi.
     * Une bande nettement plus large que celle d'en face cache un noir de l'image collé au bord
     * (même densité que le support) : on rend la différence à la vue.
     */
    private fun balance(border: BooleanArray, film: BooleanArray, w: Int, h: Int, r: IntArray) {
        // Colonnes (bandes gauche et droite), mesurées sur la hauteur de la vue
        run {
            fun isBand(x: Int) = fraction(border, w, x, r[1], r[3], false) >= BAND &&
                fraction(film, w, x, r[1], r[3], false) >= 0.35f
            var a = r[0]
            while (a > 0 && isBand(a - 1)) a--
            var b = r[2]
            while (b < w && isBand(b)) b++
            val left = r[0] - a
            val right = b - r[2]
            if (a > 0 && b < w && left > 0 && right > 0) {
                val g = min(left, right)
                val slack = max(2, (0.8f * g).toInt())
                if (left > g + slack) r[0] = a + g
                if (right > g + slack) r[2] = b - g
            }
        }
        // Lignes (bords du film en haut et en bas), mesurées sur la largeur de la vue
        run {
            fun isBand(y: Int) = fraction(border, w, y, r[0], r[2], true) >= BAND &&
                fraction(film, w, y, r[0], r[2], true) >= 0.35f
            var a = r[1]
            while (a > 0 && isBand(a - 1)) a--
            var b = r[3]
            while (b < h && isBand(b)) b++
            val top = r[1] - a
            val bottom = b - r[3]
            if (a > 0 && b < h && top > 0 && bottom > 0) {
                val g = min(top, bottom)
                val slack = max(2, (0.8f * g).toInt())
                if (top > g + slack) r[1] = a + g
                if (bottom > g + slack) r[3] = b - g
            }
        }
    }

    /**
     * Format connu : si la vue est trop courte dans un sens, un noir de l'image s'est confondu avec
     * le support. On l'allonge dans les bandes voisines (la plus large d'abord) jusqu'aux bonnes
     * proportions. Rien du côté où la vue touche le bord de l'image : elle peut y être coupée.
     */
    private fun fit(border: BooleanArray, film: BooleanArray, w: Int, h: Int, r: IntArray, ratios: FloatArray) {
        val width = r[2] - r[0]
        val height = r[3] - r[1]
        val aspect = width.toFloat() / height
        var q = ratios[0]
        for (v in ratios) if (abs(ln(aspect / v)) < abs(ln(aspect / q))) q = v
        if (abs(ln(aspect / q)) < 0.04f) return
        val rows = aspect > q // trop large : il manque de la hauteur
        val lo = if (rows) 1 else 0
        val hi = if (rows) 3 else 2
        val size = if (rows) h else w
        if (r[lo] <= 0 || r[hi] >= size) return
        fun isBand(i: Int) = if (rows) {
            fraction(border, w, i, r[0], r[2], true) >= BAND && fraction(film, w, i, r[0], r[2], true) >= 0.35f
        } else {
            fraction(border, w, i, r[1], r[3], false) >= BAND && fraction(film, w, i, r[1], r[3], false) >= 0.35f
        }
        var a = r[lo]
        while (a > 0 && isBand(a - 1)) a--
        var b = r[hi]
        while (b < size && isBand(b)) b++
        val before = r[lo] - a
        val after = b - r[hi]
        // On garde au moins un peu de bande de chaque côté (le vrai bord du film ou la séparation).
        val keep = max(1, (min(before, after) * 0.5f).toInt())
        var need = (if (rows) width / q - height else height * q - width).toInt()
        val first = if (before >= after) lo else hi
        for (side in intArrayOf(first, if (first == lo) hi else lo)) {
            if (need <= 0) break
            val room = (if (side == lo) before else after) - keep
            val take = min(need, max(0, room))
            if (side == lo) r[lo] -= take else r[hi] += take
            need -= take
        }
    }

    /** Fraction de pixels « bord » sur une ligne (row = true) ou une colonne, entre [a] et [b]. */
    private fun fraction(border: BooleanArray, w: Int, line: Int, a: Int, b: Int, row: Boolean): Float {
        if (b <= a) return 1f
        var c = 0
        if (row) {
            val base = line * w
            for (x in a until b) if (border[base + x]) c++
        } else {
            for (y in a until b) if (border[y * w + line]) c++
        }
        return c.toFloat() / (b - a)
    }

    /**
     * Qualité d'un cadre : bandes franches juste dehors, image juste dedans, proportions d'une vue,
     * centre de l'image dedans.
     */
    private fun score(border: BooleanArray, w: Int, h: Int, r: IntArray, ratios: FloatArray, weight: Float): Float {
        val (x0, y0, x1, y1) = r
        val bw = max(1, ((x1 - x0) * 0.02f).toInt())
        val bh = max(1, ((y1 - y0) * 0.02f).toInt())
        var outside = 0f
        var inside = 0f
        var sides = 0
        fun band(ax: Int, bx: Int, ay: Int, by: Int): Float? {
            val cx0 = ax.coerceIn(0, w)
            val cx1 = bx.coerceIn(0, w)
            val cy0 = ay.coerceIn(0, h)
            val cy1 = by.coerceIn(0, h)
            if (cx1 <= cx0 || cy1 <= cy0) return null
            var c = 0
            for (y in cy0 until cy1) for (x in cx0 until cx1) if (border[y * w + x]) c++
            return c.toFloat() / ((cx1 - cx0) * (cy1 - cy0))
        }
        // Dehors : une bande collée au bord du cadre (le bord de l'image compte comme bande).
        val o = listOf(
            band(x0 - bw, x0, y0, y1), band(x1, x1 + bw, y0, y1),
            band(x0, x1, y0 - bh, y0), band(x0, x1, y1, y1 + bh),
        )
        var edges = 0
        for (v in o) {
            if (v == null) edges++
            outside += v ?: 0.3f // bord de l'image : indice faible
            sides++
        }
        if (edges >= 3) return -1f
        outside /= sides
        val ins = listOf(
            band(x0, x0 + 3 * bw, y0, y1), band(x1 - 3 * bw, x1, y0, y1),
            band(x0, x1, y0, y0 + 3 * bh), band(x0, x1, y1 - 3 * bh, y1),
        )
        for (v in ins) inside += 1f - (v ?: 0f)
        inside /= 4f
        val aspect = (x1 - x0).toFloat() / (y1 - y0)
        var dev = Float.MAX_VALUE
        for (q in ratios) dev = min(dev, abs(ln(aspect / q)))
        val area = (x1 - x0).toFloat() * (y1 - y0) / (w * h)
        return outside + 0.6f * inside - weight * dev + 0.3f * area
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

    /** Plage continue sans bande qui contient le centre (ou la plus proche), au moins 12 % de long. */
    private fun pickRun(p: FloatArray): Pair<Int, Int>? {
        val len = p.size
        val center = len / 2f
        var best: Pair<Int, Int>? = null
        var bestDist = Float.MAX_VALUE
        var i = 0
        while (i < len) {
            if (p[i] >= BAND) {
                i++
                continue
            }
            var j = i
            while (j < len && p[j] < BAND) j++
            if (j - i >= len * 0.12f) {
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
