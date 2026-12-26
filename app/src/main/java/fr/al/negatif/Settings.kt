package fr.al.negatif

import android.content.Context
import org.json.JSONObject

/** Modes de déclenchement : icône et nom (ressources traduites). */
enum class TriggerMode(val icon: Int, val title: Int) {
    MANUAL(R.drawable.ic_touch_app, R.string.mode_manual),
    INTERVAL(R.drawable.ic_timer, R.string.mode_interval),
    SHARP(R.drawable.ic_center_focus_strong, R.string.mode_sharp),
    VOICE(R.drawable.ic_mic, R.string.mode_voice);

    fun next(): TriggerMode = entries[(ordinal + 1) % entries.size]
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

    /** Le conseil « touche encore le profil pour le modifier » n'est montré qu'une fois. */
    var editHintShown: Boolean = prefs.getBoolean(K_EDIT_HINT, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(K_EDIT_HINT, value).apply()
        }

    private companion object {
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
