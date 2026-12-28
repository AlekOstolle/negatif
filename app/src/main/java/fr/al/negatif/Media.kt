package fr.al.negatif

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.provider.BaseColumns
import android.provider.MediaStore
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Lecture et écriture des photos de l'appli dans la galerie (MediaStore). */
object Media {

    /** Qualité JPEG des fichiers écrits (réglage), lue par les threads de fond. */
    @Volatile
    var quality = 95

    enum class Kind { FRAME, NEGATIVE, COVER, SHEET, OTHER }

    /** Un fichier d'une série ; index = numéro de vue (0 pour la pochette et la planche). */
    class Item(val uri: Uri, val name: String, val kind: Kind, val index: Int)

    /** Plafond de taille pour décoder une image en entier (évite de saturer la mémoire). */
    const val MAX_PIXELS = 26_000_000L

    // Si un fichier du même nom existe déjà dans le dossier (par exemple laissé par une ancienne
    // installation de l'appli), Android enregistre la nouvelle photo sous « nom (1).jpg » : ces
    // variantes sont reconnues comme les autres.
    private const val COPY = "(?: \\(\\d+\\))?"
    private val FRAME = Regex("_(\\d{3,})$COPY\\.jpg$", RegexOption.IGNORE_CASE)
    private val NEGATIVE = Regex("_(\\d{3,})_negatif$COPY\\.jpg$", RegexOption.IGNORE_CASE)
    private val COVER = Regex("_pochette$COPY\\.jpg$", RegexOption.IGNORE_CASE)
    private val SHEET = Regex("_planche$COPY\\.jpg$", RegexOption.IGNORE_CASE)

    private fun collection(): Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private fun withSlash(path: String) = path.trimEnd('/') + "/"

    /** Fichiers de l'appli dans un dossier : identifiant MediaStore et nom, sans tri. */
    private fun rows(context: Context, relativePath: String): List<Pair<Long, String>> {
        val out = mutableListOf<Pair<Long, String>>()
        context.contentResolver.query(
            collection(),
            arrayOf(BaseColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(withSlash(relativePath)),
            null,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(BaseColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (c.moveToNext()) {
                val name = c.getString(nameCol) ?: continue
                out += c.getLong(idCol) to name
            }
        }
        return out
    }

    /**
     * Fichiers de l'appli dans un dossier (ex. "Pictures/Negatif/Série 1"), triés par nom.
     * Sans permission de lecture, Android ne montre que les fichiers créés par l'appli elle-même.
     * Pour une même vue présente deux fois (« _003.jpg » et « _003 (1).jpg »), seul le fichier le
     * plus récent est gardé.
     */
    fun list(context: Context, relativePath: String): List<Item> {
        val newest = LinkedHashMap<String, Pair<Long, Item>>()
        for ((id, name) in rows(context, relativePath)) {
            val item = classify(ContentUris.withAppendedId(collection(), id), name)
            val key = if (item.kind == Kind.OTHER) "o:$name" else "${item.kind}:${item.index}"
            val old = newest[key]
            if (old == null || id > old.first) newest[key] = id to item
        }
        return newest.values.map { it.second }.sortedBy { it.name.lowercase() }
    }

    private fun classify(uri: Uri, name: String): Item {
        val (kind, index) = kindOf(name)
        return Item(uri, name, kind, index)
    }

    /** Sorte de fichier d'après son nom, et numéro de vue (0 pour la pochette, la planche et le reste). */
    fun kindOf(name: String): Pair<Kind, Int> {
        if (COVER.containsMatchIn(name)) return Kind.COVER to 0
        if (SHEET.containsMatchIn(name)) return Kind.SHEET to 0
        NEGATIVE.find(name)?.let { return Kind.NEGATIVE to (it.groupValues[1].toIntOrNull() ?: 0) }
        FRAME.find(name)?.let { return Kind.FRAME to (it.groupValues[1].toIntOrNull() ?: 0) }
        return Kind.OTHER to 0
    }

    /** [candidate] est le fichier [name] lui-même, ou la copie « nom (1).jpg » qu'Android en a faite. */
    fun isNameOrCopy(name: String, candidate: String): Boolean {
        if (candidate.equals(name, ignoreCase = true)) return true
        val dot = name.lastIndexOf('.')
        val stem = if (dot < 0) name else name.substring(0, dot)
        val ext = if (dot < 0) "" else name.substring(dot)
        return Regex(Regex.escape(stem) + " \\(\\d+\\)" + Regex.escape(ext), RegexOption.IGNORE_CASE).matches(candidate)
    }

    /** Le dossier contient-il déjà des fichiers de l'appli ? */
    fun hasFiles(context: Context, relativePath: String): Boolean =
        runCatching { rows(context, relativePath).isNotEmpty() }.getOrDefault(false)

    /** Fichier de l'appli portant ce nom dans ce dossier (ou sa variante « nom (1) »), le plus récent. */
    fun find(context: Context, relativePath: String, name: String): Uri? {
        val id = rows(context, relativePath)
            .filter { (_, n) -> isNameOrCopy(name, n) }
            .maxOfOrNull { it.first } ?: return null
        return ContentUris.withAppendedId(collection(), id)
    }

    /** Enregistre un JPEG ; replace = écrase le fichier du même nom s'il existe (reprise d'une vue). */
    fun save(context: Context, bitmap: Bitmap, name: String, relativePath: String, replace: Boolean = false): Uri {
        if (replace) {
            find(context, relativePath, name)?.let { existing ->
                overwrite(context, existing, bitmap)
                return existing
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection(), values) ?: throw IOException(context.getString(R.string.err_store_refused))
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException(context.getString(R.string.err_write, name))
            stream.use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /** Réécrit un fichier existant de l'appli. */
    fun overwrite(context: Context, uri: Uri, bitmap: Bitmap) {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException(context.getString(R.string.err_rewrite))
        stream.use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    /** Dimensions d'une image sans la décoder (null si illisible). */
    fun size(context: Context, uri: Uri): Pair<Int, Int>? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }.getOrNull()

    /**
     * Décode une image (orientation EXIF appliquée), réduite si besoin :
     * maxSide = plus grand côté visé, maxPixels = nombre de pixels maximal.
     */
    fun decode(context: Context, uri: Uri, maxSide: Int = 0, maxPixels: Long = MAX_PIXELS): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // indispensable pour dessiner dedans
            val w = info.size.width
            val h = info.size.height
            var s = 1f
            if (maxSide > 0) s = min(s, maxSide.toFloat() / max(w, h))
            if (maxPixels > 0) s = min(s, sqrt(maxPixels.toDouble() / (w.toLong() * h)).toFloat())
            if (s < 1f) decoder.setTargetSize(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
        }
    }

    /** Copie tournée de 90° dans le sens horaire (l'original est libéré). */
    fun rotate90(bitmap: Bitmap): Bitmap {
        val m = Matrix().apply { postRotate(90f) }
        val r = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        if (r !== bitmap) bitmap.recycle()
        return r
    }

    /** Tourne de 90° une photo déjà enregistrée. */
    fun rotateFile(context: Context, uri: Uri) {
        val rotated = rotate90(decode(context, uri))
        try {
            overwrite(context, uri, rotated)
        } finally {
            rotated.recycle()
        }
    }

    /** Version réduite (plus grand côté = maxSide), sans toucher à l'original. */
    fun scaled(bitmap: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / max(bitmap.width, bitmap.height)
        if (s >= 1f) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        return Bitmap.createScaledBitmap(
            bitmap,
            max(1, (bitmap.width * s).roundToInt()),
            max(1, (bitmap.height * s).roundToInt()),
            true,
        )
    }
}
