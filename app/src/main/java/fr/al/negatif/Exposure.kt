package fr.al.negatif

import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Exposition bloquée : temps de pose (ns) et sensibilité mesurés par la caméra au moment du blocage,
 * avec la correction d'exposition (en tiers d'IL) active à ce moment-là.
 * timeNs = 0 : téléphone sans réglage manuel, l'exposition est simplement figée par la caméra.
 */
class ExposureLock(val timeNs: Long, val iso: Int, val comp: Int) {

    val manual: Boolean get() = timeNs > 0 && iso > 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("t", timeNs)
        put("i", iso)
        put("c", comp)
    }

    companion object {
        fun fromJson(o: JSONObject?): ExposureLock? = o?.let {
            ExposureLock(it.optLong("t", 0L), it.optInt("i", 0), it.optInt("c", 0))
        }
    }
}

object ExposureMath {

    /** Au-delà, on monte les ISO plutôt que d'allonger la pose (aperçu fluide, pas de flou). */
    const val MAX_TIME_NS = 125_000_000L // 1/8 s

    /** Durée d'une image de l'aperçu à 30 images/s. */
    const val FRAME_NS = 33_333_333L

    /**
     * Temps de pose et ISO à envoyer à la caméra : valeurs bloquées décalées de [thirds] tiers d'IL,
     * dans les limites du capteur. On allonge la pose d'abord (moins de bruit), puis on joue sur les ISO.
     */
    fun effective(
        timeNs: Long,
        iso: Int,
        thirds: Int,
        tMin: Long,
        tMax: Long,
        isoMin: Int,
        isoMax: Int,
    ): Pair<Long, Int> {
        var t = timeNs * 2.0.pow(thirds / 3.0)
        var s = iso.toDouble()
        val longest = min(tMax.toDouble(), max(MAX_TIME_NS.toDouble(), timeNs.toDouble()))
        if (t > longest) {
            s *= t / longest
            t = longest
        }
        if (t < tMin) {
            s *= t / tMin
            t = tMin.toDouble()
        }
        return t.roundToLong().coerceIn(tMin, tMax) to s.roundToInt().coerceIn(isoMin, isoMax)
    }

    /**
     * Image d'analyse (luminance 0..255) presque toute blanche ou toute noire au capteur : 90 % des points
     * aux extrêmes. Avec un profil inversé, une image toute blanche au capteur s'affiche noire.
     */
    fun badlyExposed(lum: IntArray): Boolean {
        if (lum.isEmpty()) return false
        var bright = 0
        var dark = 0
        for (v in lum) {
            if (v >= 240) bright++ else if (v <= 16) dark++
        }
        val limit = lum.size * 0.9
        return bright >= limit || dark >= limit
    }

    /** « 1/250 s, ISO 50 » */
    fun describe(timeNs: Long, iso: Int): String {
        val time = if (timeNs >= 400_000_000L) {
            String.format(Locale.getDefault(), "%.1f s", timeNs / 1e9)
        } else {
            "1/${(1e9 / timeNs.coerceAtLeast(1L)).roundToInt()} s"
        }
        return "$time, ISO $iso"
    }
}
