package fr.al.negatif

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Éditeur de cadre : affiche une image redressée de [angle] degrés, avec le cadre [crop]
 * (fractions de l'image) qu'on règle en faisant glisser ses coins, ses bords ou son centre.
 */
class CropEditView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density

    var bitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    var angle = 0f
        set(value) {
            field = value
            invalidate()
        }

    var crop: FloatArray = CropMath.FULL.copyOf()
        set(value) {
            field = value
            invalidate()
        }

    /** Profil appliqué à l'aperçu (null = image telle quelle). */
    var filter: ColorFilter? = null
        set(value) {
            field = value
            imagePaint.colorFilter = value
            invalidate()
        }

    /** Grille fine pour aligner l'image pendant le redressement. */
    var showGrid = false
        set(value) {
            field = value
            invalidate()
        }

    /** Appelé quand l'utilisateur a fini de déplacer le cadre. */
    var onEdit: (() -> Unit)? = null

    private val frame = RectF()
    private val pad = 20f * density
    private val touchTol = 28f * density
    private var grab = 0
    private var start = crop
    private var downX = 0f
    private var downY = 0f

    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val blackPaint = Paint().apply { color = 0xFF000000.toInt() }
    private val dimPaint = Paint().apply { color = 0xB0000000.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFFFFFFFF.toInt()
    }
    private val gridPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0x66FFFFFF
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.SQUARE
        color = 0xFFFFB74D.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = bitmap ?: return
        if (b.isRecycled) return
        val s = min((width - 2 * pad) / b.width, (height - 2 * pad) / b.height)
        if (s <= 0f) return
        val fw = b.width * s
        val fh = b.height * s
        frame.set((width - fw) / 2f, (height - fh) / 2f, (width + fw) / 2f, (height + fh) / 2f)

        // Image redressée, limitée au cadre de la photo (comme le rendu final)
        canvas.drawRect(frame, blackPaint)
        canvas.save()
        canvas.clipRect(frame)
        canvas.translate(frame.left, frame.top)
        canvas.scale(s, s)
        canvas.rotate(angle, b.width / 2f, b.height / 2f)
        canvas.drawBitmap(b, 0f, 0f, imagePaint)
        canvas.restore()

        val l = frame.left + crop[0] * fw
        val t = frame.top + crop[1] * fh
        val r = frame.left + crop[2] * fw
        val bt = frame.top + crop[3] * fh

        // Hors cadre assombri
        canvas.drawRect(frame.left, frame.top, frame.right, t, dimPaint)
        canvas.drawRect(frame.left, bt, frame.right, frame.bottom, dimPaint)
        canvas.drawRect(frame.left, t, l, bt, dimPaint)
        canvas.drawRect(r, t, frame.right, bt, dimPaint)

        if (showGrid) {
            for (i in 1 until 8) {
                val x = frame.left + fw * i / 8f
                val y = frame.top + fh * i / 8f
                canvas.drawLine(x, frame.top, x, frame.bottom, gridPaint)
                canvas.drawLine(frame.left, y, frame.right, y, gridPaint)
            }
        } else if (grab != 0) {
            for (i in 1..2) {
                val x = l + (r - l) * i / 3f
                val y = t + (bt - t) * i / 3f
                canvas.drawLine(x, t, x, bt, gridPaint)
                canvas.drawLine(l, y, r, y, gridPaint)
            }
        }
        canvas.drawRect(l, t, r, bt, borderPaint)

        // Poignées en L aux coins
        val k = min(18f * density, min(r - l, bt - t) / 3f)
        canvas.drawLine(l, t, l + k, t, handlePaint)
        canvas.drawLine(l, t, l, t + k, handlePaint)
        canvas.drawLine(r, t, r - k, t, handlePaint)
        canvas.drawLine(r, t, r, t + k, handlePaint)
        canvas.drawLine(l, bt, l + k, bt, handlePaint)
        canvas.drawLine(l, bt, l, bt - k, handlePaint)
        canvas.drawLine(r, bt, r - k, bt, handlePaint)
        canvas.drawLine(r, bt, r, bt - k, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || bitmap == null || frame.width() <= 0f || frame.height() <= 0f) return false
        val x = (event.x - frame.left) / frame.width()
        val y = (event.y - frame.top) / frame.height()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                grab = CropMath.hit(crop, x, y, touchTol / frame.width(), touchTol / frame.height())
                if (grab == 0) return false
                start = crop.copyOf()
                downX = x
                downY = y
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (grab != 0) {
                crop = CropMath.drag(start, grab, x - downX, y - downY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (grab != 0) {
                grab = 0
                invalidate()
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                onEdit?.invoke()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
