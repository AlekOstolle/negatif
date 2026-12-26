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

    private val FRAME = Regex("_(\\d{3,})\\.jpg$", RegexOption.IGNORE_CASE)
    private val NEGATIVE = Regex("_(\\d{3,})_negatif\\.jpg$", RegexOption.IGNORE_CASE)

    private fun collection(): Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private fun withSlash(path: String) = path.trimEnd('/') + "/"

    /**
     * Fichiers de l'appli dans un dossier (ex. "Pictures/Negatif/Série 1"), triés par nom.
     * Sans permission de lecture, Android ne montre que les fichiers créés par l'appli elle-même.
     */
    fun list(context: Context, relativePath: String): List<Item> {
        val out = mutableListOf<Item>()
        val projection = arrayOf(BaseColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME)
        context.contentResolver.query(
            collection(),
            projection,
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(withSlash(relativePath)),
            "${MediaStore.MediaColumns.DISPLAY_NAME} ASC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(BaseColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (c.moveToNext()) {
                val name = c.getString(nameCol) ?: continue
                out += classify(ContentUris.withAppendedId(collection(), c.getLong(idCol)), name)
            }
        }
        return out
    }

    private fun classify(uri: Uri, name: String): Item {
        if (name.endsWith("_pochette.jpg", ignoreCase = true)) return Item(uri, name, Kind.COVER, 0)
        if (name.endsWith("_planche.jpg", ignoreCase = true)) return Item(uri, name, Kind.SHEET, 0)
        NEGATIVE.find(name)?.let { return Item(uri, name, Kind.NEGATIVE, it.groupValues[1].toInt()) }
        FRAME.find(name)?.let { return Item(uri, name, Kind.FRAME, it.groupValues[1].toInt()) }
        return Item(uri, name, Kind.OTHER, 0)
    }

    /** Fichier de l'appli portant ce nom dans ce dossier, s'il existe. */
    fun find(context: Context, relativePath: String, name: String): Uri? {
        context.contentResolver.query(
            collection(),
            arrayOf(BaseColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(withSlash(relativePath), name),
            null,
        )?.use { c ->
            if (c.moveToFirst()) return ContentUris.withAppendedId(collection(), c.getLong(0))
        }
        return null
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
        val uri = resolver.insert(collection(), values) ?: throw IOException("MediaStore a refusé le fichier")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Impossible d'écrire $name")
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
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Impossible de réécrire la photo")
        stream.use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    /**
     * Décode une image (orientation EXIF appliquée), réduite si besoin :
     * maxSide = plus grand côté visé, maxPixels = nombre de pixels maximal.
     */
    /** Dimensions d'une image sans la décoder (null si illisible). */
    fun size(context: Context, uri: Uri): Pair<Int, Int>? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }.getOrNull()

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
