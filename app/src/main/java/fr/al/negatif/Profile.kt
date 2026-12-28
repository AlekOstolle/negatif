package fr.al.negatif

import android.content.Context
import android.graphics.ColorMatrix
import android.hardware.camera2.CameraMetadata
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

/** Balance des blancs appliquée au capteur (fixe = couleurs reproductibles d'une vue à l'autre). */
enum class Wb(val title: Int, val icon: Int, val mode: Int) {
    AUTO(R.string.wb_auto, R.drawable.ic_wb_auto, CameraMetadata.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT(R.string.wb_daylight, R.drawable.ic_wb_sunny, CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY(R.string.wb_cloudy, R.drawable.ic_filter_drama, CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    INCANDESCENT(R.string.wb_tungsten, R.drawable.ic_wb_incandescent, CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT(R.string.wb_fluorescent, R.drawable.ic_wb_iridescent, CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT);

    fun next(): Wb = entries[(ordinal + 1) % entries.size]
}

/**
 * Un profil = tous les réglages d'une "pellicule".
 * Chaîne appliquée à chaque pixel (valeurs 0..1) :
 *   1. inversion normalisée par la couleur du support : p = 1 - x / base
 *   2. niveaux par canal : (p - lo) / (hi - lo)
 *   3. balance R/V/B et exposition (x 2^IL)
 *   4. contraste autour de 0,5
 *   5. saturation
 * Tout est linéaire, donc compilé en une seule ColorMatrix (GPU pour l'aperçu, identique pour la photo).
 */
class Profile(
    val id: String,
    var name: String,
    val builtIn: Boolean = false,
) {
    /**
     * Profil de départ d'origine : 0 C-41, 1 ECN-2, 2 N&B, -1 pour un profil custom. Ne change pas si on le renomme.
     * Les profils de départ se modifient aussi en version gratuite, et « Réinitialiser » les ramène à leur réglage d'origine.
     */
    var origin = -1
    val starter: Boolean get() = origin >= 0
    var invert = true
    var wb = Wb.DAYLIGHT
    var base = floatArrayOf(1f, 1f, 1f)
    var lo = floatArrayOf(0f, 0f, 0f)
    var hi = floatArrayOf(1f, 1f, 1f)
    var exposure = 0f
    var contrast = 1f
    var saturation = 1f
    var red = 1f
    var green = 1f
    var blue = 1f

    fun setFrom(o: Profile) {
        invert = o.invert
        wb = o.wb
        base = o.base.copyOf()
        lo = o.lo.copyOf()
        hi = o.hi.copyOf()
        exposure = o.exposure
        contrast = o.contrast
        saturation = o.saturation
        red = o.red
        green = o.green
        blue = o.blue
    }

    /** Normal et Inversé ne se modifient pas. */
    val editable: Boolean get() = !builtIn

    /** Réglages encore ceux d'un « Inversé » sans retouche (profil perso jamais calibré). */
    fun isUntouched(): Boolean =
        invert && wb == Wb.DAYLIGHT && base.all { it == 1f } && lo.all { it == 0f } && hi.all { it == 1f } &&
            exposure == 0f && contrast == 1f && saturation == 1f && red == 1f && green == 1f && blue == 1f

    fun copyAs(newId: String = id, newName: String = name, newBuiltIn: Boolean = builtIn): Profile =
        Profile(newId, newName, newBuiltIn).also { it.setFrom(this) }

    /** Remet à neutre tout sauf le nom, l'inversion et la balance des blancs. */
    fun resetAdjustments() {
        base = floatArrayOf(1f, 1f, 1f)
        lo = floatArrayOf(0f, 0f, 0f)
        hi = floatArrayOf(1f, 1f, 1f)
        exposure = 0f
        contrast = 1f
        saturation = 1f
        red = 1f
        green = 1f
        blue = 1f
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("origin", origin)
        put("invert", invert)
        put("wb", wb.name)
        put("base", base.toJsonArray())
        put("lo", lo.toJsonArray())
        put("hi", hi.toJsonArray())
        put("exposure", exposure.toDouble())
        put("contrast", contrast.toDouble())
        put("saturation", saturation.toDouble())
        put("red", red.toDouble())
        put("green", green.toDouble())
        put("blue", blue.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject): Profile = Profile(o.getString("id"), o.optString("name", "Perso"), false).apply {
            invert = o.optBoolean("invert", true)
            wb = runCatching { Wb.valueOf(o.optString("wb", Wb.DAYLIGHT.name)) }.getOrDefault(Wb.DAYLIGHT)
            base = o.optJSONArray("base").toFloat3(1f)
            lo = o.optJSONArray("lo").toFloat3(0f)
            hi = o.optJSONArray("hi").toFloat3(1f)
            exposure = o.optDouble("exposure", 0.0).toFloat()
            contrast = o.optDouble("contrast", 1.0).toFloat()
            saturation = o.optDouble("saturation", 1.0).toFloat()
            red = o.optDouble("red", 1.0).toFloat()
            green = o.optDouble("green", 1.0).toFloat()
            blue = o.optDouble("blue", 1.0).toFloat()
            // Profils enregistrés avant la 1.16 : on reconnaît les profils de départ à leur nom.
            origin = if (o.has("origin")) o.optInt("origin", -1) else Presets.starterRank(this).let { if (it < 3) it else -1 }
        }

        private fun FloatArray.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it.toDouble()) } }

        private fun JSONArray?.toFloat3(default: Float): FloatArray =
            FloatArray(3) { i -> (this?.optDouble(i, default.toDouble()) ?: default.toDouble()).toFloat() }
    }
}

object Presets {
    const val NORMAL_ID = "p_normal"
    const val DEFAULT_ID = "p_inv"

