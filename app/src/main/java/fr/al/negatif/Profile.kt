package fr.al.negatif

import android.graphics.ColorMatrix
import android.hardware.camera2.CameraMetadata
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

/** Balance des blancs appliquée au capteur (fixe = couleurs reproductibles d'une vue à l'autre). */
enum class Wb(val label: String, val mode: Int) {
    AUTO("Auto", CameraMetadata.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Lumière du jour", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Nuageux", CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    INCANDESCENT("Tungstène", CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluorescent", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT);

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
        }

        private fun FloatArray.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it.toDouble()) } }

        private fun JSONArray?.toFloat3(default: Float): FloatArray =
            FloatArray(3) { i -> (this?.optDouble(i, default.toDouble()) ?: default.toDouble()).toFloat() }
    }
}

object Presets {
    const val DEFAULT_ID = "p_inv"

    fun all(): List<Profile> = listOf(
        Profile("p_normal", "Normal", true).apply {
            invert = false
            wb = Wb.AUTO
        },
        Profile(DEFAULT_ID, "Inversé", true),
        Profile("p_bw", "N&B", true).apply {
            saturation = 0f
            contrast = 1.2f
        },
        // Point de départ générique pour la couleur (C-41) : compense un masque orange "moyen".
        // Pour des couleurs justes : profil perso + Pipette sur le bord du film + Auto.
        Profile("p_color", "Couleur", true).apply {
            base = floatArrayOf(0.92f, 0.60f, 0.38f)
            hi = floatArrayOf(0.85f, 0.85f, 0.85f)
            contrast = 1.1f
        },
    )
}

object ColorMath {
    private const val LR = 0.2126f
    private const val LG = 0.7152f
    private const val LB = 0.0722f

    fun matrix(p: Profile): ColorMatrix {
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
        return ColorMatrix(m)
    }
}
