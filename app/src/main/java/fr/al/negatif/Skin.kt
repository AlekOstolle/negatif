package fr.al.negatif

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Directions artistiques proposées dans les réglages (à l'essai). */
enum class Look(val title: String, val hint: String) {
    CLASSIC("Actuelle", "Aucun changement"),
    CINEMA("Reichenbach", "Noir et or, Castoro et Inter, boutons qui se remplissent par le bas, bague d'objectif"),
    PORTFOLIO("Portfolio", "Bande de cellules, mono en capitales, titres en gras et italique, pavés rouges"),
    JUICE("Juice", "Simple et franc : gros boutons à enfoncer, animations, vibrations et petits sons"),
}

/** Polices embarquées (assets/fonts), chargées une fois. */
object Fonts {
    private val cache = HashMap<String, Typeface>()

    fun get(ctx: Context, file: String, axes: String? = null): Typeface = cache.getOrPut("$file|$axes") {
        runCatching {
            val b = Typeface.Builder(ctx.assets, "fonts/$file")
            if (axes != null) b.setFontVariationSettings(axes)
            b.build()
        }.getOrNull() ?: Typeface.DEFAULT
    }
}

/**
 * Habillage de l'appli selon la direction artistique choisie. En [Look.CLASSIC], aucune fonction
 * ne touche à rien : l'appli reste exactement comme avant.
 */
class Skin(private val ctx: Context, val look: Look) {

    enum class Kind { NORMAL, PRIMARY, DANGER }

    enum class Sound(val file: String) { TAP("tap.wav"), POP("pop.wav"), LOCK("lock.wav"), SWISH("swish.wav") }

    val classic = look == Look.CLASSIC
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Float) = (v * density).roundToInt()

    // ------------------------------------------------------------ palette

    private class Palette(
        val bg: Int, val panel: Int, val surface: Int, val lip: Int,
        val text: Int, val muted: Int, val accent: Int, val accentDark: Int, val onAccent: Int,
        val line: Int, val danger: Int, val dangerDark: Int,
    )

    private val p = when (look) {
        Look.CINEMA -> Palette(
            bg = 0xFF000000.toInt(), panel = 0xFF0B0B0B.toInt(), surface = 0x1FFFFFFF, lip = 0,
            text = 0xFFFFFFFF.toInt(), muted = 0x8CFFFFFF.toInt(), accent = 0xFFE1A25B.toInt(),
            accentDark = 0xFFB98242.toInt(), onAccent = 0xFF000000.toInt(),
            line = 0x33FFFFFF, danger = 0xFFE57373.toInt(), dangerDark = 0xFFE57373.toInt(),
        )
        Look.PORTFOLIO -> Palette(
            bg = 0xFF150B0B.toInt(), panel = 0xFF1C1010.toInt(), surface = 0xFF241414.toInt(), lip = 0,
            text = 0xFFF3EDE6.toInt(), muted = 0x80F3EDE6.toInt(), accent = 0xFFF23D3D.toInt(),
            accentDark = 0xFFC42E2E.toInt(), onAccent = 0xFFFFFFFF.toInt(),
            line = 0x2BFFBEAA, danger = 0xFFF23D3D.toInt(), dangerDark = 0xFFC42E2E.toInt(),
        )
        Look.JUICE -> Palette(
            bg = 0xFF0E0E12.toInt(), panel = 0xFF17171D.toInt(), surface = 0xFF2A2A33.toInt(), lip = 0xFF111116.toInt(),
            text = 0xFFFFFFFF.toInt(), muted = 0x99FFFFFF.toInt(), accent = 0xFFFFD84D.toInt(),
            accentDark = 0xFFC79F1A.toInt(), onAccent = 0xFF141418.toInt(),
            line = 0x22FFFFFF, danger = 0xFFFF5C5C.toInt(), dangerDark = 0xFFA83434.toInt(),
        )
        Look.CLASSIC -> Palette(
            bg = 0xFF000000.toInt(), panel = 0xFF111111.toInt(), surface = 0x26FFFFFF, lip = 0,
            text = 0xFFFFFFFF.toInt(), muted = 0x99FFFFFF.toInt(), accent = 0xFFFFB74D.toInt(),
            accentDark = 0xFFE0A040.toInt(), onAccent = 0xFF000000.toInt(),
            line = 0x33FFFFFF, danger = 0xFFFF8A80.toInt(), dangerDark = 0xFFFF8A80.toInt(),
        )
    }

    val bg get() = p.bg
    val panel get() = p.panel
    val accent get() = p.accent
    val text get() = p.text

    /** Couleur du cadre de recadrage sur l'aperçu. */
    val overlayColor: Int get() = if (classic) 0xFF00E5FF.toInt() else p.accent

    // ------------------------------------------------------------ polices

    private val titleFace: Typeface by lazy {
        when (look) {
            Look.CINEMA -> Fonts.get(ctx, "Castoro.ttf", "'wght' 400")
            Look.PORTFOLIO -> Fonts.get(ctx, "PlusJakartaSans.ttf", "'wght' 800")
            Look.JUICE -> Fonts.get(ctx, "Archivo.ttf", "'wght' 800, 'wdth' 112")
            Look.CLASSIC -> Typeface.DEFAULT_BOLD
        }
    }
    private val italicFace: Typeface by lazy { Fonts.get(ctx, "InstrumentSerif-Italic.ttf") }
    private val bodyFace: Typeface by lazy {
        when (look) {
            Look.CINEMA -> Fonts.get(ctx, "Inter.ttf", "'wght' 400, 'opsz' 14")
            Look.PORTFOLIO -> Fonts.get(ctx, "PlusJakartaSans.ttf", "'wght' 450")
            Look.JUICE -> Fonts.get(ctx, "Archivo.ttf", "'wght' 450, 'wdth' 100")
            Look.CLASSIC -> Typeface.DEFAULT
        }
    }
    private val labelFace: Typeface by lazy {
        when (look) {
            Look.CINEMA -> Fonts.get(ctx, "Inter.ttf", "'wght' 500, 'opsz' 14")
            Look.PORTFOLIO -> Fonts.get(ctx, "JetBrainsMono.ttf", "'wght' 500")
            Look.JUICE -> Fonts.get(ctx, "Archivo.ttf", "'wght' 700, 'wdth' 106")
            Look.CLASSIC -> Typeface.DEFAULT
        }
    }
    private val chipFace: Typeface by lazy {
        when (look) {
            Look.CINEMA -> Fonts.get(ctx, "Castoro.ttf", "'wght' 400")
            Look.PORTFOLIO -> Fonts.get(ctx, "JetBrainsMono.ttf", "'wght' 600")
            Look.JUICE -> Fonts.get(ctx, "Archivo.ttf", "'wght' 750, 'wdth' 106")
            Look.CLASSIC -> Typeface.DEFAULT
        }
    }

    /** Police des chiffres de la bague d'objectif. */
    val ringFace: Typeface get() = bodyFace

    private fun label(v: TextView, size: Float) {
        v.typeface = labelFace
        when (look) {
            Look.PORTFOLIO -> {
                v.textSize = size - 2f
                v.isAllCaps = true
                v.letterSpacing = 0.08f
            }
            Look.CINEMA -> {
                v.textSize = size
                v.letterSpacing = 0.01f
            }
            else -> v.textSize = size + 1f
        }
    }

    // ------------------------------------------------------------ couleurs de texte

    private fun states(normal: Int, pressed: Int, chosen: Int, disabled: Int = (normal and 0x00FFFFFF) or 0x66000000): ColorStateList =
        ColorStateList(
            arrayOf(
                intArrayOf(-android.R.attr.state_enabled),
                intArrayOf(android.R.attr.state_selected),
                intArrayOf(android.R.attr.state_activated),
                intArrayOf(android.R.attr.state_pressed),
                intArrayOf(),
            ),
            intArrayOf(disabled, chosen, chosen, pressed, normal),
        )

    // ------------------------------------------------------------ boutons et pastilles

    private val lipPx get() = dp(4f)

    /** Bouton d'action (fond plein, jamais encadré). */
    fun button(v: TextView, kind: Kind = Kind.NORMAL, rightLine: Boolean = false) {
        if (classic) return
        label(v, 13.5f)
        when (look) {
            Look.CINEMA -> {
                when (kind) {
                    Kind.PRIMARY -> {
                        v.background = FillDrawable(p.accent, 0xFFFFFFFF.toInt(), p.accent)
                        v.setTextColor(states(p.onAccent, p.onAccent, p.onAccent))
                    }
                    Kind.DANGER -> {
                        v.background = FillDrawable(p.surface, p.danger, p.accent)
                        v.setTextColor(states(p.danger, 0xFF000000.toInt(), 0xFF000000.toInt()))
                    }
                    Kind.NORMAL -> {
                        v.background = FillDrawable(p.surface, 0xFFFFFFFF.toInt(), p.accent)
                        v.setTextColor(states(p.text, 0xFF000000.toInt(), 0xFF000000.toInt()))
                    }
                }
            }
            Look.PORTFOLIO -> {
                when (kind) {
                    Kind.PRIMARY -> {
                        v.background = PadDrawable(p.accent, p.accentDark, dp(6f))
                        v.setTextColor(states(p.onAccent, p.onAccent, p.onAccent))
                    }
                    Kind.DANGER -> {
                        v.background = CellDrawable(p.surface, p.text, p.accent, dp(5f), dp(4f), p.line, rightLine, 1f)
                        v.setTextColor(states(p.accent, p.bg, p.onAccent))
                    }
                    Kind.NORMAL -> {
                        v.background = CellDrawable(p.surface, p.text, p.accent, dp(5f), dp(4f), p.line, rightLine, 1f)
                        v.setTextColor(states(p.text, p.bg, p.onAccent))
                    }
                }
            }
            Look.JUICE -> {
                when (kind) {
                    Kind.PRIMARY -> {
                        v.background = LipDrawable(p.accent, p.accentDark, p.accent, p.accentDark, dp(14f), lipPx)
                        v.setTextColor(states(p.onAccent, p.onAccent, p.onAccent))
                    }
                    Kind.DANGER -> {
                        v.background = LipDrawable(p.danger, p.dangerDark, p.accent, p.accentDark, dp(14f), lipPx)
                        v.setTextColor(states(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), p.onAccent))
                    }
                    Kind.NORMAL -> {
                        v.background = LipDrawable(p.surface, p.lip, p.accent, p.accentDark, dp(14f), lipPx)
                        v.setTextColor(states(p.text, p.text, p.onAccent))
                    }
                }
                addLip(v)
                juicy(v, lipPx)
            }
            Look.CLASSIC -> Unit
        }
    }

    /** Profil en bas de l'écran. */
    fun chip(v: TextView) {
        if (classic) return
        v.typeface = chipFace
        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
        when (look) {
            Look.CINEMA -> {
                v.textSize = 15f
                v.background = FillDrawable(0x14FFFFFF, 0xFFFFFFFF.toInt(), p.accent)
                v.setTextColor(states(p.text, 0xFF000000.toInt(), 0xFF000000.toInt()))
                v.setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(10f))
                lp?.marginEnd = dpi(6f)
            }
            Look.PORTFOLIO -> {
                v.textSize = 11.5f
                v.isAllCaps = true
                v.letterSpacing = 0.08f
                v.background = CellDrawable(p.surface, p.text, p.accent, dp(5f), dp(4f), p.line, true, 1f)
                v.setTextColor(states(p.text, p.bg, p.onAccent))
                v.setPadding(dpi(18f), dpi(14f), dpi(18f), dpi(14f))
                lp?.marginEnd = 0
            }
            Look.JUICE -> {
                v.textSize = 15f
                v.background = LipDrawable(p.surface, p.lip, p.accent, p.accentDark, dp(22f), lipPx)
                v.setTextColor(states(p.text, p.text, p.onAccent))
                v.setPadding(dpi(18f), dpi(10f), dpi(18f), dpi(10f))
                addLip(v)
                lp?.marginEnd = dpi(8f)
                juicy(v, lipPx)
            }
            Look.CLASSIC -> Unit
        }
        if (lp != null) v.layoutParams = lp
    }

    /** Ligne de liste à choisir (séries). */
    fun row(v: TextView) {
        if (classic) return
        when (look) {
            Look.CINEMA -> {
                v.typeface = titleFace
                v.textSize = 16f
                v.background = FillDrawable(0x14FFFFFF, 0xFFFFFFFF.toInt(), p.accent)
                v.setTextColor(states(p.text, 0xFF000000.toInt(), 0xFF000000.toInt()))
            }
            Look.PORTFOLIO -> {
                v.typeface = Fonts.get(ctx, "PlusJakartaSans.ttf", "'wght' 600")
                v.textSize = 14.5f
                v.background = CellDrawable(p.surface, p.text, p.accent, dp(5f), dp(4f), p.line, false, 1f)
                v.setTextColor(states(p.text, p.bg, p.onAccent))
            }
            Look.JUICE -> {
                v.typeface = labelFace
                v.textSize = 15f
                v.background = LipDrawable(p.surface, p.lip, p.accent, p.accentDark, dp(14f), lipPx)
                v.setTextColor(states(p.text, p.text, p.onAccent))
                addLip(v)
                juicy(v, lipPx)
            }
            Look.CLASSIC -> Unit
        }
    }

    private fun addLip(v: View) {
        v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, v.paddingBottom + lipPx.roundToInt())
    }

    /** Bande de cellules (Portfolio) : barre du haut, séparateurs d'1 px, sans marges. */
    fun band(container: LinearLayout, cells: List<TextView>) {
        if (look != Look.PORTFOLIO) return
        container.setPadding(0, 0, 0, 0)
        val line = GradientDrawable().apply { setColor(p.line) }
        container.background = LayerDrawable(arrayOf<Drawable>(ColorDrawable(p.panel), line)).apply {
            setLayerInset(1, 0, 0, 0, 0)
            setLayerGravity(1, android.view.Gravity.BOTTOM)
            setLayerHeight(1, 1)
        }
        cells.forEachIndexed { i, c ->
            button(c, rightLine = i < cells.size - 1)
            (c.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                it.marginStart = 0
                c.layoutParams = it
            }
            c.setPadding(dpi(14f), dpi(14f), dpi(14f), dpi(14f))
        }
    }

    /** Bouton de la série en cours (Reichenbach : nom en Castoro, comme le titre du site). */
    fun seriesLabel(v: TextView) {
        if (look != Look.CINEMA) return
        v.typeface = titleFace
        v.textSize = 16f
    }

    /** Bouton rond (flèche de rotation). */
    fun round(v: TextView) {
        if (classic) return
        when (look) {
            Look.CINEMA -> {
                v.background = FillDrawable(0xD9000000.toInt(), p.accent, p.accent)
                v.setTextColor(states(p.accent, 0xFF000000.toInt(), 0xFF000000.toInt()))
            }
            Look.PORTFOLIO -> {
                v.background = PadDrawable(p.accent, p.accentDark, dp(6f))
                v.setTextColor(p.onAccent)
            }
            Look.JUICE -> {
                v.background = LipDrawable(p.accent, p.accentDark, p.accent, p.accentDark, dp(28f), lipPx)
                v.setTextColor(p.onAccent)
                addLip(v)
                juicy(v, lipPx)
            }
            Look.CLASSIC -> Unit
        }
    }

    fun shutter(): Drawable? = if (classic) null else ShutterDrawable(look, p.accent, p.accentDark, p.text, density)

    /** Petite étiquette posée sur l'aperçu (zoom, bandeau). */
    fun pill(v: View) {
        if (classic) return
        v.background = GradientDrawable().apply {
            setColor(if (look == Look.PORTFOLIO) p.panel else 0xE6000000.toInt())
            cornerRadius = if (look == Look.JUICE) dp(16f) else 0f
        }
    }

    fun thumb(v: ImageView) {
        if (classic) return
        v.background = GradientDrawable().apply {
            setColor(if (look == Look.PORTFOLIO) p.surface else 0xFF151515.toInt())
            cornerRadius = if (look == Look.JUICE) dp(14f) else 0f
        }
    }

    // ------------------------------------------------------------ textes

    /** Titre de section (Portfolio : premier mot en gras, la suite en serif italique). */
    fun title(v: TextView, text: CharSequence) {
        if (classic) return
        v.setTextColor(p.text)
        when (look) {
            Look.CINEMA -> {
                v.typeface = titleFace
                v.textSize = 19f
                v.text = text
            }
            Look.PORTFOLIO -> {
                v.typeface = titleFace
                v.textSize = 17f
                v.text = lockup(text.toString())
            }
            Look.JUICE -> {
                v.typeface = titleFace
                v.textSize = 17f
                v.text = text
            }
            Look.CLASSIC -> Unit
        }
    }

    /** Gras + serif italique, comme les titres du portfolio. */
    fun lockup(text: String): CharSequence {
        val sb = SpannableStringBuilder(text)
        val i = text.indexOf(' ')
        val end = if (i < 0) text.length else i
        sb.setSpan(TypefaceSpan(titleFace), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (i >= 0 && i + 1 < text.length) {
            sb.setSpan(TypefaceSpan(italicFace), i + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(1.2f), i + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    fun help(v: TextView) {
        if (classic) return
        v.typeface = bodyFace
        v.textSize = 12.5f
        v.setTextColor(p.muted)
        v.setLineSpacing(dp(2f), 1f)
    }

    /** Texte courant sur fond sombre (bandeau, légendes). */
    fun body(v: TextView) {
        if (classic) return
        v.typeface = bodyFace
        v.setTextColor(p.text)
    }

    /** Ligne d'état sous les profils. */
    fun status(v: TextView) {
        if (classic) return
        when (look) {
            Look.CINEMA -> {
                v.typeface = bodyFace
                v.textSize = 13f
                v.setTextColor(p.accent)
            }
            Look.PORTFOLIO -> {
                v.typeface = labelFace
                v.textSize = 11f
                v.isAllCaps = true
                v.letterSpacing = 0.06f
                v.setTextColor(0xB3F3EDE6.toInt())
            }
            Look.JUICE -> {
                v.typeface = labelFace
                v.textSize = 14f
                v.setTextColor(p.accent)
            }
            Look.CLASSIC -> Unit
        }
    }

    /** Légende forte (titre de la retouche, série en cours). */
    fun caption(v: TextView) {
        if (classic) return
        v.setTextColor(p.text)
        when (look) {
            Look.CINEMA -> {
                v.typeface = titleFace
                v.textSize = 17f
            }
            Look.PORTFOLIO -> label(v, 13.5f)
            Look.JUICE -> {
                v.typeface = titleFace
                v.textSize = 16f
            }
            Look.CLASSIC -> Unit
        }
    }

    fun sliderTitle(v: TextView) {
        if (classic) return
        v.typeface = if (look == Look.PORTFOLIO) labelFace else bodyFace
        if (look == Look.PORTFOLIO) {
            v.isAllCaps = true
            v.letterSpacing = 0.06f
            v.textSize = 11.5f
        }
        v.setTextColor(p.text)
    }

    fun slider(bar: SeekBar) {
        if (classic) return
        bar.thumbTintList = ColorStateList.valueOf(p.accent)
        bar.progressTintList = ColorStateList.valueOf(p.accent)
        bar.progressBackgroundTintList = ColorStateList.valueOf(if (look == Look.JUICE) 0x55FFFFFF else p.line)
    }

    private var lastTick = 0L

    /** Juice : petites vibrations pendant qu'on fait glisser un curseur. */
    fun sliderMoved(bar: SeekBar, progress: Int) {
        if (look != Look.JUICE) return
        val step = max(1, bar.max / 20)
        if (progress % step != 0) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastTick < 35) return
        lastTick = now
        bar.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    }

    fun compound(v: CompoundButton) {
        if (classic) return
        v.typeface = bodyFace
        v.setTextColor(p.text)
        val on = p.accent
        val off = 0xFF8A8A8A.toInt()
        if (v is SwitchCompat) {
            v.thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(on, 0xFFDDDDDD.toInt()),
            )
            v.trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf((on and 0x00FFFFFF) or 0x88000000.toInt(), 0x44FFFFFF),
            )
        } else {
            v.buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(on, off),
            )
        }
        if (look == Look.JUICE) {
            v.setOnTouchListener { view, e ->
                if (e.actionMasked == MotionEvent.ACTION_UP) haptic(view, HapticFeedbackConstants.CLOCK_TICK)
                false
            }
        }
    }

    fun edit(v: EditText) {
        if (classic) return
        v.typeface = bodyFace
        v.setTextColor(p.text)
        v.setHintTextColor(p.muted)
        v.backgroundTintList = ColorStateList.valueOf(p.accent)
    }

    // ------------------------------------------------------------ boîtes de dialogue

    private val dialogBg: Int get() = if (look == Look.PORTFOLIO) 0xFF1A0E0E.toInt() else p.panel

    /** À appeler juste après show(). */
    fun dialog(d: AlertDialog) {
        if (classic) return
        d.window?.setBackgroundDrawable(InsetDrawable(GradientDrawable().apply {
            setColor(dialogBg)
            cornerRadius = if (look == Look.JUICE) dp(24f) else 0f
        }, dpi(16f)))
        val titleId = ctx.resources.getIdentifier("alertTitle", "id", ctx.packageName)
        if (titleId != 0) {
            d.findViewById<TextView>(titleId)?.let { t ->
                t.setTextColor(p.text)
                t.typeface = titleFace
                when (look) {
                    Look.CINEMA -> {
                        t.textSize = 22f
                        rackFocus(t)
                    }
                    Look.PORTFOLIO -> {
                        t.textSize = 19f
                        t.text = lockup(t.text.toString())
                    }
                    else -> t.textSize = 20f
                }
            }
        }
        d.findViewById<TextView>(android.R.id.message)?.let {
            it.typeface = bodyFace
            it.setTextColor(p.text)
        }
        for (which in intArrayOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)) {
            d.getButton(which)?.let { b ->
                b.typeface = labelFace
                b.isAllCaps = look == Look.PORTFOLIO
                b.letterSpacing = if (look == Look.PORTFOLIO) 0.08f else 0.01f
                b.textSize = if (look == Look.PORTFOLIO) 12f else 14.5f
                b.setTextColor(if (which == DialogInterface.BUTTON_POSITIVE) p.accent else p.muted)
            }
        }
        d.listView?.let { styleList(it) }
    }

    private fun styleList(list: ListView) {
        fun style(v: View) {
            (v as? TextView)?.let {
                it.typeface = bodyFace
                it.setTextColor(p.text)
                it.textSize = 16f
            }
        }
        for (i in 0 until list.childCount) style(list.getChildAt(i))
        list.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                child?.let { style(it) }
            }

            override fun onChildViewRemoved(parent: View?, child: View?) {}
        })
    }

    /** Reichenbach : mise au point qui se fait sur le titre (flou vers net). */
    fun rackFocus(v: View) {
        if (look != Look.CINEMA) return
        ValueAnimator.ofFloat(14f, 0f).apply {
            duration = 520L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val r = it.animatedValue as Float
                v.setRenderEffect(if (r < 0.4f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL))
            }
            start()
        }
    }

    // ------------------------------------------------------------ retours (Juice surtout)

    private val pool: SoundPool? by lazy {
        if (look != Look.JUICE) return@lazy null
        SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
            .also { sp ->
                Sound.entries.forEach { s ->
                    soundIds[s.ordinal] = runCatching { ctx.assets.openFd("sounds/${s.file}").use { sp.load(it, 1) } }.getOrDefault(0)
                }
            }
    }
    private val soundIds = IntArray(Sound.entries.size)

    /** Prépare les sons (Juice). */
    fun start() {
        pool
    }

    fun release() {
        if (look == Look.JUICE) runCatching { pool?.release() }
    }

    fun play(s: Sound, volume: Float = 0.45f, rate: Float = 1f) {
        val sp = pool ?: return
        val id = soundIds[s.ordinal]
        if (id != 0) sp.play(id, volume, volume, 1, 0, rate)
    }

    fun haptic(v: View, type: Int) {
        if (classic) return
        v.performHapticFeedback(type)
    }

    private val confirmFx: Int get() = HapticFeedbackConstants.CONFIRM

    /** Juice : appui = la face s'enfonce (ou la vue se tasse), relâché = petit rebond. */
    fun juicy(v: View, lip: Float = 0f) {
        if (look != Look.JUICE) return
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (view.isEnabled) {
                    view.animate().cancel()
                    if (lip > 0f) {
                        view.translationY = lip
                    } else {
                        view.scaleX = 0.9f
                        view.scaleY = 0.9f
                    }
                    haptic(view, HapticFeedbackConstants.KEYBOARD_TAP)
                    play(Sound.TAP, 0.35f, 0.95f + (Math.random() * 0.1).toFloat())
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate()
                    .translationY(0f).scaleX(1f).scaleY(1f)
                    .setInterpolator(OvershootInterpolator(3f))
                    .setDuration(260L)
                    .start()
            }
            false
        }
    }

    /** Un profil vient d'être choisi. */
    fun onSelected(v: View) {
        when (look) {
            Look.JUICE -> {
                pop(v, 1.14f)
                haptic(v, HapticFeedbackConstants.CLOCK_TICK)
                play(Sound.POP, 0.4f)
            }
            Look.CINEMA -> haptic(v, HapticFeedbackConstants.CLOCK_TICK)
            else -> Unit
        }
    }

    /** Interrupteur important (exposition) basculé. */
    fun onToggle(v: View, on: Boolean) {
        if (look != Look.JUICE) return
        v.animate().cancel()
        v.rotation = if (on) -7f else 7f
        v.animate().rotation(0f).setInterpolator(OvershootInterpolator(4f)).setDuration(380L).start()
        haptic(v, confirmFx)
        play(Sound.LOCK, 0.5f, if (on) 1f else 1.25f)
    }

    /** Mode de déclenchement changé. */
    fun onModeChange(v: View) {
        if (look != Look.JUICE) return
        v.animate().cancel()
        v.scaleX = 0.7f
        v.animate().scaleX(1f).setInterpolator(OvershootInterpolator(3f)).setDuration(300L).start()
        play(Sound.POP, 0.3f, 1.3f)
    }

    /** Flèche de rotation touchée. */
    fun onRotate(v: View) {
        if (look != Look.JUICE) return
        v.animate().cancel()
        v.rotation = 0f
        v.animate().rotation(90f).setInterpolator(OvershootInterpolator(2f)).setDuration(320L)
            .withEndAction { v.rotation = 0f }.start()
    }

    private fun pop(v: View, to: Float) {
        v.animate().cancel()
        v.scaleX = to
        v.scaleY = to
        v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(4f)).setDuration(340L).start()
    }

    /**
     * Photo enregistrée : la miniature arrive (vol jusqu'à la vignette en Juice, apparition
     * à l'image dans les autres thèmes).
     */
    fun onShot(activity: Activity, from: View, shutter: View, thumb: ImageView, image: Bitmap, counter: View?) {
        when (look) {
            Look.JUICE -> {
                haptic(shutter, confirmFx)
                burst(activity, shutter)
                fly(activity, from, thumb, image)
                counter?.let { pop(it, 1.06f) }
            }
            Look.CINEMA -> {
                thumb.alpha = 0f
                thumb.scaleX = 1.06f
                thumb.scaleY = 1.06f
                thumb.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480L)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
            Look.PORTFOLIO -> {
                thumb.alpha = 0.2f
                thumb.translationX = -dp(10f)
                thumb.animate().alpha(1f).translationX(0f).setDuration(180L)
                    .setInterpolator(DecelerateInterpolator(2f)).start()
            }
            Look.CLASSIC -> Unit
        }
    }

    private fun windowRect(v: View): Rect {
        val loc = IntArray(2)
        v.getLocationInWindow(loc)
        return Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }

    private fun burst(activity: Activity, shutter: View) {
        val decor = activity.window?.decorView ?: return
        val r = windowRect(shutter)
        val size = dpi(220f)
        val d = BurstDrawable(p.accent, density)
        d.setBounds(r.centerX() - size / 2, r.centerY() - size / 2, r.centerX() + size / 2, r.centerY() + size / 2)
        decor.overlay.add(d)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 460L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { d.progress = it.animatedValue as Float }
            doOnEnd { decor.overlay.remove(d) }
            start()
        }
    }

    private fun fly(activity: Activity, from: View, thumb: ImageView, image: Bitmap) {
        val decor = activity.window?.decorView ?: return
        val src = windowRect(from)
        val dst = windowRect(thumb)
        if (src.isEmpty || dst.isEmpty) return
        val ratio = image.width.toFloat() / max(1, image.height)
        val w0 = min(src.width() * 0.62f, src.height() * 0.62f * ratio)
        val h0 = w0 / ratio
        val d = BitmapDrawable(activity.resources, image)
        val startL = src.centerX() - w0 / 2f
        val startT = src.centerY() - h0 / 2f
        thumb.alpha = 0f
        decor.overlay.add(d)
        play(Sound.SWISH, 0.35f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 430L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val l = startL + (dst.left - startL) * t
                val tp = startT + (dst.top - startT) * t - dp(60f) * 4f * t * (1f - t)
                val w = w0 + (dst.width() - w0) * t
                val h = h0 + (dst.height() - h0) * t
                d.setBounds(l.roundToInt(), tp.roundToInt(), (l + w).roundToInt(), (tp + h).roundToInt())
                d.alpha = (255 * (1f - 0.2f * t)).roundToInt()
            }
            doOnEnd {
                decor.overlay.remove(d)
                thumb.alpha = 1f
                pop(thumb, 1.22f)
                play(Sound.POP, 0.35f, 1.15f)
            }
            start()
        }
    }

    private fun ValueAnimator.doOnEnd(block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) = block()
        })
    }
}
