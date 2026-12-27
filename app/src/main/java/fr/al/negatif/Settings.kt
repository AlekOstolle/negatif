package fr.al.negatif

import android.content.Context
import org.json.JSONObject

/** Modes de déclenchement : icône, nom court et phrase qui dit ce qu'il fait (ressources traduites). */
enum class TriggerMode(val icon: Int, val title: Int, val hint: Int) {
    MANUAL(R.drawable.ic_touch_app, R.string.mode_manual, R.string.mode_manual_hint),
    INTERVAL(R.drawable.ic_timer, R.string.mode_interval, R.string.mode_interval_hint),
    SHARP(R.drawable.ic_center_focus_strong, R.string.mode_sharp, R.string.mode_sharp_hint),
    VOICE(R.drawable.ic_mic, R.string.mode_voice, R.string.mode_voice_hint);

    fun next(): TriggerMode = entries[(ordinal + 1) % entries.size]
}

/** Format du film : libellé et proportions de la vue (grand côté / petit côté), 0 = détection libre. */
enum class FilmFormat(val label: String, val ratio: Float) {
    AUTO("", 0f),
    F135("24×36", 1.5f),
    HALF("18×24", 24f / 18f),
    F645("6×4,5", 56f / 41.5f),
    F66("6×6", 1f),
    F67("6×7", 69f / 56f),
}

/** Réglages de l'appli, sauvegardés à chaque changement. */
class Settings(context: Context) {

    private val prefs = context.getSharedPreferences("negatif", Context.MODE_PRIVATE)

    var mode: TriggerMode = runCatching {
        TriggerMode.valueOf(prefs.getString(K_MODE, null) ?: TriggerMode.MANUAL.name)
    }.getOrDefault(TriggerMode.MANUAL)
        set(value) {
            field = value
            prefs.edit().putString(K_MODE, value.name).apply()
        }

    var intervalSec: Int = prefs.getInt(K_INTERVAL, 3)
        set(value) {
            field = value.coerceIn(1, 60)
            prefs.edit().putInt(K_INTERVAL, field).apply()
        }

    /** Temps d'immobilité avant la photo en mode "image nette". */
    var stableMs: Int = prefs.getInt(K_STABLE, 800)
        set(value) {
            field = value.coerceIn(200, 5000)
            prefs.edit().putInt(K_STABLE, field).apply()
        }

    var autoCrop: Boolean = prefs.getBoolean(K_CROP, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_CROP, value).apply()
        }

    /** Marge du recadrage en % : positive = garde plus autour, négative = rogne plus. */
    var cropMarginPct: Float = prefs.getFloat(K_MARGIN, 0f)
        set(value) {
            field = value
            prefs.edit().putFloat(K_MARGIN, value).apply()
        }

    /** true = négatif + positif, false = positif seul. (Même clé que la version 1.) */
    var saveNegative: Boolean = prefs.getBoolean(K_NEGATIVE, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_NEGATIVE, value).apply()
        }

    /** Rotation (0, 90, 180, 270) et miroir des vues prises hors série. */
    var rotation: Int = prefs.getInt(K_ROTATION, 0)
        set(value) {
            field = ((value % 360) + 360) % 360
            prefs.edit().putInt(K_ROTATION, field).apply()
        }

    var mirror: Boolean = prefs.getBoolean(K_MIRROR, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_MIRROR, value).apply()
        }

    /** Exposition bloquée hors série (null = automatique). */
    var exposure: ExposureLock? = runCatching {
        prefs.getString(K_EXPOSURE, null)?.let { ExposureLock.fromJson(JSONObject(it)) }
    }.getOrNull()
        set(value) {
            field = value
            prefs.edit().putString(K_EXPOSURE, value?.toJson()?.toString()).apply()
        }

    /** Correction d'exposition en tiers d'IL (-6 à +6). */
    var expComp: Int = prefs.getInt(K_EXP_COMP, 0)
        set(value) {
            field = value.coerceIn(-6, 6)
            prefs.edit().putInt(K_EXP_COMP, field).apply()
        }

    /** Format du film, pour aider le recadrage automatique. */
    var format: FilmFormat = runCatching {
        FilmFormat.valueOf(prefs.getString(K_FORMAT, null) ?: FilmFormat.AUTO.name)
    }.getOrDefault(FilmFormat.AUTO)
        set(value) {
            field = value
            prefs.edit().putString(K_FORMAT, value.name).apply()
        }

    /** Son du déclencheur. */
    var shutterSound: Boolean = prefs.getBoolean(K_SOUND, true)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_SOUND, value).apply()
        }

    /** Niveau à bulle sur l'aperçu (Pro). */
    var level: Boolean = prefs.getBoolean(K_LEVEL, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_LEVEL, value).apply()
        }

    /** Position de référence du niveau (gravité normalisée), calée sur la table lumineuse ; null = à plat. */
    var levelRef: FloatArray? = prefs.getString(K_LEVEL_REF, null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
        ?.takeIf { it.size == 3 }?.toFloatArray()
        set(value) {
            field = value
            prefs.edit().putString(K_LEVEL_REF, value?.joinToString(",")).apply()
        }

    /** RAW (DNG) du négatif enregistré à côté de chaque photo (Pro, téléphone compatible). */
    var raw: Boolean = prefs.getBoolean(K_RAW, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_RAW, value).apply()
        }

    /** Qualité JPEG des photos enregistrées (80 à 100). */
    var jpegQuality: Int = prefs.getInt(K_QUALITY, 95)
        set(value) {
            field = value.coerceIn(80, 100)
            prefs.edit().putInt(K_QUALITY, field).apply()
        }

    /** Le conseil « touche encore le profil pour le modifier » n'est montré qu'une fois. */
    var editHintShown: Boolean = prefs.getBoolean(K_EDIT_HINT, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_EDIT_HINT, value).apply()
        }

    private companion object {
        const val K_FORMAT = "film_format"
        const val K_SOUND = "shutter_sound"
        const val K_LEVEL = "level"
        const val K_LEVEL_REF = "level_ref"
        const val K_QUALITY = "jpeg_quality"
        const val K_RAW = "raw_dng"
        const val K_EDIT_HINT = "edit_hint_shown"
        const val K_EXPOSURE = "exposure_lock"
        const val K_EXP_COMP = "exposure_comp"
        const val K_ROTATION = "rotation"
        const val K_MIRROR = "mirror"
        const val K_MODE = "trigger_mode"
        const val K_INTERVAL = "interval_sec"
        const val K_STABLE = "stable_ms"
        const val K_CROP = "auto_crop"
        const val K_MARGIN = "crop_margin"
        const val K_NEGATIVE = "save_original"
    }
}
