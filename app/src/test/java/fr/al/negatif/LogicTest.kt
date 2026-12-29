package fr.al.negatif

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Exposition bloquée : valeurs envoyées au capteur, image mal exposée, affichage. */
class ExposureTest {

    private val tMin = 10_000L          // 1/100 000 s
    private val tMax = 1_000_000_000L   // 1 s
    private val isoMin = 50
    private val isoMax = 3200

    @Test
    fun noCorrection_keepsLockedValues() {
        assertEquals(8_000_000L to 100, ExposureMath.effective(8_000_000L, 100, 0, tMin, tMax, isoMin, isoMax))
    }

    @Test
    fun plusOneStop_doublesTimeFirst() {
        val (t, iso) = ExposureMath.effective(8_000_000L, 100, 3, tMin, tMax, isoMin, isoMax)
        assertEquals(16_000_000L, t)
        assertEquals(100, iso)
    }

    @Test
    fun longExposure_isCappedThenIsoRises() {
        // 1/10 s + 2 IL = 0,4 s : plafonné à 1/8 s, le reste passe dans les ISO.
        val (t, iso) = ExposureMath.effective(100_000_000L, 100, 6, tMin, tMax, isoMin, isoMax)
        assertEquals(ExposureMath.MAX_TIME_NS, t)
        assertEquals(320, iso)
    }

    @Test
    fun minusTwoStops_shortensTime() {
        val (t, iso) = ExposureMath.effective(8_000_000L, 100, -6, tMin, tMax, isoMin, isoMax)
        assertEquals(2_000_000L, t)
        assertEquals(100, iso)
    }

    @Test
    fun valuesStayInSensorLimits() {
        for (thirds in -6..6) for (t0 in listOf(20_000L, 1_000_000L, 30_000_000L, 125_000_000L)) for (iso0 in listOf(50, 400, 3200)) {
            val (t, iso) = ExposureMath.effective(t0, iso0, thirds, tMin, tMax, isoMin, isoMax)
            assertTrue(t in tMin..tMax)
            assertTrue(iso in isoMin..isoMax)
        }
    }

    @Test
    fun badlyExposed_onlyWhenAlmostAllWhiteOrBlack() {
        assertTrue(ExposureMath.badlyExposed(IntArray(1000) { 250 }))
        assertTrue(ExposureMath.badlyExposed(IntArray(1000) { 5 }))
        assertFalse(ExposureMath.badlyExposed(IntArray(1000) { 128 }))
        // Négatif normal sur table lumineuse : beaucoup de blanc autour, mais pas 90 %.
        assertFalse(ExposureMath.badlyExposed(IntArray(1000) { if (it < 700) 250 else 120 }))
        assertFalse(ExposureMath.badlyExposed(IntArray(0)))
    }

    @Test
    fun describe() {
        assertEquals("1/125 s, ISO 100", ExposureMath.describe(8_000_000L, 100))
        assertTrue(ExposureMath.describe(500_000_000L, 50).endsWith(" s, ISO 50"))
    }

    @Test
    fun lockJsonRoundTrip() {
        val lock = ExposureLock(8_000_000L, 200, -2)
        val back = ExposureLock.fromJson(JSONObject(lock.toJson().toString()))!!
        assertEquals(8_000_000L, back.timeNs)
        assertEquals(200, back.iso)
        assertEquals(-2, back.comp)
        assertTrue(back.manual)
        assertFalse(ExposureLock(0L, 0, 0).manual)
        assertNull(ExposureLock.fromJson(null))
    }
}

/** Déclenchement « stable » : attend que l'image bouge, puis qu'elle s'immobilise. */
class SharpDetectorTest {

    private fun frame(v: Int, seed: Int = 0) = IntArray(160 * 120) { i -> (v + ((i * 31 + seed * 7) % 40)).coerceIn(0, 255) }