    /** Profils fixes, non modifiables : Normal (diapositive, objet) et Inversé (négatif brut). */
    fun all(ctx: Context): List<Profile> = listOf(
        Profile(NORMAL_ID, ctx.getString(R.string.profile_normal), true).apply {
            invert = false
            wb = Wb.AUTO
        },
        Profile(DEFAULT_ID, ctx.getString(R.string.profile_inverted), true),
    )

    /**
     * Les 3 profils perso de départ, un par grand type de négatif : couleur C-41 (masque orange),
     * noir et blanc, cinéma ECN-2 (masque plus dense). Points de départ à affiner avec la pipette et Auto.
     */
    fun starters(ctx: Context, newId: () -> String): List<Profile> = listOf(
        Profile(newId(), "C-41").apply {
            base = floatArrayOf(0.92f, 0.60f, 0.38f)
            lo = floatArrayOf(0.02f, 0.02f, 0.02f)
            hi = floatArrayOf(0.72f, 0.72f, 0.72f)
            contrast = 1.1f
            saturation = 1.15f
        },
        Profile(newId(), "ECN-2").apply {
            base = floatArrayOf(0.84f, 0.45f, 0.27f)
            lo = floatArrayOf(0.02f, 0.02f, 0.02f)
            hi = floatArrayOf(0.70f, 0.70f, 0.70f)
            contrast = 1.05f
            saturation = 1.1f
        },
        Profile(newId(), ctx.getString(R.string.profile_bw)).apply {
            base = floatArrayOf(0.86f, 0.86f, 0.86f)
            lo = floatArrayOf(0.02f, 0.02f, 0.02f)
            hi = floatArrayOf(0.75f, 0.75f, 0.75f)
            contrast = 1.15f
            saturation = 0f
        },
    ).onEachIndexed { i, p -> p.origin = i }

    /** Place dans la rangée : C-41, ECN-2, N&B (même renommés), puis les profils custom. */
    fun rowRank(p: Profile): Int = if (p.origin >= 0) p.origin else 3

    /** Profil de départ reconnu à son nom (profils enregistrés avant la 1.16), quelle que soit la langue de création. */
    fun starterRank(p: Profile): Int = when (p.name) {
        "C-41" -> 0
        "ECN-2" -> 1
        "N&B", "B&W" -> 2
        else -> 3
    }
}

object ColorMath {
    private const val LR = 0.2126f
    private const val LG = 0.7152f
    private const val LB = 0.0722f

    fun matrix(p: Profile): ColorMatrix = ColorMatrix(values(p))

    /** Les 20 valeurs de la matrice (format ColorMatrix, décalages en 0..255). */
    fun values(p: Profile): FloatArray {
        val gains = floatArrayOf(p.red, p.green, p.blue)
        val ev = 2f.pow(p.exposure)
        val k = p.contrast
        val a = FloatArray(3)
        val b = FloatArray(3)
        for (c in 0..2) {
            // 1. inversion : p = a1 * x + b1
            val a1 = if (p.invert) -1f / p.base[c].coerceAtLeast(0.02f) else 1f
            val b1 = if (p.invert) 1f else 0f
            // 2. niveaux : l = a2 * p + b2
            val range = (p.hi[c] - p.lo[c]).coerceAtLeast(0.02f)
            val a2 = 1f / range
            val b2 = -p.lo[c] / range
            // 3. balance + exposition, 4. contraste
            val g = gains[c] * ev
            a[c] = a1 * a2 * g * k
            b[c] = ((b1 * a2 + b2) * g - 0.5f) * k + 0.5f
        }
        // 5. saturation (mélange avec la luminance Rec.709)
        val s = p.saturation
        val sat = arrayOf(
            floatArrayOf(LR * (1 - s) + s, LG * (1 - s), LB * (1 - s)),
            floatArrayOf(LR * (1 - s), LG * (1 - s) + s, LB * (1 - s)),
            floatArrayOf(LR * (1 - s), LG * (1 - s), LB * (1 - s) + s),
        )
        val m = FloatArray(20)
        for (i in 0..2) {
            var off = 0f
            for (j in 0..2) {
                m[i * 5 + j] = sat[i][j] * a[j]
                off += sat[i][j] * b[j]
            }
            m[i * 5 + 4] = off * 255f // ColorMatrix travaille en 0..255
        }
        m[18] = 1f // alpha inchangé
        return m
    }
}
