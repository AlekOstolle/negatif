package fr.al.negatif

import android.content.Context
import org.json.JSONArray
import java.util.UUID

/** Profils fixes + profils perso (sauvegardés) et profil actif. */
class ProfileStore(context: Context) {

    private val prefs = context.getSharedPreferences("negatif", Context.MODE_PRIVATE)

    val presets: List<Profile> = Presets.all(context)
    val customs: MutableList<Profile> = mutableListOf()

    var selectedId: String = prefs.getString(KEY_SELECTED, null) ?: Presets.DEFAULT_ID
        private set

    init {
        val raw = prefs.getString(KEY_PROFILES, null)
        val starters = Presets.starters(context) { newId() }
        if (raw == null) {
            // Premier lancement : un profil par type de négatif (C-41, ECN-2, N&B).
            customs += starters
            saveProfiles()
        } else {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) customs += Profile.fromJson(arr.getJSONObject(i))
            }
            // Anciennes versions : « Perso 1 à 3 » jamais calibrés deviennent les profils typés (même id).
            var changed = false
            customs.forEachIndexed { i, p ->
                if (i < starters.size && OLD_NAME.matches(p.name) && p.isUntouched()) {
                    p.name = starters[i].name
                    p.setFrom(starters[i])
                    p.origin = i
                    changed = true
                }
            }
            // Ordre de la rangée : C-41, ECN-2, N&B, puis les profils custom dans leur ordre de création.
            val sorted = customs.sortedBy { Presets.rowRank(it) }
            if (sorted != customs) {
                customs.clear()
                customs += sorted
                changed = true
            }
            if (changed) saveProfiles()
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

    companion object {
        private val OLD_NAME = Regex("Perso [1-3]")
        private const val KEY_PROFILES = "profiles"
        private const val KEY_SELECTED = "selected"
    }
}