    @Test
    fun shootsAfterStableTime_thenWaitsForNextFrame() {
        val d = SharpDetector()
        d.stableMs = 800
        d.arm()
        var t = 0L
        val a = frame(100)
        assertFalse(d.process(a, t))           // première trame
        t += 100; assertFalse(d.process(a, t)) // immobile : chrono lancé
        t += 500; assertFalse(d.process(a, t)) // pas encore 800 ms
        t += 400; assertTrue(d.process(a, t))  // 900 ms : photo
        assertEquals(SharpDetector.State.SHOOTING, d.state)
        d.shotDone()
        assertEquals(SharpDetector.State.WAIT_CHANGE, d.state)
        // Même vue : pas de nouvelle photo.
        repeat(20) { t += 100; assertFalse(d.process(a, t)) }
        // Vue suivante (image très différente), puis immobile : nouvelle photo.
        val b = frame(170, seed = 3)
        t += 100; assertFalse(d.process(b, t))
        assertEquals(SharpDetector.State.WAIT_STABLE, d.state)
        var shot = false
        repeat(15) { t += 100; if (d.process(b, t)) shot = true }
        assertTrue(shot)
    }

    @Test
    fun movingImage_neverShoots() {
        val d = SharpDetector()
        d.arm()
        var t = 0L
        repeat(50) { i ->
            t += 100
            assertFalse(d.process(frame(60 + (i % 2) * 40, seed = i), t))
        }
    }

    @Test
    fun emptyLightTable_neverShoots() {
        val d = SharpDetector()
        d.arm()
        val flat = IntArray(160 * 120) { 240 }
        var t = 0L
        repeat(40) { t += 100; assertFalse(d.process(flat, t)) }
    }

    @Test
    fun cancelledShot_goesBackToWaiting() {
        val d = SharpDetector()
        d.stableMs = 200
        d.arm()
        val a = frame(90)
        var t = 0L
        var shot = false
        repeat(10) { t += 100; if (d.process(a, t)) shot = true }
        assertTrue(shot)
        d.shotCancelled()
        assertEquals(SharpDetector.State.WAIT_STABLE, d.state)
        d.disarm()
        assertEquals(SharpDetector.State.IDLE, d.state)
        assertFalse(d.process(a, t + 100))
    }
}

/** Noms des fichiers d'une série, y compris les copies « (1) » faites par Android. */
class MediaNamesTest {

    @Test
    fun kinds() {
        assertEquals(Media.Kind.FRAME to 1, Media.kindOf("Série 1_001.jpg"))
        assertEquals(Media.Kind.FRAME to 1, Media.kindOf("Série 1_001 (1).jpg"))
        assertEquals(Media.Kind.FRAME to 12, Media.kindOf("Série 1_012 (2).JPG"))
        assertEquals(Media.Kind.FRAME to 1234, Media.kindOf("Roll_1234.jpg"))
        assertEquals(Media.Kind.NEGATIVE to 3, Media.kindOf("Série 1_003_negatif.jpg"))
        assertEquals(Media.Kind.NEGATIVE to 3, Media.kindOf("Série 1_003_negatif (1).jpg"))
        assertEquals(Media.Kind.SHEET to 0, Media.kindOf("Série 1_planche.jpg"))
        assertEquals(Media.Kind.SHEET to 0, Media.kindOf("Série 1_planche (3).jpg"))
        assertEquals(Media.Kind.COVER to 0, Media.kindOf("Série 1_pochette.jpg"))
        assertEquals(Media.Kind.OTHER to 0, Media.kindOf("Série 1_003_raw.dng"))
        assertEquals(Media.Kind.OTHER to 0, Media.kindOf("IMG (1).jpg"))
        assertEquals(Media.Kind.OTHER to 0, Media.kindOf("Série 1_01.jpg")) // 2 chiffres : pas une vue de l'appli
        // Dossier dont le nom finit par des chiffres ou contient « _negatif ».
        assertEquals(Media.Kind.FRAME to 7, Media.kindOf("Roll 2024_007.jpg"))
        assertEquals(Media.Kind.FRAME to 2, Media.kindOf("X_negatif_002.jpg"))
        assertEquals(Media.Kind.NEGATIVE to 2, Media.kindOf("X_negatif_002_negatif.jpg"))
        // Numéro absurdement long : pas de plantage.
        assertEquals(Media.Kind.FRAME to 0, Media.kindOf("A_123456789012345.jpg"))
    }

