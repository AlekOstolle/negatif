package fr.al.negatif

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.MediaActionSound
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : AppCompatActivity() {

    private lateinit var store: ProfileStore

    private lateinit var root: View
    private lateinit var previewView: PreviewView
    private lateinit var reticle: View
    private lateinit var focusRing: View
    private lateinit var flashView: View
    private lateinit var zoomLabel: TextView
    private lateinit var controls: View
    private lateinit var profileRow: LinearLayout
    private lateinit var shutter: View
    private lateinit var thumb: ImageView
    private lateinit var origToggle: TextView
    private lateinit var editorPanel: View
    private lateinit var editorContent: LinearLayout
    private lateinit var btnDelete: View

    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val shutterSound = MediaActionSound()
    private var busy = false
    private var lastUri: Uri? = null
    private lateinit var orientationListener: OrientationEventListener

    // Éditeur : copie de travail + profil d'origine (null = nouveau profil)
    private var editing: Profile? = null
    private var editingTarget: Profile? = null
    private val editorRefreshers = mutableListOf<() -> Unit>()

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else toast("L'appli a besoin de la caméra.")
        }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeEditor(save = false)
    }

    // ---------------------------------------------------------------- cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = ProfileStore(this)

        root = findViewById(R.id.root)
        previewView = findViewById(R.id.preview)
        reticle = findViewById(R.id.reticle)
        focusRing = findViewById(R.id.focusRing)
        flashView = findViewById(R.id.flash)
        zoomLabel = findViewById(R.id.zoomLabel)
        controls = findViewById(R.id.controls)
        profileRow = findViewById(R.id.profileRow)
        shutter = findViewById(R.id.shutter)
        thumb = findViewById(R.id.thumb)
        origToggle = findViewById(R.id.origToggle)
        editorPanel = findViewById(R.id.editorPanel)
        editorContent = findViewById(R.id.editorContent)
        btnDelete = findViewById(R.id.btnDelete)

        // Plein écran (edge-to-edge) : on décale le contenu des barres système et du clavier.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, max(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        // TextureView (mode COMPATIBLE) : indispensable pour que le filtre couleur s'applique à l'aperçu.
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FIT_CENTER
        previewView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sizeReticle() }
        setupGestures()

        shutter.setOnClickListener { takePhoto() }
        thumb.setOnClickListener { openLast() }
        origToggle.setOnClickListener {
            store.saveOriginal = !store.saveOriginal
            refreshOrigToggle()
            toast(
                if (store.saveOriginal) "Le négatif brut sera aussi enregistré"
                else "Seule la version traitée sera enregistrée"
            )
        }
        refreshOrigToggle()

        findViewById<View>(R.id.btnSave).setOnClickListener { closeEditor(save = true) }
        findViewById<View>(R.id.btnCancel).setOnClickListener { closeEditor(save = false) }
        btnDelete.setOnClickListener { confirmDelete() }
        onBackPressedDispatcher.addCallback(this, backCallback)

        shutterSound.load(MediaActionSound.SHUTTER_CLICK)

        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == OrientationEventListener.ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                imageCapture?.targetRotation = rotation
            }
        }

        rebuildChips()
        applyFilter(store.selected())

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onStart() {
        super.onStart()
        if (orientationListener.canDetectOrientation()) orientationListener.enable()
    }

    override fun onStop() {
        orientationListener.disable()
        super.onStop()
    }

    override fun onDestroy() {
        ioExecutor.shutdown()
        shutterSound.release()
        super.onDestroy()
    }

    /** Boutons de volume = déclencheur (pratique pour ne pas bouger le téléphone). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && editing == null) {
            if (event.repeatCount == 0) takePhoto()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---------------------------------------------------------------- caméra

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val ratio43 = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio43).build())
                    .build()
                preview.setSurfaceProvider(previewView.surfaceProvider)

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                            .build()
                    )
                    .build()

                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                imageCapture = capture
                applyWb(currentProfile().wb)
            } catch (e: Exception) {
                toast("Caméra indisponible : ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun applyWb(wb: Wb) {
        val cam = camera ?: return
        val available = Camera2CameraInfo.from(cam.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
        val mode = if (available == null || available.contains(wb.mode)) wb.mode else CameraMetadata.CONTROL_AWB_MODE_AUTO
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, mode)
            .build()
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(options)
    }

    private fun setupGestures() {
        val scale = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val cam = camera ?: return true
                val zoom = cam.cameraInfo.zoomState.value ?: return true
                val ratio = (zoom.zoomRatio * detector.scaleFactor).coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                cam.cameraControl.setZoomRatio(ratio)
                showZoom(ratio)
                return true
            }
        })
        val taps = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                focusAt(e.x, e.y)
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                camera?.cameraControl?.cancelFocusAndMetering()
                toast("Mise au point automatique")
            }
        })
        previewView.setOnTouchListener { v, event ->
            scale.onTouchEvent(event)
            if (!scale.isInProgress) taps.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
    }

    /** Touche = mise au point + mesure à cet endroit, verrouillée (pratique pour une bande de négatifs). */
    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .disableAutoCancel()
            .build()
        cam.cameraControl.startFocusAndMetering(action)

        focusRing.animate().cancel()
        focusRing.translationX = x - focusRing.width / 2f
        focusRing.translationY = y - focusRing.height / 2f
        focusRing.alpha = 1f
        focusRing.scaleX = 1.4f
        focusRing.scaleY = 1.4f
        focusRing.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(180).withEndAction {
            focusRing.animate().alpha(0f).setStartDelay(1200).setDuration(400).start()
        }.start()
    }

    private fun showZoom(ratio: Float) {
        zoomLabel.text = String.format(Locale.FRANCE, "%.1fx", ratio)
        zoomLabel.animate().cancel()
        zoomLabel.alpha = 1f
        zoomLabel.animate().alpha(0f).setStartDelay(900).setDuration(300).start()
    }

    // ---------------------------------------------------------------- profils

    private fun currentProfile(): Profile = editing ?: store.selected()

    private fun applyFilter(p: Profile) {
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMath.matrix(p)) }
        // Le filtre est appliqué par le GPU quand le calque de l'aperçu est composé à l'écran.
        previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }

    private fun applyProfile(p: Profile) {
        applyFilter(p)
        applyWb(p.wb)
    }

    private fun selectProfile(p: Profile) {
        store.select(p.id)
        applyProfile(p)
        for (i in 0 until profileRow.childCount) {
            val chip = profileRow.getChildAt(i)
            chip.isSelected = chip.tag == p.id
        }
    }

    private fun rebuildChips() {
        profileRow.removeAllViews()
        for (p in store.all()) {
            val chip = makeChip(p.name)
            chip.tag = p.id
            chip.isSelected = p.id == store.selectedId
            chip.setOnClickListener { selectProfile(p) }
            chip.setOnLongClickListener {
                if (p.builtIn) {
                    // Un profil fixe ne se modifie pas : on en fait une copie perso.
                    openEditor(p.copyAs(store.newId(), "${p.name} perso", false), null)
                } else {
                    openEditor(p.copyAs(), p)
                }
                true
            }
            profileRow.addView(chip)
        }
        val plus = makeChip("+")
        plus.setOnClickListener {
            val src = store.selected()
            openEditor(src.copyAs(store.newId(), "Perso ${store.customs.size + 1}", false), null)
        }
        profileRow.addView(plus)
    }

    private fun makeChip(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(this@MainActivity.getColorStateList(R.color.chip_text))
        setBackgroundResource(R.drawable.chip_bg)
        setPadding(dp(16), dp(9), dp(16), dp(9))
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(8) }
    }

    private fun refreshOrigToggle() {
        origToggle.alpha = if (store.saveOriginal) 1f else 0.4f
        origToggle.setTypeface(null, if (store.saveOriginal) Typeface.BOLD else Typeface.NORMAL)
    }

    // ---------------------------------------------------------------- éditeur

    private fun openEditor(working: Profile, target: Profile?) {
        editing = working
        editingTarget = target
        buildEditor(working)
        controls.visibility = View.GONE
        editorPanel.visibility = View.VISIBLE
        btnDelete.visibility = if (target != null) View.VISIBLE else View.GONE
        reticle.visibility = View.VISIBLE
        backCallback.isEnabled = true
        applyProfile(working)
    }

    private fun closeEditor(save: Boolean) {
        val w = editing ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        if (save) {
            if (w.name.isBlank()) w.name = "Sans nom"
            val target = editingTarget
            if (target == null) {
                store.customs += w
                store.select(w.id)
            } else {
                target.name = w.name
                target.setFrom(w)
                store.select(target.id)
            }
            store.saveProfiles()
        }
        editing = null
        editingTarget = null
        editorPanel.visibility = View.GONE
        controls.visibility = View.VISIBLE
        reticle.visibility = View.GONE
        backCallback.isEnabled = false
        rebuildChips()
        applyProfile(store.selected())
    }

    private fun confirmDelete() {
        val target = editingTarget ?: return
        AlertDialog.Builder(this)
            .setMessage("Supprimer le profil « ${target.name} » ?")
            .setPositiveButton("Supprimer") { _, _ ->
                store.customs.remove(target)
                store.saveProfiles()
                if (store.selectedId == target.id) store.select(Presets.DEFAULT_ID)
                closeEditor(save = false)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun live() {
        editing?.let { applyFilter(it) }
    }

    private fun buildEditor(w: Profile) {
        editorContent.removeAllViews()
        editorRefreshers.clear()

        // Nom + inversion
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val name = EditText(this).apply {
            setText(w.name)
            hint = "Nom du profil"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(Color.WHITE)
            setHintTextColor(0x88FFFFFF.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    w.name = s?.toString()?.trim().orEmpty()
                }
            })
        }
        top.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val invert = SwitchCompat(this).apply {
            text = "Inverser"
            setTextColor(Color.WHITE)
            isChecked = w.invert
            setOnCheckedChangeListener { _, checked ->
                w.invert = checked
                live()
            }
        }
        top.addView(invert)
        editorRefreshers += { invert.isChecked = w.invert }
        editorContent.addView(top)

        // Balance des blancs (caméra)
        val wbButton = smallButton("Balance des blancs : ${w.wb.label}") {}
        wbButton.setOnClickListener {
            w.wb = w.wb.next()
            wbButton.text = "Balance des blancs : ${w.wb.label}"
            applyWb(w.wb)
        }
        editorContent.addView(wbButton, fullWidth(top = 10))

        // Curseurs (toucher le titre d'un curseur le remet à sa valeur par défaut)
        addSlider("Exposition", -2f, 2f, 0f, { w.exposure }, { w.exposure = it }) {
            String.format(Locale.FRANCE, "%+.1f IL", it)
        }
        addSlider("Contraste", 0.5f, 2f, 1f, { w.contrast }, { w.contrast = it }) { fmt2(it) }
        addSlider("Saturation", 0f, 2f, 1f, { w.saturation }, { w.saturation = it }) { fmt2(it) }
        addSlider("Rouge", 0.5f, 1.5f, 1f, { w.red }, { w.red = it }) { fmt2(it) }
        addSlider("Vert", 0.5f, 1.5f, 1f, { w.green }, { w.green = it }) { fmt2(it) }
        addSlider("Bleu", 0.5f, 1.5f, 1f, { w.blue }, { w.blue = it }) { fmt2(it) }

        // Outils de calibration
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tools.addView(smallButton("Pipette support") { pickBase() }, weighted())
        tools.addView(smallButton("Auto") { autoLevels() }, weighted(start = 8))
        tools.addView(smallButton("Réinit.") {
            w.resetAdjustments()
            editorRefreshers.forEach { it() }
            live()
        }, weighted(start = 8))
        editorContent.addView(tools, fullWidth(top = 14))

        val help = TextView(this).apply {
            text = "Pipette : place le petit carré central sur le bord non exposé du film (entre deux vues), " +
                "puis appuie. Auto : cadre une vue du négatif et appuie pour caler les niveaux de chaque couleur. " +
                "Toucher le nom d'un curseur le remet à zéro."
            setTextColor(0x99FFFFFF.toInt())
            textSize = 12f
        }
        editorContent.addView(help, fullWidth(top = 10))
    }

    private fun addSlider(
        label: String,
        from: Float,
        to: Float,
        default: Float,
        get: () -> Float,
        set: (Float) -> Unit,
        format: (Float) -> String,
    ) {
        val steps = 400
        val title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, dp(10), 0, 0)
        }
        val bar = SeekBar(this).apply { max = steps }

        fun toProgress(v: Float) = (((v - from) / (to - from)) * steps).roundToInt().coerceIn(0, steps)
        fun fromProgress(p: Int) = from + (to - from) * p / steps
        fun refresh() {
            title.text = "$label   ${format(get())}"
            bar.progress = toProgress(get())
        }

        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                set(fromProgress(progress))
                title.text = "$label   ${format(get())}"
                live()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
        title.setOnClickListener {
            set(default)
            refresh()
            live()
        }
        refresh()
        editorRefreshers += { refresh() }
        editorContent.addView(title)
        editorContent.addView(bar, fullWidth())
    }

    /** Lit la couleur moyenne sous le carré central (image brute, avant filtre) = couleur du support du film. */
    private fun pickBase() {
        val w = editing ?: return
        val bmp = previewView.bitmap ?: return toast("Aperçu indisponible")
        val half = max(2, (min(bmp.width, bmp.height) * RETICLE_FRACTION / 2f).roundToInt())
        val size = half * 2
        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, bmp.width / 2 - half, bmp.height / 2 - half, size, size)
        bmp.recycle()
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var n = 0
        for (c in px) {
            if (Color.alpha(c) < 255) continue
            r += Color.red(c)
            g += Color.green(c)
            b += Color.blue(c)
            n++
        }
        if (n == 0) return toast("Aperçu indisponible")
        w.base = floatArrayOf(
            (r / n / 255.0).toFloat().coerceIn(0.05f, 1f),
            (g / n / 255.0).toFloat().coerceIn(0.05f, 1f),
            (b / n / 255.0).toFloat().coerceIn(0.05f, 1f),
        )
        w.lo = floatArrayOf(0f, 0f, 0f)
        w.hi = floatArrayOf(1f, 1f, 1f)
        w.invert = true
        editorRefreshers.forEach { it() }
        live()
        toast("Support calibré. Cadre maintenant une vue et appuie sur Auto.")
    }

    /** Étire chaque canal entre ses valeurs mini et maxi (0,2 % / 99,8 %) sur l'image visible. */
    private fun autoLevels() {
        val w = editing ?: return
        val bmp = previewView.bitmap ?: return toast("Aperçu indisponible")
        val bw = bmp.width
        val bh = bmp.height
        // On ignore 10 % sur chaque bord (cache, lumière parasite autour du négatif).
        val x0 = (bw * 0.1f).toInt()
        val y0 = (bh * 0.1f).toInt()
        val cw = bw - 2 * x0
        val ch = bh - 2 * y0
        val px = IntArray(cw * ch)
        bmp.getPixels(px, 0, cw, x0, y0, cw, ch)
        bmp.recycle()

        val step = max(1, sqrt(px.size / 40000.0).toInt())
        val cap = (cw / step + 1) * (ch / step + 1)
        val vals = Array(3) { FloatArray(cap) }
        var n = 0
        var y = 0
        while (y < ch) {
            var x = 0
            while (x < cw) {
                val c = px[y * cw + x]
                x += step
                if (Color.alpha(c) < 255) continue
                val rgb = floatArrayOf(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
                // Plus clair que le support = pas du film (trou, lumière parasite) : ignoré.
                if (w.invert && (0..2).any { rgb[it] > w.base[it] * 1.02f }) continue
                for (k in 0..2) {
                    vals[k][n] = if (w.invert) 1f - rgb[k] / w.base[k].coerceAtLeast(0.02f) else rgb[k]
                }
                n++
            }
            y += step
        }
        if (n < 500) return toast("Pas assez d'image exploitable. Cadre une vue du négatif.")

        val lo = FloatArray(3)
        val hi = FloatArray(3)
        for (k in 0..2) {
            val sorted = vals[k].copyOf(n).also { it.sort() }
            lo[k] = sorted[(n * 0.002f).toInt()]
            hi[k] = sorted[min(n - 1, (n * 0.998f).toInt())]
            if (hi[k] - lo[k] < 0.05f) return toast("Image trop uniforme pour l'auto.")
        }
        w.lo = lo
        w.hi = hi
        live()
        toast("Niveaux calés")
    }

    private fun sizeReticle() {
        val s = (min(previewView.width, previewView.height) * RETICLE_FRACTION).roundToInt()
        if (s <= 0) return
        val lp = reticle.layoutParams
        if (lp.width != s || lp.height != s) {
            lp.width = s
            lp.height = s
            reticle.layoutParams = lp
        }
    }

    // ---------------------------------------------------------------- prise de vue

    private fun takePhoto() {
        val capture = imageCapture ?: return
        if (busy || editing != null) return
        busy = true
        shutter.isEnabled = false
        val colorMatrix = ColorMath.matrix(store.selected())
        val keepOriginal = store.saveOriginal

        shutterSound.play(MediaActionSound.SHUTTER_CLICK)
        flashView.animate().cancel()
        flashView.alpha = 0.85f
        flashView.animate().alpha(0f).setStartDelay(0).setDuration(220).start()

        capture.takePicture(ioExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val result = runCatching { process(image, colorMatrix, keepOriginal) }
                runOnUiThread { onSaved(result.getOrNull(), result.exceptionOrNull()) }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { onSaved(null, exception) }
            }
        })
    }

    /** Thread de fond : rotation + filtre (la même matrice que l'aperçu) + enregistrement JPEG. */
    private fun process(image: ImageProxy, colorMatrix: ColorMatrix, keepOriginal: Boolean): Pair<Uri, Bitmap> {
        val (rotation, src) = image.use { it.imageInfo.rotationDegrees to it.toBitmap() }
        val turned = rotation % 180 != 0
        val outW = if (turned) src.height else src.width
        val outH = if (turned) src.width else src.height
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val m = Matrix().apply {
            postRotate(rotation.toFloat())
            when (rotation) {
                90 -> postTranslate(src.height.toFloat(), 0f)
                180 -> postTranslate(src.width.toFloat(), src.height.toFloat())
                270 -> postTranslate(0f, src.width.toFloat())
            }
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

        if (keepOriginal) {
            canvas.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
            saveJpeg(out, "NEG_${stamp}_original.jpg")
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(colorMatrix) }
        canvas.drawBitmap(src, m, paint)
        src.recycle()
        val uri = saveJpeg(out, "NEG_$stamp.jpg")

        val tw = 240
        val small = Bitmap.createScaledBitmap(out, tw, max(1, tw * outH / outW), true)
        out.recycle()
        return uri to small
    }

    private fun saveJpeg(bitmap: Bitmap, name: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Negatif")
            put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore a refusé le fichier")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Impossible d'écrire $name")
            stream.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun onSaved(result: Pair<Uri, Bitmap>?, error: Throwable?) {
        if (isDestroyed) return
        busy = false
        shutter.isEnabled = true
        if (result != null) {
            lastUri = result.first
            thumb.setImageBitmap(result.second)
        } else {
            toast("Échec de la photo : ${error?.message ?: "erreur inconnue"}")
        }
    }

    private fun openLast() {
        val uri = lastUri ?: return toast("Pas encore de photo")
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("Aucune appli pour ouvrir l'image")
        }
    }

    // ---------------------------------------------------------------- petits utilitaires

    private fun smallButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundResource(R.drawable.btn_bg)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun fullWidth(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    private fun weighted(start: Int = 0) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        .apply { marginStart = dp(start) }

    private fun fmt2(v: Float) = String.format(Locale.FRANCE, "%.2f", v)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Taille du carré de pipette, en fraction du petit côté de l'aperçu. */
        const val RETICLE_FRACTION = 0.06f
    }
}
