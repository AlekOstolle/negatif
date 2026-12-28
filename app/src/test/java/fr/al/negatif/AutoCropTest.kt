package fr.al.negatif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max

/**
 * Recadrage automatique : ta vraie capture d'écran (et ses variantes de lumière), des bandes de film
 * simulées, et les cas limites (image vide, marge en mm).
 */
class AutoCropTest {

    private class Gray(val lum: IntArray, val w: Int, val h: Int)

    private fun load(path: String): Gray {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream(path)) { "ressource absente : $path" }
        val img = stream.use { ImageIO.read(it) }
        val w = img.width
        val h = img.height
        val lum = IntArray(w * h) { i -> img.raster.getSample(i % w, i / w, 0) }
        return Gray(lum, w, h)
    }

    /** Plus grand écart d'un bord, en fraction de la taille de la vue. */
    private fun edgeError(got: FloatArray, truth: FloatArray): Float {
        val w = truth[2] - truth[0]
        val h = truth[3] - truth[1]
        return maxOf(abs(got[0] - truth[0]) / w, abs(got[2] - truth[2]) / w, abs(got[1] - truth[1]) / h, abs(got[3] - truth[3]) / h)
    }

    // Cadre rose de ta capture (vue entre les deux bandes noires), en fractions de l'image.
    private val captureTruth = floatArrayOf(0.282f, 0.183f, 0.667f, 0.618f)

    @Test
    fun realCapture_allSizes() {
        for (name in listOf("capture_120x160", "capture_240x320", "capture_360x480")) {
            val g = load("autocrop/$name.png")
            val r = AutoCrop.detect(g.lum, g.w, g.h)
            assertNotNull("$name : aucun cadre trouvé", r)
            val e = edgeError(r!!, captureTruth)
            assertTrue("$name : écart ${"%.1f".format(e * 100)} % (cadre ${r.joinToString { "%.3f".format(it) }})", e <= 0.03f)
        }
    }

    @Test
    fun realCapture_lightVariants() {
        for (name in listOf("bruit", "degrade", "gamma0_8", "gamma1_25", "sombre_x0_7", "sature_x1_3")) {
            val g = load("autocrop/${name}_240x320.png")
            val r = AutoCrop.detect(g.lum, g.w, g.h)
            assertNotNull("$name : aucun cadre trouvé", r)
            val e = edgeError(r!!, captureTruth)
            assertTrue("$name : écart ${"%.1f".format(e * 100)} %", e <= 0.03f)
        }
    }

    @Test
    fun simulatedStrips() {
        val lines = requireNotNull(javaClass.classLoader?.getResourceAsStream("autocrop/synth/truth.txt"))
            .bufferedReader().readLines().filter { it.isNotBlank() }
        var ok = 0
        var close = 0
        val fails = mutableListOf<String>()
        for (l in lines) {
            val p = l.split(" ")
            val g = load("autocrop/synth/${p[0]}")
            val truth = FloatArray(4) { p[1 + it].toFloat().coerceIn(0f, 1f) }
            val r = AutoCrop.detect(g.lum, g.w, g.h)
            val e = if (r == null) 9f else edgeError(r, truth)
            if (e <= 0.03f) ok++ else fails += "${p[0]} ${p.drop(5).joinToString(" ")} écart ${if (r == null) "aucun" else "%.1f %%".format(e * 100)}"
            if (e <= 0.06f) close++
        }
        // Le banc complet (1 300 bandes) donne environ 93 % à 3 % près ; ici 16 cas sur 18 au moins,
        // et aucun cadre à côté (tous à moins de 6 %).
        val report = "$ok/${lines.size} à 3 %, $close/${lines.size} à 6 % :\n" + fails.joinToString("\n")
        assertTrue(report, ok >= lines.size - 2)
        assertEquals(report, lines.size, close)
    }

    @Test
    fun uniformImage_hasNoFrame() {
        val w = 240
        val h = 320
        assertNull(AutoCrop.detect(IntArray(w * h) { 230 }, w, h))
        assertNull(AutoCrop.detect(IntArray(w * h) { 20 }, w, h))
    }

    @Test
    fun drawnFrame_betweenTwoSeparators() {
        // Table lumineuse 235, bande de film (support 150) horizontale, deux vues séparées par des bandes
        // de support ; la vue du milieu va de x 60 à 180, y 110 à 210 sur une image 240 x 320.
        val w = 240
        val h = 320
        val lum = IntArray(w * h) { 235 }
        val rnd = java.util.Random(3)
        for (y in 90 until 230) for (x in 0 until w) lum[y * w + x] = 150
        for (y in 110 until 210) {
            for (x in 0 until w) {
                val inFrame = x in 60 until 180 || x in 0 until 52 || x in 188 until w
                if (inFrame) lum[y * w + x] = 30 + rnd.nextInt(90)
            }
        }
        val r = AutoCrop.detect(lum, w, h)
        assertNotNull(r)
        val truth = floatArrayOf(60f / w, 110f / h, 180f / w, 210f / h)
        assertTrue("cadre ${r!!.joinToString { "%.3f".format(it) }}", edgeError(r, truth) <= 0.04f)
    }

    @Test
    fun margin_isInMillimetresOfFilm() {
        val w = 240
        val h = 320
        // Vue 135 en largeur : 36 x 24 mm. Le petit côté (24 mm) occupe 0.3 x 320 = 96 px.
        val frame = floatArrayOf(0.2f, 0.35f, 0.8f, 0.65f)
        assertTrue(AutoCrop.withMargin(frame, 0f, w, h).contentEquals(frame))
        val wider = AutoCrop.withMargin(frame, 2f, w, h)
        val narrower = AutoCrop.withMargin(frame, -1f, w, h)
        assertTrue(wider[0] < frame[0] && wider[1] < frame[1] && wider[2] > frame[2] && wider[3] > frame[3])
        assertTrue(narrower[0] > frame[0] && narrower[1] > frame[1] && narrower[2] < frame[2] && narrower[3] < frame[3])
        // 2 mm de chaque côté, avec 96 px pour 24 mm : 8 px, soit 8 / 320 en hauteur.
        assertEquals(frame[1] - 8f / h, wider[1], 0.004f)
        // Une grosse marge reste dans l'image.
        val big = AutoCrop.withMargin(frame, 30f, w, h)
        assertTrue(big.all { it in 0f..1f })
        assertTrue(max(big[2] - big[0], big[3] - big[1]) <= 1f)
    }
}