    @Test
    fun copies() {
        assertTrue(Media.isNameOrCopy("Série 1_003.jpg", "Série 1_003.jpg"))
        assertTrue(Media.isNameOrCopy("Série 1_003.jpg", "série 1_003.JPG"))
        assertTrue(Media.isNameOrCopy("Série 1_003.jpg", "Série 1_003 (1).jpg"))
        assertTrue(Media.isNameOrCopy("Série 1_003_raw.dng", "Série 1_003_raw (2).dng"))
        assertFalse(Media.isNameOrCopy("Série 1_003.jpg", "Série 1_0030 (1).jpg"))
        assertFalse(Media.isNameOrCopy("Série 1_003.jpg", "Série 1_003_negatif.jpg"))
        // Caractères spéciaux du nom pris tels quels (pas comme une expression).
        assertFalse(Media.isNameOrCopy("a.b_003.jpg", "aXb_003 (1).jpg"))
        assertTrue(Media.isNameOrCopy("a+b (x)_003.jpg", "a+b (x)_003 (1).jpg"))
    }
}

/** Matrice de couleurs d'un profil (même calcul pour l'aperçu et la photo). */
class ColorMathTest {

    /** Applique la matrice à une couleur 0..1. */
    private fun apply(m: FloatArray, r: Float, g: Float, b: Float): FloatArray {
        val c = floatArrayOf(r * 255, g * 255, b * 255)
        return FloatArray(3) { i -> (m[i * 5] * c[0] + m[i * 5 + 1] * c[1] + m[i * 5 + 2] * c[2] + m[i * 5 + 4]) / 255f }
    }

    @Test
    fun normalProfile_isIdentity() {
        val p = Profile("n", "Normal", true).apply { invert = false }
        val m = ColorMath.values(p)
        val out = apply(m, 0.2f, 0.5f, 0.9f)
        assertArrayEquals(floatArrayOf(0.2f, 0.5f, 0.9f), out, 1e-4f)
        assertEquals(1f, m[18], 0f) // alpha
    }

    @Test
    fun inverted_filmBaseBecomesBlack_andDenseBecomesWhite() {
        val p = Profile("c", "C-41").apply { base = floatArrayOf(0.9f, 0.6f, 0.4f) }
        val m = ColorMath.values(p)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), apply(m, 0.9f, 0.6f, 0.4f), 1e-4f)
        assertArrayEquals(floatArrayOf(1f, 1f, 1f), apply(m, 0f, 0f, 0f), 1e-4f)
    }

    @Test
    fun levels_stretchRange() {
        val p = Profile("c", "x").apply {
            invert = false
            lo = floatArrayOf(0.2f, 0.2f, 0.2f)
            hi = floatArrayOf(0.6f, 0.6f, 0.6f)
        }
        val m = ColorMath.values(p)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), apply(m, 0.2f, 0.2f, 0.2f), 1e-4f)
        assertArrayEquals(floatArrayOf(1f, 1f, 1f), apply(m, 0.6f, 0.6f, 0.6f), 1e-4f)
    }

    @Test
    fun zeroSaturation_givesGray() {
        val p = Profile("bw", "N&B").apply { invert = false; saturation = 0f }
        val out = apply(ColorMath.values(p), 0.9f, 0.2f, 0.1f)
        assertEquals(out[0], out[1], 1e-4f)
        assertEquals(out[1], out[2], 1e-4f)
    }

    @Test
    fun exposureAndContrast() {
        val up = Profile("e", "x").apply { invert = false; exposure = 1f }
        assertEquals(0.5f, apply(ColorMath.values(up), 0.25f, 0.25f, 0.25f)[0], 1e-4f)
        val k = Profile("k", "x").apply { invert = false; contrast = 2f }
        assertEquals(0.5f, apply(ColorMath.values(k), 0.5f, 0.5f, 0.5f)[0], 1e-4f) // le gris moyen ne bouge pas
        assertEquals(0.7f, apply(ColorMath.values(k), 0.6f, 0.6f, 0.6f)[0], 1e-4f)
    }

    @Test
    fun tinyFilmBase_doesNotExplode() {
        val p = Profile("c", "x").apply { base = floatArrayOf(0f, 0f, 0f); hi = floatArrayOf(0f, 0f, 0f) }
        assertTrue(ColorMath.values(p).all { it.isFinite() })
    }
}

/** Profils : enregistrement, anciennes versions, ordre de la rangée. */
class ProfileTest {

