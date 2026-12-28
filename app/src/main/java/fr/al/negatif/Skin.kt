package fr.al.negatif

import android.animation.ValueAnimator
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import kotlin.math.roundToInt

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

    fun title(ctx: Context) = get(ctx, "PlusJakartaSans.ttf", "'wght' 800")
    fun bold(ctx: Context) = get(ctx, "PlusJakartaSans.ttf", "'wght' 650")
    fun body(ctx: Context) = get(ctx, "PlusJakartaSans.ttf", "'wght' 450")
    fun italic(ctx: Context) = get(ctx, "InstrumentSerif-Italic.ttf")
    fun mono(ctx: Context) = get(ctx, "JetBrainsMono.ttf", "'wght' 500")
    fun monoBold(ctx: Context) = get(ctx, "JetBrainsMono.ttf", "'wght' 650")
}

/**
 * Habillage unique de l'appli : noir et or, boutons carrés à réaction immédiate (seuls les profils
 * se remplissent par le bas), Plus Jakarta Sans + Instrument Serif pour les titres, JetBrains Mono
 * en capitales pour les libellés. Jamais de bouton à contour seul.
 */
class Skin(private val ctx: Context) {

    enum class Kind { NORMAL, PRIMARY, DANGER }

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Float) = (v * density).roundToInt()

    // ------------------------------------------------------------ palette

    val bg = 0xFF000000.toInt()
    val panel = 0xFF0B0B0B.toInt()
    val surface = 0x1FFFFFFF
    val text = 0xFFFFFFFF.toInt()
    val muted = 0x8CFFFFFF.toInt()
    val gold = 0xFFE1A25B.toInt()
    val goldDark = 0xFFB98242.toInt()
    val danger = 0xFFE57373.toInt()
    val onGold = 0xFF000000.toInt()

    private val titleFace by lazy { Fonts.title(ctx) }
    private val italicFace by lazy { Fonts.italic(ctx) }
    private val boldFace by lazy { Fonts.bold(ctx) }
    private val bodyFace by lazy { Fonts.body(ctx) }
    private val monoFace by lazy { Fonts.mono(ctx) }
    private val monoBoldFace by lazy { Fonts.monoBold(ctx) }

    /** Couleurs d'un texte ou d'une icône posé sur un bouton (normal, appuyé, choisi). */
    fun states(normal: Int, pressed: Int = onGold, chosen: Int = onGold): ColorStateList = ColorStateList(
        arrayOf(
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_selected),
            intArrayOf(android.R.attr.state_activated),
            intArrayOf(android.R.attr.state_pressed),
            intArrayOf(),
        ),
        intArrayOf((normal and 0x00FFFFFF) or 0x55000000, chosen, chosen, pressed, normal),
    )

    private fun fill(kind: Kind): Drawable = when (kind) {
        Kind.PRIMARY -> FillDrawable(gold, 0xFFFFFFFF.toInt(), gold)
        Kind.DANGER -> FillDrawable(surface, danger, gold)
        Kind.NORMAL -> FillDrawable(surface, 0xFFFFFFFF.toInt(), gold)
    }

    private fun label(v: TextView, size: Float = 12f) {
        v.typeface = monoFace
        v.textSize = size
        v.isAllCaps = true
        v.letterSpacing = 0.08f
    }

    // ------------------------------------------------------------ boutons

    /** Bouton texte (libellé mono en capitales). */
    fun button(v: TextView, kind: Kind = Kind.NORMAL) {
        label(v)
        v.background = fill(kind)
        v.setTextColor(
            when (kind) {
                Kind.PRIMARY -> states(onGold, onGold, onGold)
                Kind.DANGER -> states(danger)
                Kind.NORMAL -> states(text)
            }
        )
    }

    /** Bouton icône carré. */
    fun icon(v: ImageView, kind: Kind = Kind.NORMAL) {
        v.background = fill(kind)
        v.scaleType = ImageView.ScaleType.CENTER
        v.imageTintList = when (kind) {
            Kind.PRIMARY -> states(onGold, onGold, onGold)
            Kind.DANGER -> states(danger)
            Kind.NORMAL -> states(text)
        }
    }

    /** Profil en bas de l'écran (le crayon éventuel suit la couleur du texte). */
    fun chip(v: TextView) {
        v.typeface = monoBoldFace
        v.textSize = 12f
        v.isAllCaps = true
        v.letterSpacing = 0.06f
        v.background = FillDrawable(0x14FFFFFF, 0xFFFFFFFF.toInt(), gold, animated = true)
        val c = states(text)
        v.setTextColor(c)
        v.compoundDrawableTintList = c
        v.compoundDrawablePadding = dpi(6f)
        v.setPadding(dpi(16f), dpi(12f), dpi(16f), dpi(12f))
        (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.marginEnd = dpi(6f)
            v.layoutParams = it
        }
    }

    /** Ligne de liste à choisir (séries) : nom en gras, nombre de vues en mono. */
    fun row(v: TextView) {
        v.typeface = boldFace
        v.textSize = 15f
        v.background = FillDrawable(0x14FFFFFF, 0xFFFFFFFF.toInt(), gold)
        v.setTextColor(states(text))
    }

    /** Tuile icône + petit libellé (menus, réglages) ; [lock] = cadenas or des fonctions Pro. */
    fun tile(box: View, icon: ImageView, caption: TextView, lock: ImageView? = null) {
        box.background = FillDrawable(0x14FFFFFF, 0xFFFFFFFF.toInt(), gold)
        val c = states(text)
        icon.imageTintList = c
        icon.isDuplicateParentStateEnabled = true
        caption.setTextColor(c)
        caption.isDuplicateParentStateEnabled = true
        label(caption, 10f)
        caption.letterSpacing = 0.04f
        caption.gravity = Gravity.CENTER
        lock?.let {
            it.imageTintList = states(gold)
            it.isDuplicateParentStateEnabled = true
        }
    }

    /** Fond transparent qui s'éclaire tout de suite sous le doigt (vignettes, boutons de dialogue). */
    fun press(v: View) {
        v.background = FillDrawable(0x00000000, 0x33FFFFFF, 0x33FFFFFF)
    }

    /** Titre de section dans un menu : mono en capitales, discret. */
    fun section(v: TextView) {
        label(v, 11f)
        v.setTextColor(muted)
    }

    /** Petite étiquette posée sur l'aperçu (zoom, messages, bandeau). */
    fun pill(v: View) {
        v.background = GradientDrawable().apply { setColor(0xE6000000.toInt()) }
    }

    fun thumb(v: ImageView) {
        v.background = GradientDrawable().apply { setColor(0xFF151515.toInt()) }
    }

    /** Déclencheur : disque or et trait continu autour. */
    fun shutter(): Drawable = ShutterDrawable(gold, goldDark, density)

    /**
     * Icône de bouton, avec un petit cadenas or si c'est réservé à Pro. Les teintes sont posées sur
     * chaque calque (l'icône suit l'appui, le cadenas reste or), donc pas de teinte sur l'ImageView.
     */
    fun lockedIcon(v: ImageView, icon: Drawable, lock: Drawable?) {
        if (lock == null) {
            v.imageTintList = states(text)
            v.setImageDrawable(icon)
            return
        }
        v.imageTintList = null
        icon.setTintList(states(text))
        lock.setTintList(states(gold))
        v.setImageDrawable(LayerDrawable(arrayOf(icon, lock)).apply {
            val s = dpi(13f)
            setLayerSize(1, s, s)
            setLayerGravity(1, Gravity.BOTTOM or Gravity.END)
        })
    }

    // ------------------------------------------------------------ textes

    /** Titre : premier mot en gras, la suite en serif italique. */
    fun lockup(text: String): CharSequence {
        if (text.isEmpty()) return text // fenêtre sans titre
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

    fun title(v: TextView, text: String) {
        v.setTextColor(this.text)
        v.typeface = titleFace
        v.textSize = 17f
        v.text = lockup(text)
    }

    /**
     * Nom suivi d'un nombre plus discret (« Kodak Gold  12 »). [gold] = nombre en or (barre du haut) ;
     * sinon il prend la couleur du texte, lisible aussi sur une ligne choisie (fond or).
     */
    fun nameAndCount(name: String, count: String, gold: Boolean = false): CharSequence {
        val sb = SpannableStringBuilder(name)
        if (count.isNotEmpty()) {
            sb.append("   ")
            val start = sb.length
            sb.append(count)
            sb.setSpan(TypefaceSpan(monoFace), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (gold) sb.setSpan(ForegroundColorSpan(this.gold), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(0.85f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    fun help(v: TextView) {
        v.typeface = bodyFace
        v.textSize = 12.5f
        v.setTextColor(muted)
        v.setLineSpacing(dp(2f), 1f)
    }

    fun body(v: TextView, size: Float = 14f) {
        v.typeface = bodyFace
        v.textSize = size
        v.setTextColor(text)
    }

    /** Ligne d'état et petits compteurs : mono, or. */
    fun status(v: TextView) {
        v.typeface = monoFace
        v.textSize = 11.5f
        v.isAllCaps = true
        v.letterSpacing = 0.06f
        v.setTextColor(gold)
        v.compoundDrawableTintList = ColorStateList.valueOf(gold)
        v.compoundDrawablePadding = dpi(6f)
    }

    /** Légende forte (série en cours, titre de la retouche). */
    fun caption(v: TextView, size: Float = 15f) {
        v.typeface = boldFace
        v.textSize = size
        v.setTextColor(text)
    }

    /** Petit chiffre en mono (valeur d'un curseur). */
    fun value(v: TextView) {
        v.typeface = monoFace
        v.textSize = 11.5f
        v.setTextColor(muted)
    }

    fun slider(bar: SeekBar) {
        bar.thumbTintList = ColorStateList.valueOf(gold)
        bar.progressTintList = ColorStateList.valueOf(gold)
        bar.progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
    }

    fun compound(v: CompoundButton) {
        v.typeface = bodyFace
        v.setTextColor(text)
        val on = gold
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
                intArrayOf(on, 0xFF8A8A8A.toInt()),
            )
        }
    }

    fun edit(v: EditText) {
        v.typeface = bodyFace
        v.setTextColor(text)
        v.setHintTextColor(muted)
        v.backgroundTintList = ColorStateList.valueOf(gold)
    }

    fun haptic(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // ------------------------------------------------------------ boîtes de dialogue

    /** Nouveau titre d'une fenêtre déjà habillée (même style que dialog()). */
    fun retitle(d: AlertDialog, title: String) {
        val titleId = ctx.resources.getIdentifier("alertTitle", "id", ctx.packageName)
        if (titleId != 0) d.findViewById<TextView>(titleId)?.text = lockup(title)
    }

    /** À appeler juste après show(). */
    fun dialog(d: AlertDialog) {
        val inset = dpi(16f)
        d.window?.setBackgroundDrawable(InsetDrawable(GradientDrawable().apply { setColor(panel) }, inset))
        // Toucher hors du panneau ferme la fenêtre, y compris la marge transparente qui l'entoure.
        d.setCanceledOnTouchOutside(true)
        d.window?.decorView?.setOnTouchListener { v, e ->
            val outside = e.x < inset || e.y < inset || e.x > v.width - inset || e.y > v.height - inset
            if (outside && e.action == MotionEvent.ACTION_UP) d.cancel()
            outside
        }
        val titleId = ctx.resources.getIdentifier("alertTitle", "id", ctx.packageName)
        if (titleId != 0) {
            d.findViewById<TextView>(titleId)?.let { t ->
                t.setTextColor(text)
                t.typeface = titleFace
                t.textSize = 20f
                t.text = lockup(t.text.toString())
                rackFocus(t)
            }
        }
        d.findViewById<TextView>(android.R.id.message)?.let {
            it.typeface = bodyFace
            it.setTextColor(text)
        }
        for (which in intArrayOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)) {
            d.getButton(which)?.let { b ->
                b.typeface = monoFace
                b.isAllCaps = true
                b.letterSpacing = 0.08f
                b.textSize = 12.5f
                b.setTextColor(if (which == DialogInterface.BUTTON_POSITIVE) gold else muted)
                b.stateListAnimator = null
                press(b)
            }
        }
        d.listView?.let { styleList(it) }
    }

    private fun styleList(list: ListView) {
        list.selector = FillDrawable(0x00000000, 0x33FFFFFF, 0x33FFFFFF)
        fun style(v: View) {
            (v as? TextView)?.let {
                it.typeface = bodyFace
                it.setTextColor(text)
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

    /** Mise au point qui se fait sur un titre (flou vers net). */
    fun rackFocus(v: View) {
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

    /** Photo enregistrée : la vignette apparaît à l'image. */
    fun onShot(thumb: ImageView) {
        thumb.alpha = 0f
        thumb.scaleX = 1.06f
        thumb.scaleY = 1.06f
        thumb.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480L)
            .setInterpolator(DecelerateInterpolator()).start()
    }
}
