package fr.al.negatif

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Bague d'objectif (thème Reichenbach) : graduations gravées sur un cylindre, un repère numéroté
 * par profil, index doré fixe au centre. On la tourne du doigt pour changer de profil ;
 * elle tourne aussi quand on choisit un profil ailleurs.
 */
class LensRingView(context: Context, private val gold: Int, private val face: Typeface) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    /** Nombre de profils (un repère numéroté chacun). */
    var count = 1
        set(value) {
            field = value.coerceAtLeast(1)
            invalidate()
        }

    /** Profil choisi en tournant la bague (index dans la liste des profils). */
    var onPick: ((Int) -> Unit)? = null

    private var pos = 0f
    private var goal = 0f
    private var anim: ValueAnimator? = null
    private var downX = 0f
    private var downPos = 0f
    private var dragging = false
    private var lastDetent = 0
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    /** Angle entre deux profils sur la bague, et graduations intermédiaires. */
    private val stepRad = Math.toRadians(24.0).toFloat()
    private val minor = 5

    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        color = 0xFFFFFFFF.toInt()
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = face
    }
    private val index = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = gold
    }

    private fun radius() = width * 0.56f

    fun moveTo(i: Int, animate: Boolean) {
        val target = i.toFloat().coerceIn(0f, (count - 1).toFloat())
        if (animate && anim?.isRunning == true && goal == target) return
        anim?.cancel()
        goal = target
        lastDetent = i
        if (!animate || !isLaidOut) {
            pos = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(pos, target).apply {
            duration = 480L
            interpolator = OvershootInterpolator(1.6f)
            addUpdateListener {
                pos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = resolveSize(dp(36f).roundToInt(), heightMeasureSpec)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0) return
        val cx = width / 2f
        val r = radius()
        val top = dp(6f)
        val kFrom = floor((pos - 4f) * minor).toInt()
        val kTo = ceil((pos + 4f) * minor).toInt()
        for (k in kFrom..kTo) {
            val v = k / minor.toFloat()
            val theta = (v - pos) * stepRad
            if (abs(theta) > 1.45f) continue
            val a = cos(theta)
            val x = cx + r * sin(theta)
            val major = Math.floorMod(k, minor) == 0
            val inside = v >= -0.01f && v <= count - 1 + 0.01f
            val fade = a.pow(1.6f) * if (inside) 1f else 0.45f
            tick.strokeWidth = dp(2f) * (0.55f + 0.45f * a)
            tick.alpha = ((if (major) 220 else 110) * fade).toInt().coerceIn(0, 255)
            val len = if (major) dp(11f) else dp(6f)
            canvas.drawLine(x, top, x, top + len, tick)
            if (major && inside) {
                label.textSize = dp(11f) * (0.75f + 0.25f * a)
                label.alpha = (200 * fade).toInt().coerceIn(0, 255)
                canvas.drawText((v.roundToInt() + 1).toString(), x, top + dp(25f), label)
            }
        }
        // Index doré fixe
        canvas.drawRect(cx - dp(1.5f), 0f, cx + dp(1.5f), top + dp(13f), index)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anim?.cancel()
                downX = event.x
                downPos = pos
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                if (!dragging && abs(dx) > slop) dragging = true
                if (dragging) {
                    pos = (downPos - dx / (radius() * stepRad)).coerceIn(-0.4f, count - 1 + 0.4f)
                    val d = pos.roundToInt().coerceIn(0, count - 1)
                    if (d != lastDetent) {
                        lastDetent = d
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val target = if (dragging) {
                    pos.roundToInt()
                } else {
                    // Toucher un repère : on y va directement.
                    val s = ((event.x - width / 2f) / radius()).coerceIn(-1f, 1f)
                    (pos + asin(s) / stepRad).roundToInt()
                }.coerceIn(0, count - 1)
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                moveTo(target, animate = true)
                onPick?.invoke(target)
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