    @Test
    fun jsonRoundTrip_keepsEverything() {
        val p = Profile("c_1", "Portra 400").apply {
            origin = 0
            invert = true
            wb = Wb.CLOUDY
            base = floatArrayOf(0.91f, 0.62f, 0.4f)
            lo = floatArrayOf(0.01f, 0.02f, 0.03f)
            hi = floatArrayOf(0.7f, 0.71f, 0.72f)
            exposure = 0.3f
            contrast = 1.2f
            saturation = 0.9f
            red = 1.05f
            green = 0.98f
            blue = 1.1f
        }
        val back = Profile.fromJson(JSONObject(p.toJson().toString()))
        assertEquals("c_1", back.id)
        assertEquals("Portra 400", back.name)
        assertEquals(0, back.origin)
        assertTrue(back.starter)
        assertEquals(Wb.CLOUDY, back.wb)
        assertArrayEquals(p.base, back.base, 1e-6f)
        assertArrayEquals(p.lo, back.lo, 1e-6f)
        assertArrayEquals(p.hi, back.hi, 1e-6f)
        assertEquals(0.3f, back.exposure, 1e-6f)
        assertEquals(1.2f, back.contrast, 1e-6f)
        assertEquals(0.9f, back.saturation, 1e-6f)
        assertEquals(1.1f, back.blue, 1e-6f)
        assertFalse(back.builtIn)
        assertTrue(back.editable)
    }

    @Test
    fun before116_startersRecognisedByName() {
        fun old(name: String) = Profile.fromJson(JSONObject().put("id", "c_x").put("name", name))
        assertEquals(0, old("C-41").origin)
        assertEquals(1, old("ECN-2").origin)
        assertEquals(2, old("N&B").origin)
        assertEquals(2, old("B&W").origin)
        assertEquals(-1, old("Mon profil").origin)
        assertFalse(old("Mon profil").starter)
    }

    @Test
    fun renamedStarter_keepsItsPlaceInTheRow() {
        val renamed = Profile("a", "Portra").apply { origin = 0 }
        val ecn = Profile("b", "ECN-2").apply { origin = 1 }
        val custom = Profile("c", "Custom")
        val sorted = listOf(custom, ecn, renamed).sortedBy { Presets.rowRank(it) }
        assertEquals(listOf("a", "b", "c"), sorted.map { it.id })
    }

    @Test
    fun copyDoesNotMakeAStarter() {
        val c41 = Profile("a", "C-41").apply { origin = 0; base = floatArrayOf(0.9f, 0.6f, 0.4f) }
        val copy = c41.copyAs("new", "Copie", false)
        assertEquals(-1, copy.origin)
        assertArrayEquals(c41.base, copy.base, 0f)
    }

    @Test
    fun resetAdjustments_keepsNameInversionAndWhiteBalance() {
        val p = Profile("a", "X").apply { wb = Wb.INCANDESCENT; invert = false; exposure = 1f; base = floatArrayOf(0.5f, 0.5f, 0.5f) }
        p.resetAdjustments()
        assertEquals("X", p.name)
        assertEquals(Wb.INCANDESCENT, p.wb)
        assertFalse(p.invert)
        assertEquals(0f, p.exposure, 0f)
        assertArrayEquals(floatArrayOf(1f, 1f, 1f), p.base, 0f)
    }

    @Test
    fun whiteBalanceCycle_visitsEveryMode() {
        var wb = Wb.AUTO
        val seen = mutableSetOf<Wb>()
        repeat(Wb.entries.size) { seen += wb; wb = wb.next() }
        assertEquals(Wb.entries.toSet(), seen)
        assertEquals(Wb.AUTO, wb)
    }

    @Test
    fun triggerModeCycle() {
        assertEquals(TriggerMode.INTERVAL, TriggerMode.MANUAL.next())
        assertEquals(TriggerMode.MANUAL, TriggerMode.VOICE.next())
    }
}

/** Séries : enregistrement complet, noms de dossier. */
class SeriesTest {

