package fr.al.negatif

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Une série (planche) = un dossier à part dans Images/Negatif. */
class Series(
    val id: String,
    var name: String,
    val folder: String,
    var count: Int = 0,
    var hasCover: Boolean = false,
    var profileId: String? = null,
    /** Rotation (0, 90, 180, 270) et miroir appliqués aux prochaines vues. */
    var rotation: Int = 0,
    var mirror: Boolean = false,
    /** Histogramme R, V, B cumulé des négatifs de la série (3 x 256), pour caler les couleurs. */
    var rollHist: IntArray? = null,
    var rollFrames: Int = 0,
    /** Profil créé par « Caler les couleurs sur la pellicule ». */
    var rollProfileId: String? = null,
    /** Exposition bloquée pour cette série (null = automatique). */
    var exposure: ExposureLock? = null,
    /** Retouches par numéro de vue (cadre, redressement, profil), appliquées aux négatifs. */
    val edits: MutableMap<Int, FrameEdit> = mutableMapOf(),
) {
    val relativePath: String get() = "${Environment.DIRECTORY_PICTURES}/Negatif/$folder"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("folder", folder)
        put("count", count)
        put("hasCover", hasCover)
        put("profileId", profileId ?: "")
        put("rotation", rotation)
        put("mirror", mirror)
        put("rollFrames", rollFrames)
        put("rollProfileId", rollProfileId ?: "")
        rollHist?.let { h -> put("rollHist", JSONArray().also { a -> h.forEach { a.put(it) } }) }
        exposure?.let { put("exposure", it.toJson()) }
        if (edits.isNotEmpty()) {
            put("edits", JSONObject().also { o -> edits.forEach { (k, v) -> o.put(k.toString(), v.toJson()) } })
        }
    }

    companion object {
        fun fromJson(o: JSONObject) = Series(
            id = o.getString("id"),
            name = o.optString("name", "Série"),
            folder = o.optString("folder", o.optString("name", "Serie")),
            count = o.optInt("count", 0),
            hasCover = o.optBoolean("hasCover", false),
            profileId = o.optString("profileId", "").ifEmpty { null },
            rotation = o.optInt("rotation", 0),
            mirror = o.optBoolean("mirror", false),
            rollHist = o.optJSONArray("rollHist")?.let { a ->
                if (a.length() == 768) IntArray(768) { a.optInt(it, 0) } else null
            },
            rollFrames = o.optInt("rollFrames", 0),
            rollProfileId = o.optString("rollProfileId", "").ifEmpty { null },
            exposure = ExposureLock.fromJson(o.optJSONObject("exposure")),
            edits = readEdits(o.optJSONObject("edits")),
        )

        private fun readEdits(o: JSONObject?): MutableMap<Int, FrameEdit> {
            val out = mutableMapOf<Int, FrameEdit>()
            if (o == null) return out
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val index = k.toIntOrNull() ?: continue
                o.optJSONObject(k)?.let { FrameEdit.fromJson(it) }?.let { out[index] = it }
            }
            return out
        }
    }
}

class SeriesStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("negatif", Context.MODE_PRIVATE)

    val all: MutableList<Series> = mutableListOf()

    var currentId: String? = prefs.getString(K_CURRENT, null)
        private set

    init {
        prefs.getString(K_SERIES, null)?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) all += Series.fromJson(arr.getJSONObject(i))
            }
        }
        if (current() == null) currentId = null
    }

    fun current(): Series? = all.firstOrNull { it.id == currentId }

    fun select(id: String?) {
        currentId = id
        prefs.edit().putString(K_CURRENT, id).apply()
    }

    fun create(rawName: String): Series {
        val name = clean(rawName).ifEmpty { suggestName() }
        var folder = name
        var k = 2
        while (all.any { it.folder.equals(folder, ignoreCase = true) }) folder = "$name ${k++}"
        val s = Series("s_" + UUID.randomUUID().toString().take(8), name, folder)
        all += s
        save()
        return s
    }

    /** Retire la série de la liste (les photos restent dans la galerie). */
    fun remove(s: Series) {
        all.remove(s)
        if (currentId == s.id) select(null)
        save()
    }

    fun save() {
        val arr = JSONArray()
        all.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(K_SERIES, arr.toString()).apply()
    }

    fun suggestName(): String = context.getString(R.string.series_default_name, all.size + 1)

    companion object {
        private const val K_SERIES = "series"
        private const val K_CURRENT = "series_current"

        /** Nom utilisable comme dossier : lettres, chiffres, espaces, - et _. */
        fun clean(raw: String): String = raw
            .map { if (it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') it else ' ' }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(50)
    }
}
