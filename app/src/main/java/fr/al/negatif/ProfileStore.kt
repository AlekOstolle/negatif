package fr.al.negatif

import android.content.Context
import org.json.JSONArray
import java.util.UUID

/** Profils fixes + profils perso (sauvegardés), profil actif et option "garder l'original". */
class ProfileStore(context: Context) {

    private val prefs = context.getSharedPreferences("negatif", Context.MODE_PRIVATE)

    val presets: List<Profile> = Presets.all()
    val customs: MutableList<Profile> = mutableListOf()

    var selectedId: String = prefs.getString(KEY_SELECTED, null) ?: Presets.DEFAULT_ID
        private set

    var saveOriginal: Boolean = prefs.getBoolean(KEY_ORIGINAL, false)
        set(value) {
            field = value
            prefs.edit().putBoolean(KEY_ORIGINAL, value).apply()
        }

    init {
        val raw = prefs.getString(KEY_PROFILES, null)
        if (raw == null) {
            // Premier lancement : 3 emplacements perso, partant du profil "Couleur".
            val color = presets.first { it.id == "p_color" }
            for (i in 1..3) customs += color.copyAs(newId(), "Perso $i", false)
            saveProfiles()
        } else {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) customs += Profile.fromJson(arr.getJSONObject(i))
            }
        }
    }

    fun all(): List<Profile> = presets + customs

    fun find(id: String): Profile? = all().firstOrNull { it.id == id }

    fun selected(): Profile = find(selectedId) ?: presets.first { it.id == Presets.DEFAULT_ID }

    fun select(id: String) {
        selectedId = id
        prefs.edit().putString(KEY_SELECTED, id).apply()
    }

    fun saveProfiles() {
        val arr = JSONArray()
        customs.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun newId(): String = "c_" + UUID.randomUUID().toString().take(8)

    private companion object {
        const val KEY_PROFILES = "profiles"
        const val KEY_SELECTED = "selected"
        const val KEY_ORIGINAL = "save_original"
    }
}