    @Test
    fun jsonRoundTrip() {
        val s = Series("s_1", "Vacances", "Vacances 2", count = 12, profileId = "c_1", rotation = 90, mirror = true,
            exposure = ExposureLock(4_000_000L, 100, 1))
        s.edits[3] = FrameEdit(floatArrayOf(0.1f, 0.2f, 0.8f, 0.9f), 1.5f, "c_1")
        val back = Series.fromJson(JSONObject(JSONArray().put(s.toJson()).toString().let { JSONArray(it).getJSONObject(0).toString() }))
        assertEquals("Vacances", back.name)
        assertEquals("Vacances 2", back.folder)
        assertEquals("Pictures/Negatif/Vacances 2", back.relativePath)
        assertEquals(12, back.count)
        assertEquals("c_1", back.profileId)
        assertEquals(90, back.rotation)
        assertTrue(back.mirror)
        assertEquals(4_000_000L, back.exposure!!.timeNs)
        val e = back.edits[3]!!
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.8f, 0.9f), e.crop, 1e-6f)
        assertEquals(1.5f, e.angle, 1e-6f)
        assertEquals("c_1", e.profileId)
    }

    @Test
    fun noExposure_noProfile() {
        val back = Series.fromJson(JSONObject(Series("s", "A", "A").toJson().toString()))
        assertNull(back.exposure)
        assertNull(back.profileId)
        assertTrue(back.edits.isEmpty())
    }

    @Test
    fun cleanFolderNames() {
        assertEquals("Série 1", SeriesStore.clean("Série 1"))
        assertEquals("a b", SeriesStore.clean("  a/\\:*?\"<>| b  "))
        assertEquals("", SeriesStore.clean("..."))
        assertEquals("Roll_02-b", SeriesStore.clean("Roll_02-b"))
        // Noms par défaut des autres langues : gardés tels quels.
        for (n in listOf("Serie 1", "シリーズ 1", "系列 1", "Fotogramas año 1"))
            assertEquals(n, SeriesStore.clean(n))
        // Coupé à 50 caractères, sans espace au bout.
        val long = SeriesStore.clean("a".repeat(49) + " bbbbbbbb")
        assertTrue(long.length <= 50)
        assertFalse(long.endsWith(" "))
    }
}

/** Cadre de la retouche : poignées, glissés, rotation, enregistrement. */
class CropMathTest {

    @Test
    fun rotateFourTimes_isIdentity() {
        val c = floatArrayOf(0.1f, 0.2f, 0.7f, 0.95f)
        var r = c
        repeat(4) { r = CropMath.rotated90(r) }
        assertArrayEquals(c, r, 1e-6f)
        // Un quart de tour : (l, t, r, b) -> (1 - b, l, 1 - t, r)
        assertArrayEquals(floatArrayOf(0.05f, 0.1f, 0.8f, 0.7f), CropMath.rotated90(c), 1e-6f)
    }

    @Test
    fun hitZones() {
        val c = floatArrayOf(0.2f, 0.2f, 0.8f, 0.8f)
        val tol = 0.03f
        assertEquals(CropMath.LEFT or CropMath.TOP, CropMath.hit(c, 0.2f, 0.2f, tol, tol))
        assertEquals(CropMath.RIGHT or CropMath.BOTTOM, CropMath.hit(c, 0.81f, 0.79f, tol, tol))
        assertEquals(CropMath.LEFT, CropMath.hit(c, 0.21f, 0.5f, tol, tol))
        assertEquals(CropMath.MOVE, CropMath.hit(c, 0.5f, 0.5f, tol, tol))
        assertEquals(0, CropMath.hit(c, 0.05f, 0.5f, tol, tol))
    }

    @Test
    fun dragStaysInImage_andKeepsMinimumSize() {
        val c = floatArrayOf(0.2f, 0.2f, 0.8f, 0.8f)
        val moved = CropMath.drag(c, CropMath.MOVE, 0.5f, -0.5f)
        assertArrayEquals(floatArrayOf(0.4f, 0f, 1f, 0.6f), moved, 1e-6f)
        val squashed = CropMath.drag(c, CropMath.LEFT, 0.9f, 0f)
        assertEquals(0.8f - CropMath.MIN_SIZE, squashed[0], 1e-6f)
        val out = CropMath.drag(c, CropMath.RIGHT or CropMath.BOTTOM, 1f, 1f)
        assertArrayEquals(floatArrayOf(0.2f, 0.2f, 1f, 1f), out, 1e-6f)
    }

    @Test
    fun clamp() {
        val c = CropMath.clamp(floatArrayOf(-0.2f, 0.5f, 1.4f, 0.5f))
        assertEquals(0f, c[0], 0f)
        assertEquals(1f, c[2], 0f)
        assertTrue(c[3] - c[1] >= CropMath.MIN_SIZE - 1e-6f)
    }

    @Test
    fun frameEditJson() {
        val e = FrameEdit(floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f), -2.5f, null)
        val back = FrameEdit.fromJson(JSONObject(e.toJson().toString()))!!
        assertTrue(back.sameAs(e))
        assertNull(FrameEdit.fromJson(JSONObject().put("c", JSONArray().put(0.1))))
        assertTrue(FrameEdit.full("p").withProfile("q").profileId == "q")
    }
}

/** Planche contact : toutes les vues tiennent dans la page 9:16, sans chevauchement. */
class ContactSheetTest {

    @Test
    fun everyCountFitsThePage() {
        for (aspect in listOf(1.5f, 0.667f, 1f, 2.5f, 0.4f)) for (n in 1..120) {
            val l = ContactSheet.layout(n, aspect)
            assertTrue("n=$n aspect=$aspect", l.cols * l.rows >= n)
            assertTrue(l.boxW > 0 && l.boxH > 0)
            val gridW = l.cols * l.boxW + (l.cols - 1) * 14
            val gridH = l.rows * (l.boxH + 40) + (l.rows - 1) * 14
            assertTrue("n=$n largeur $gridW", gridW <= ContactSheet.W - 2 * 72)
            assertTrue("n=$n hauteur $gridH", gridH <= ContactSheet.H - 2 * 72 - 150)
        }
    }

    @Test
    fun thirtySixLandscapeFrames_areReadable() {
        val l = ContactSheet.layout(36, 1.5f)
        assertTrue("case ${l.boxW} px", l.boxW >= 300)
    }
}

/** Mot « top » de la commande vocale. */
class VoiceWordsTest {

    @Test
    fun triggers() {
        for (p in listOf("top", "Top !", "TOP", "un top", "tope là", "taupe", "Tôp", "ok top go", "Topp", "トップ", "はい、トップ", "拍照", "拍")) {
            assertTrue(p, VoiceWords.isTrigger(p))
        }
        for (p in listOf("stop", "topaze", "photo", "", "toupie", "atop", "Foto", "写真", "照片", "ストップ")) {
            assertFalse(p, VoiceWords.isTrigger(p))
        }
    }
}

/** Niveau à bulle : angles vers la droite et vers le haut. */
class LevelMathTest {

    private val g = 9.81f

    @Test
    fun flatPhone_isLevel() {
        val a = LevelView.angles(floatArrayOf(0f, 0f, g), null)!!
        assertEquals(0f, a[0], 0.01f)
        assertEquals(0f, a[1], 0.01f)
    }

    @Test
    fun rightEdgeRaised_fiveDegrees() {
        val r = Math.toRadians(5.0)
        val a = LevelView.angles(floatArrayOf((g * sin(r)).toFloat(), 0f, (g * cos(r)).toFloat()), null)!!
        assertEquals(5f, a[0], 0.05f)
        assertEquals(0f, a[1], 0.05f)
    }

    @Test
    fun topEdgeRaised_fiveDegrees() {
        val r = Math.toRadians(5.0)
        val a = LevelView.angles(floatArrayOf(0f, (g * sin(r)).toFloat(), (g * cos(r)).toFloat()), null)!!
        assertEquals(0f, a[0], 0.05f)
        assertEquals(5f, a[1], 0.05f)
    }

    @Test
    fun calibratedOnTilted_table() {
        // Table penchée de 3° : une fois calé dessus, le téléphone posé à plat sur la table est de niveau.
        val r = Math.toRadians(3.0)
        val tilted = floatArrayOf((g * sin(r)).toFloat(), 0f, (g * cos(r)).toFloat())
        val ref = LevelView.unit(tilted)
        val a = LevelView.angles(tilted, ref)!!
        assertTrue(abs(a[0]) < 0.05f && abs(a[1]) < 0.05f)
    }

    @Test
    fun uprightReference_doesNotBreak() {
        // Référence debout (téléphone vertical) : le repère reste défini.
        val a = LevelView.angles(floatArrayOf(g, 0f, 0f), floatArrayOf(1f, 0f, 0f))
        assertNotNull(a)
        assertNull(LevelView.angles(floatArrayOf(0f, 0f, 0f), null))
    }
}
