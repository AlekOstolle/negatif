package fr.al.negatif

import android.Manifest
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaActionSound
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : AppCompatActivity() {

    private lateinit var store: ProfileStore
    private lateinit var settings: Settings
    private lateinit var seriesStore: SeriesStore
    private lateinit var voice: VoiceTrigger
    private lateinit var pro: ProManager
    private lateinit var skin: Skin

    private lateinit var root: View
    private lateinit var topBar: LinearLayout
    private lateinit var profileScroll: HorizontalScrollView
    private lateinit var lensRing: LensRingView
    private lateinit var previewView: PreviewView
    private lateinit var cropOverlay: CropOverlayView
    private lateinit var reticle: View
    private lateinit var focusRing: View
    private lateinit var flashView: View
    private lateinit var zoomLabel: TextView
    private lateinit var infoBanner: TextView
    private lateinit var coverBanner: View
    private lateinit var bannerIcon: ImageView
    private lateinit var bannerText: TextView
    private lateinit var bannerAction: ImageView
    private lateinit var rotateButton: ImageView
    private lateinit var coverButton: ImageView
    private lateinit var seriesButton: TextView
    private lateinit var expoButton: ImageView
    private lateinit var settingsButton: ImageView
    private lateinit var controls: LinearLayout
    private lateinit var profileRow: LinearLayout
    private lateinit var statusLine: TextView
    private lateinit var shutter: View
    private lateinit var thumb: ImageView
    private lateinit var modeButton: ImageView
    private lateinit var editorPanel: View
    private lateinit var editorContent: LinearLayout
    private lateinit var btnDelete: ImageView

    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var hasAnalysis = false
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val shutterSound = MediaActionSound()
    private var busy = false
    private var lastUri: Uri? = null

    // Exposition : dernière mesure de la caméra (thread caméra) et possibilités du capteur
    @Volatile
    private var measuredTimeNs = 0L
    @Volatile
    private var measuredIso = 0
    private var manualSensor = false
    private var timeRange: android.util.Range<Long>? = null
    private var isoRange: android.util.Range<Int>? = null
    private var activeWb: Wb = Wb.AUTO

    /** Miniatures refaites par l'appli (la galerie peut mettre un moment à mettre les siennes à jour). */
    private val freshThumbs = object : LinkedHashMap<Uri, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Uri, Bitmap>?): Boolean = size > 120
    }

    /** Pendant la retouche plein écran, les messages s'affichent dans sa propre ligne d'info. */
    private var retouchInfo: ((String) -> Unit)? = null

    // Éditeur de profil : copie de travail + profil d'origine (null = nouveau profil)
    private var editing: Profile? = null
    private var editingTarget: Profile? = null
    private val editorRefreshers = mutableListOf<() -> Unit>()

    // Déclenchement automatique
    private val sharp = SharpDetector()
    private var armed = false
    private var nextShotAt = 0L
    private var pendingArm = false
    private var focusPoint: FloatArray? = null
    private val tick = Runnable { onTick() }

    // Pochette et recadrage
    private var coverPending = false
    private var retakeIndex: Int? = null
    private val thumbExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile
    private var cropPreviewOn = false
    private var lastCropAt = 0L   // thread d'analyse
    private var lastCropSeen = 0L // thread principal

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else toast(R.string.err_camera_needed)
        }

    private val requestMic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val arm = pendingArm
            pendingArm = false
            if (granted) {
                if (arm) setArmed(true)
            } else {
                toast(R.string.err_mic_denied)
            }
        }

    private val pickImages =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
            if (uris.isNotEmpty()) importNegatives(uris)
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
        settings = Settings(this)
        skin = Skin(this)
        seriesStore = SeriesStore(this)
        voice = VoiceTrigger(
            this,
            onTrigger = { if (armed && settings.mode == TriggerMode.VOICE) takePhoto() },
            onFatal = { msg ->
                toast(msg)
                setArmed(false)
            },
        )

        root = findViewById(R.id.root)
        previewView = findViewById(R.id.preview)
        cropOverlay = findViewById(R.id.cropOverlay)
        reticle = findViewById(R.id.reticle)
        focusRing = findViewById(R.id.focusRing)
        flashView = findViewById(R.id.flash)
        zoomLabel = findViewById(R.id.zoomLabel)
        infoBanner = findViewById(R.id.infoBanner)
        coverBanner = findViewById(R.id.coverBanner)
        bannerIcon = findViewById(R.id.bannerIcon)
        bannerText = findViewById(R.id.bannerText)
        bannerAction = findViewById(R.id.coverSkip)
        rotateButton = findViewById(R.id.rotateButton)
        coverButton = findViewById(R.id.coverButton)
        seriesButton = findViewById(R.id.seriesButton)
        expoButton = findViewById(R.id.expoButton)
        settingsButton = findViewById(R.id.settingsButton)
        controls = findViewById(R.id.controls)
        profileRow = findViewById(R.id.profileRow)
        statusLine = findViewById(R.id.statusLine)
        shutter = findViewById(R.id.shutter)
        thumb = findViewById(R.id.thumb)
        modeButton = findViewById(R.id.modeButton)
        editorPanel = findViewById(R.id.editorPanel)
        editorContent = findViewById(R.id.editorContent)
        btnDelete = findViewById(R.id.btnDelete)
        topBar = findViewById(R.id.topBar)
        profileScroll = findViewById(R.id.profileScroll)
        applySkin()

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

        shutter.setOnClickListener {
            when {
                coverPending || settings.mode == TriggerMode.MANUAL -> takePhoto()
                isLocked(settings.mode) -> showProDialog()
                else -> setArmed(!armed)
            }
        }
        thumb.setOnClickListener { openLast() }
        modeButton.setOnClickListener {
            setArmed(false)
            settings.mode = settings.mode.next()
            val name = getString(settings.mode.title)
            toast(if (isLocked(settings.mode)) getString(R.string.mode_pro, name) else name)
            updateStatus()
        }
        modeButton.setOnLongClickListener {
            openSettings()
            true
        }
        coverButton.setOnClickListener { onCoverClick() }
        settingsButton.setOnClickListener { openSettings() }
        seriesButton.setOnClickListener { openSeriesMenu() }
        expoButton.setOnClickListener { toggleExposure() }
        bannerAction.setOnClickListener { onBannerAction() }
        rotateButton.setOnClickListener { onRotateClick() }

        findViewById<View>(R.id.btnSave).setOnClickListener { closeEditor(save = true) }
        findViewById<View>(R.id.btnCancel).setOnClickListener { closeEditor(save = false) }
        btnDelete.setOnClickListener { confirmDelete() }
        onBackPressedDispatcher.addCallback(this, backCallback)

        shutterSound.load(MediaActionSound.SHUTTER_CLICK)

        pro = ProManager(this) { onProChanged() }
        pro.start()

        rebuildChips()
        applyFilter(store.selected())
        refreshSeriesButton()
        refreshExpoButton()
        refreshCropPreview()
        updateStatus()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        pro.refresh() // un achat a pu changer d'état pendant que l'appli était fermée
    }

    override fun onStop() {
        setArmed(false)
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voice.destroy()
        pro.end()
        ioExecutor.shutdown()
        thumbExecutor.shutdown()
        analysisExecutor.shutdown()
        shutterSound.release()
        super.onDestroy()
    }

    /** Boutons de volume = déclencheur manuel, quel que soit le mode. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && editing == null) {
            if (event.repeatCount == 0) takePhoto()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---------------------------------------------------------------- habillage

    /** Noir et or, icônes, bague d'objectif au-dessus des profils. */
    private fun applySkin() {
        root.setBackgroundColor(skin.bg)
        editorPanel.setBackgroundColor(skin.panel)
        skin.icon(coverButton)
        skin.row(seriesButton)
        skin.icon(expoButton)
        skin.icon(settingsButton)
        skin.icon(modeButton)
        skin.status(statusLine)
        shutter.background = skin.shutter()
        skin.thumb(thumb)
        skin.icon(rotateButton, Skin.Kind.PRIMARY)
        skin.pill(zoomLabel)
        skin.body(zoomLabel, 13f)
        skin.pill(infoBanner)
        skin.body(infoBanner, 13.5f)
        skin.pill(coverBanner)
        skin.body(bannerText)
        bannerIcon.imageTintList = android.content.res.ColorStateList.valueOf(skin.gold)
        skin.icon(bannerAction)
        cropOverlay.color = skin.gold
        skin.icon(btnDelete, Skin.Kind.DANGER)
        skin.icon(findViewById(R.id.btnCancel))
        skin.icon(findViewById(R.id.btnSave), Skin.Kind.PRIMARY)

        // Bague d'objectif au-dessus des profils : on la tourne pour changer de profil.
        lensRing = LensRingView(this, skin.gold, skin.ringFace)
        lensRing.onPick = { i ->
            store.all().getOrNull(i)?.let { if (it.id != store.selectedId) selectProfile(it) }
        }
        controls.addView(lensRing, 0, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(4) })
    }

    /** Boîte de dialogue ouverte avec l'habillage de l'appli. */
    private fun AlertDialog.Builder.showSkinned(): AlertDialog = show().also { skin.dialog(it) }

    // ---------------------------------------------------------------- caméra

    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val ratio43 = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val previewBuilder = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio43).build())
                // Exposition choisie par la caméra à chaque image : c'est elle qu'on fige au blocage.
                Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(
                    object : CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureCompleted(
                            session: CameraCaptureSession,
                            request: CaptureRequest,
                            result: TotalCaptureResult,
                        ) {
                            result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { measuredTimeNs = it }
                            result.get(CaptureResult.SENSOR_SENSITIVITY)?.let { measuredIso = it }
                        }
                    }
                )
                val preview = previewBuilder.build()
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

                // Petite image (640x480) analysée en continu : détection d'image nette et aperçu du recadrage.
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(640, 480),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                )
                            )
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { image -> analyze(image) }

                provider.unbindAll()
                camera = try {
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                        .also { hasAnalysis = true }
                } catch (e: Exception) {
                    // Combinaison refusée par l'appareil : on se passe de l'analyse.
                    provider.unbindAll()
                    hasAnalysis = false
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }
                imageCapture = capture
                camera?.let { cam ->
                    val info = Camera2CameraInfo.from(cam.cameraInfo)
                    val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    manualSensor = caps?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
                    timeRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                }
                applyWb(currentWb())
            } catch (e: Exception) {
                toast(R.string.err_camera_detail, e.message.orEmpty())
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun applyWb(wb: Wb) {
        activeWb = wb
        applyCameraOptions()
    }

    /** Balance des blancs du profil + exposition (automatique, ou bloquée pour la série). */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun applyCameraOptions() {
        val cam = camera ?: return
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val available = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
        val wb = activeWb.mode
        val mode = if (available == null || available.contains(wb)) wb else CameraMetadata.CONTROL_AWB_MODE_AUTO
        val builder = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, mode)
        val lock = activeExposure()
        if (lock != null && lock.manual && manualSensor) {
            val (t, iso) = effectiveExposure(lock)
            builder
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, t)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                .setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, max(t, ExposureMath.FRAME_NS))
        } else if (lock != null) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(builder.build())
        if (lock == null) applyCompensation(settings.expComp)
    }

    /** Correction d'exposition en mode automatique, en tiers d'IL. */
    private fun applyCompensation(thirds: Int) {
        val cam = camera ?: return
        val state = cam.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val step = state.exposureCompensationStep.toFloat()
        if (step <= 0f) return
        val index = ((thirds / 3f) / step).roundToInt()
        cam.cameraControl.setExposureCompensationIndex(index.coerceIn(state.exposureCompensationRange.lower, state.exposureCompensationRange.upper))
    }

    /** Temps de pose et ISO envoyés à la caméra pour une exposition bloquée, correction comprise. */
    private fun effectiveExposure(lock: ExposureLock): Pair<Long, Int> {
        val tr = timeRange
        val ir = isoRange
        return ExposureMath.effective(
            lock.timeNs, lock.iso, settings.expComp - lock.comp,
            tr?.lower ?: 1_000L, tr?.upper ?: 1_000_000_000L,
            ir?.lower ?: 25, ir?.upper ?: 6400,
        )
    }

    /** Exposition bloquée de la série en cours, sinon le réglage hors série. */
    private fun currentExposure(): ExposureLock? {
        val s = seriesStore.current()
        return if (s != null) s.exposure else settings.exposure
    }

    /** La pochette (objet éclairé de face) reste toujours en exposition automatique. */
    private fun activeExposure(): ExposureLock? = if (coverPending) null else currentExposure()

    private fun setExposure(lock: ExposureLock?) {
        val s = seriesStore.current()
        if (s != null) {
            s.exposure = lock
            seriesStore.save()
        } else {
            settings.exposure = lock
        }
        applyCameraOptions()
        refreshExpoButton()
    }

    private fun toggleExposure() {
        if (currentExposure() != null) {
            setExposure(null)
            toast(R.string.info_expo_auto)
        } else {
            lockExposureNow(quiet = false)
        }
    }

    /** Fige l'exposition actuelle ; renvoie false si la caméra n'a pas encore de mesure. */
    private fun lockExposureNow(quiet: Boolean): Boolean {
        if (camera == null) {
            if (!quiet) toast(R.string.err_camera)
            return false
        }
        if (coverPending) {
            if (!quiet) toast(R.string.info_expo_cover)
            return false
        }
        val lock = if (manualSensor) {
            val t = measuredTimeNs
            val iso = measuredIso
            if (t <= 0L || iso <= 0) {
                if (!quiet) toast(R.string.info_expo_wait)
                return false
            }
            ExposureLock(t, iso, settings.expComp)
        } else {
            ExposureLock(0L, 0, settings.expComp)
        }
        setExposure(lock)
        if (!quiet) {
            toast(
                if (lock.manual) getString(R.string.info_expo_locked_values, ExposureMath.describe(lock.timeNs, lock.iso))
                else getString(R.string.info_expo_locked)
            )
        }
        return true
    }

    private fun refreshExpoButton() {
        val locked = currentExposure() != null
        expoButton.setImageResource(if (locked) R.drawable.ic_lock else R.drawable.ic_brightness_auto)
        expoButton.isActivated = locked
        expoButton.contentDescription = getString(if (locked) R.string.cd_exposure_locked else R.string.cd_exposure)
    }

    private fun currentWb(): Wb = if (coverPending) Wb.AUTO else currentProfile().wb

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
                focusPoint = null
                camera?.cameraControl?.cancelFocusAndMetering()
                toast(R.string.info_autofocus)
            }
        })
        previewView.setOnTouchListener { v, event ->
            scale.onTouchEvent(event)
            if (!scale.isInProgress) taps.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
    }

    /**
     * Touche = mise au point (et mesure de lumière si l'exposition est automatique) à cet endroit,
     * verrouillées (pratique pour une bande de négatifs).
     */
    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        focusPoint = floatArrayOf(x, y)
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val flags = if (activeExposure() != null) {
            FocusMeteringAction.FLAG_AF
        } else {
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        }
        val action = FocusMeteringAction.Builder(point, flags)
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
        zoomLabel.text = String.format(Locale.getDefault(), "%.1f×", ratio)
        zoomLabel.animate().cancel()
        zoomLabel.alpha = 1f
        zoomLabel.animate().alpha(0f).setStartDelay(900).setDuration(300).start()
    }

    // ---------------------------------------------------------------- analyse en continu

    /** Thread d'analyse : petite image de luminance → détection d'image nette et cadre de recadrage. */
    private fun analyze(image: ImageProxy) {
        try {
            val needSharp = sharp.state != SharpDetector.State.IDLE
            val now = SystemClock.elapsedRealtime()
            val needCrop = cropPreviewOn && now - lastCropAt > 150
            if (!needSharp && !needCrop) return
            val grid = lumaGrid(image)
            if (needSharp && sharp.process(grid.lum, now)) runOnUiThread { onSharpShot() }
            if (needCrop) {
                lastCropAt = now
                val r = AutoCrop.detect(grid.lum, grid.w, grid.h)
                runOnUiThread { updateCropOverlay(r) }
            }
        } catch (e: Exception) {
            // une trame ratée n'a pas d'importance
        } finally {
            image.close()
        }
    }

    private class Grid(val lum: IntArray, val w: Int, val h: Int)

    /** Luminance moyennée par blocs (~160x120), tournée dans le sens de l'aperçu. */
    private fun lumaGrid(image: ImageProxy): Grid {
        val plane = image.planes[0]
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = image.width
        val h = image.height
        val sw = if (w >= h) 160 else 120
        val sh = if (w >= h) 120 else 160
        val bw = max(1, w / sw)
        val bh = max(1, h / sh)
        val src = IntArray(sw * sh)
        for (gy in 0 until sh) {
            val y0 = gy * bh
            for (gx in 0 until sw) {
                val x0 = gx * bw
                var sum = 0
                var cnt = 0
                var yy = y0
                while (yy < y0 + bh) {
                    var xx = x0
                    val row = yy * rowStride
                    while (xx < x0 + bw) {
                        sum += buf.get(row + xx * pixelStride).toInt() and 0xFF
                        cnt++
                        xx += 2
                    }
                    yy += 2
                }
                src[gy * sw + gx] = if (cnt > 0) sum / cnt else 0
            }
        }
        return rotateGrid(src, sw, sh, image.imageInfo.rotationDegrees)
    }

    private fun rotateGrid(src: IntArray, w: Int, h: Int, degrees: Int): Grid {
        return when (degrees) {
            90 -> {
                val dst = IntArray(src.size)
                for (y in 0 until h) for (x in 0 until w) dst[x * h + (h - 1 - y)] = src[y * w + x]
                Grid(dst, h, w)
            }
            180 -> Grid(IntArray(src.size) { src[src.size - 1 - it] }, w, h)
            270 -> {
                val dst = IntArray(src.size)
                for (y in 0 until h) for (x in 0 until w) dst[(w - 1 - x) * h + y] = src[y * w + x]
                Grid(dst, h, w)
            }
            else -> Grid(src, w, h)
        }
    }

    private fun updateCropOverlay(r: FloatArray?) {
        if (!cropPreviewOn) {
            cropOverlay.rect = null
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (r == null) {
            if (now - lastCropSeen > 600) cropOverlay.rect = null
            return
        }
        lastCropSeen = now
        val m = AutoCrop.withMargin(r, settings.cropMarginPct)
        val old = cropOverlay.rect
        cropOverlay.rect = if (old == null) m else FloatArray(4) { old[it] * 0.6f + m[it] * 0.4f }
    }

    private fun refreshCropPreview() {
        cropPreviewOn = settings.autoCrop && editing == null && !coverPending
        if (!cropPreviewOn) cropOverlay.rect = null
    }

    // ---------------------------------------------------------------- déclenchement auto

    private fun setArmed(on: Boolean) {
        if (on) {
            if (settings.mode == TriggerMode.MANUAL || coverPending || editing != null) return
            if (isLocked(settings.mode)) {
                showProDialog()
                return
            }
            if (settings.mode == TriggerMode.SHARP && !hasAnalysis) {
                toast(R.string.err_sharp_unavailable)
                return
            }
            if (settings.mode == TriggerMode.VOICE &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingArm = true
                requestMic.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
        }
        armed = on
        shutter.isActivated = on
        handler.removeCallbacks(tick)
        sharp.disarm()
        voice.stop()
        if (on) {
            when (settings.mode) {
                TriggerMode.INTERVAL -> nextShotAt = SystemClock.elapsedRealtime() + settings.intervalSec * 1000L
                TriggerMode.SHARP -> {
                    sharp.stableMs = settings.stableMs.toLong()
                    sharp.arm()
                }
                TriggerMode.VOICE -> voice.start()
                TriggerMode.MANUAL -> Unit
            }
            handler.post(tick)
        }
        updateStatus()
    }

    private fun onTick() {
        if (!armed) return
        if (settings.mode == TriggerMode.INTERVAL && SystemClock.elapsedRealtime() >= nextShotAt) {
            if (takePhoto()) nextShotAt = SystemClock.elapsedRealtime() + settings.intervalSec * 1000L
        }
        updateStatus()
        handler.postDelayed(tick, 200)
    }

    /** Image stable détectée : mise au point puis photo. */
    private fun onSharpShot() {
        val cam = camera
        if (!armed || settings.mode != TriggerMode.SHARP || busy || coverPending || cam == null) {
            sharp.shotCancelled()
            return
        }
        val p = focusPoint ?: floatArrayOf(previewView.width / 2f, previewView.height / 2f)
        val point = previewView.meteringPointFactory.createPoint(p[0], p[1])
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).disableAutoCancel().build()
        val future = cam.cameraControl.startFocusAndMetering(action)
        future.addListener({
            if (!armed || settings.mode != TriggerMode.SHARP || !takePhoto()) sharp.shotCancelled()
        }, ContextCompat.getMainExecutor(this))
    }

    // Icônes affichées (pour ne les recréer que quand elles changent : l'état est rafraîchi 5 fois par seconde)
    private var shownModeKey = ""
    private var shownStatusIcon = 0

    private fun updateStatus() {
        val locked = isLocked(settings.mode)
        val modeKey = "${settings.mode}-$locked"
        if (modeKey != shownModeKey) {
            shownModeKey = modeKey
            val icon = drawable(settings.mode.icon)
            modeButton.setImageDrawable(if (locked) skin.withLock(icon, drawable(R.drawable.ic_lock)) else icon)
            modeButton.contentDescription = getString(settings.mode.title)
        }
        val remaining = ceil((nextShotAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L) / 1000.0).toInt()
        val text: String? = when {
            coverPending || retakeIndex != null -> null // le bandeau le dit déjà
            settings.mode == TriggerMode.MANUAL -> null
            locked -> getString(R.string.status_pro, getString(settings.mode.title))
            !armed -> if (settings.mode == TriggerMode.INTERVAL) {
                getString(R.string.status_interval_ready, settings.intervalSec)
            } else {
                getString(R.string.status_ready)
            }
            settings.mode == TriggerMode.INTERVAL -> getString(R.string.status_interval_next, remaining)
            settings.mode == TriggerMode.VOICE -> getString(R.string.status_voice)
            else -> when (sharp.state) {
                SharpDetector.State.WAIT_CHANGE -> getString(R.string.status_sharp_next)
                SharpDetector.State.WAIT_STABLE -> getString(R.string.status_sharp_hold)
                SharpDetector.State.SHOOTING -> getString(R.string.status_sharp_shoot)
                SharpDetector.State.IDLE -> getString(R.string.status_stopped)
            }
        }
        statusLine.text = text.orEmpty()
        val iconRes = if (text == null) 0 else if (locked) R.drawable.ic_lock else settings.mode.icon
        if (iconRes != shownStatusIcon) {
            shownStatusIcon = iconRes
            statusLine.setCompoundDrawablesRelative(if (iconRes == 0) null else smallIcon(iconRes), null, null, null)
        }
        statusLine.visibility = if (text == null) View.GONE else View.VISIBLE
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
        seriesStore.current()?.let {
            it.profileId = p.id
            seriesStore.save()
        }
        if (!coverPending) applyProfile(p)
        for (i in 0 until profileRow.childCount) {
            val chip = profileRow.getChildAt(i)
            chip.isSelected = chip.tag == p.id
        }
        refreshChipIcons()
        lensRing.moveTo(store.all().indexOfFirst { it.id == p.id }, animate = true)
        profileRow.findViewWithTag<View>(p.id)?.let { chip ->
            profileScroll.smoothScrollTo(max(0, chip.left - (profileScroll.width - chip.width) / 2), 0)
        }
        // Une fois : dire qu'on retouche le profil en le touchant à nouveau (crayon)
        if (p.editable && !settings.editHintShown) {
            settings.editHintShown = true
            toast(R.string.hint_edit_profile)
        }
    }

    private fun rebuildChips() {
        profileRow.removeAllViews()
        for (p in store.all()) {
            val chip = makeChip(p.name)
            chip.tag = p.id
            chip.isSelected = p.id == store.selectedId
            // Profil perso déjà choisi : un nouvel appui (sur le crayon) l'ouvre.
            chip.setOnClickListener {
                if (p.editable && p.id == store.selectedId) openEditor(p.copyAs(), p) else selectProfile(p)
            }
            if (p.editable) {
                chip.setOnLongClickListener {
                    openEditor(p.copyAs(), p)
                    true
                }
            }
            profileRow.addView(chip)
        }
        refreshChipIcons()
        lensRing.count = store.all().size
        lensRing.moveTo(max(0, store.all().indexOfFirst { it.id == store.selectedId }), animate = false)
        val plus = makeChip("+")
        plus.contentDescription = getString(R.string.cd_new_profile)
        if (!canAddCustom()) plus.setCompoundDrawablesRelative(null, null, smallIcon(R.drawable.ic_lock, 14), null)
        plus.setOnClickListener {
            if (canAddCustom()) {
                val src = store.selected()
                openEditor(src.copyAs(store.newId(), getString(R.string.profile_new_name, store.customs.size + 1), false), null)
            } else {
                showProDialog()
            }
        }
        profileRow.addView(plus)
    }

    /** Crayon sur le profil choisi quand il est modifiable (Normal et Inversé ne le sont pas). */
    private fun refreshChipIcons() {
        for (i in 0 until profileRow.childCount) {
            val chip = profileRow.getChildAt(i) as? TextView ?: continue
            val p = (chip.tag as? String)?.let { store.find(it) } ?: continue
            val pencil = if (p.editable && p.id == store.selectedId) smallIcon(R.drawable.ic_edit, 14) else null
            chip.setCompoundDrawablesRelative(null, null, pencil, null)
        }
    }

    private fun makeChip(label: String): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        skin.chip(this)
    }


    // ---------------------------------------------------------------- éditeur de profil

    private fun openEditor(working: Profile, target: Profile?) {
        setArmed(false)
        if (coverPending) endCover()
        editing = working
        editingTarget = target
        buildEditor(working)
        controls.visibility = View.GONE
        editorPanel.visibility = View.VISIBLE
        btnDelete.visibility = if (target != null) View.VISIBLE else View.GONE
        reticle.visibility = View.VISIBLE
        backCallback.isEnabled = true
        refreshCropPreview()
        applyProfile(working)
    }

    private fun closeEditor(save: Boolean) {
        val w = editing ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        var selectId: String? = null
        if (save) {
            if (w.name.isBlank()) w.name = getString(R.string.profile_unnamed)
            val target = editingTarget
            if (target == null) {
                if (!canAddCustom()) {
                    showProDialog()
                    return
                }
                store.customs += w
                selectId = w.id
            } else {
                target.name = w.name
                target.setFrom(w)
                selectId = target.id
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
        val id = selectId
        val chosen = if (id != null) store.find(id) else null
        if (chosen != null) selectProfile(chosen) else applyProfile(store.selected())
        refreshCropPreview()
    }

    private fun confirmDelete() {
        val target = editingTarget ?: return
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.confirm_delete_profile, target.name))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                store.customs.remove(target)
                store.saveProfiles()
                if (store.selectedId == target.id) store.select(Presets.DEFAULT_ID)
                closeEditor(save = false)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
    }

    private fun live() {
        editing?.let { applyFilter(it) }
    }

    private fun buildEditor(w: Profile) {
        editorContent.removeAllViews()
        editorRefreshers.clear()

        // Nom, inversion, balance des blancs
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val name = EditText(this).apply {
            skin.edit(this)
            setText(w.name)
            hint = getString(R.string.hint_profile_name)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    w.name = s?.toString()?.trim().orEmpty()
                }
            })
        }
        top.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val invert = iconButton(R.drawable.ic_invert_colors, R.string.cd_invert) {}
        invert.isActivated = w.invert
        invert.setOnClickListener {
            w.invert = !w.invert
            invert.isActivated = w.invert
            live()
        }
        editorRefreshers += { invert.isActivated = w.invert }
        top.addView(invert, square(48, start = 8))
        val wb = iconButton(w.wb.icon, R.string.cd_wb) {}
        wb.setOnClickListener {
            w.wb = w.wb.next()
            wb.setImageResource(w.wb.icon)
            applyWb(w.wb)
            toast(w.wb.title)
        }
        top.addView(wb, square(48, start = 6))
        editorContent.addView(top)

        // Curseurs : icône (touchée = valeur par défaut), barre, valeur
        val c = editorContent
        editorRefreshers += iconSlider(c, drawable(R.drawable.ic_exposure), R.string.cd_exposure_value, -2f, 2f, 400, 0f,
            { w.exposure }, { w.exposure = it }, { String.format(Locale.US, "%+.1f", it) }) { live() }
        editorRefreshers += iconSlider(c, drawable(R.drawable.ic_contrast), R.string.cd_contrast, 0.5f, 2f, 300, 1f,
            { w.contrast }, { w.contrast = it }, { fmt2(it) }) { live() }
        editorRefreshers += iconSlider(c, drawable(R.drawable.ic_water_drop), R.string.cd_saturation, 0f, 2f, 400, 1f,
            { w.saturation }, { w.saturation = it }, { fmt2(it) }) { live() }
        editorRefreshers += iconSlider(c, dot(0xFFE53935.toInt()), R.string.cd_red, 0.5f, 1.5f, 200, 1f,
            { w.red }, { w.red = it }, { fmt2(it) }, tint = false) { live() }
        editorRefreshers += iconSlider(c, dot(0xFF43A047.toInt()), R.string.cd_green, 0.5f, 1.5f, 200, 1f,
            { w.green }, { w.green = it }, { fmt2(it) }, tint = false) { live() }
        editorRefreshers += iconSlider(c, dot(0xFF1E88E5.toInt()), R.string.cd_blue, 0.5f, 1.5f, 200, 1f,
            { w.blue }, { w.blue = it }, { fmt2(it) }, tint = false) { live() }

        // Calibration : pipette sur le support, niveaux auto, remise à zéro
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tools.addView(iconButton(R.drawable.ic_colorize, R.string.cd_pipette) { pickBase() }, weightedH(48))
        tools.addView(smallButton(getString(R.string.action_auto)) { autoLevels() }, weightedH(48, start = 8))
        tools.addView(iconButton(R.drawable.ic_restart_alt, R.string.cd_reset) {
            w.resetAdjustments()
            editorRefreshers.forEach { it() }
            live()
        }, weightedH(48, start = 8))
        editorContent.addView(tools, fullWidth(top = 14))
        editorContent.addView(helpText(getString(R.string.help_editor)), fullWidth(top = 10))
    }

    /** Petit disque de couleur (curseurs rouge, vert, bleu). */
    private fun dot(color: Int): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setSize(dp(14), dp(14))
    }

    /**
     * Curseur sur une ligne : icône (la toucher remet la valeur par défaut), barre, valeur.
     * Renvoie la fonction qui le resynchronise avec la valeur.
     */
    private fun iconSlider(
        parent: LinearLayout,
        icon: Drawable,
        description: Int,
        from: Float,
        to: Float,
        steps: Int,
        default: Float?,
        get: () -> Float,
        set: (Float) -> Unit,
        format: (Float) -> String,
        tint: Boolean = true,
        onChange: () -> Unit,
    ): () -> Unit {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val img = ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = getString(description)
            if (tint) imageTintList = android.content.res.ColorStateList.valueOf(skin.text)
        }
        val bar = SeekBar(this).apply { max = steps }
        skin.slider(bar)
        val value = TextView(this).apply {
            gravity = Gravity.END
            skin.value(this)
        }
        row.addView(img, LinearLayout.LayoutParams(dp(32), dp(36)))
        row.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(value, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))

        fun toProgress(v: Float) = (((v - from) / (to - from)) * steps).roundToInt().coerceIn(0, steps)
        fun fromProgress(p: Int) = from + (to - from) * p / steps
        fun refresh() {
            value.text = format(get())
            bar.progress = toProgress(get())
        }

        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                set(fromProgress(progress))
                value.text = format(get())
                onChange()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
        if (default != null) {
            img.setOnClickListener {
                set(default)
                refresh()
                onChange()
            }
        }
        refresh()
        parent.addView(row, fullWidth())
        return { refresh() }
    }

    /** Lit la couleur moyenne sous le carré central (image brute, avant filtre) = couleur du support du film. */
    private fun pickBase() {
        val w = editing ?: return
        val bmp = previewView.bitmap ?: return toast(R.string.err_preview)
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
        if (n == 0) return toast(R.string.err_preview)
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
        // La mesure du support n'est juste qu'à cette exposition : on la fige.
        val locked = currentExposure() != null || lockExposureNow(quiet = true)
        toast(if (locked) R.string.info_base_locked else R.string.info_base)
    }

    /** Étire chaque canal entre ses valeurs mini et maxi (0,2 % / 99,8 %) sur l'image visible. */
    private fun autoLevels() {
        val w = editing ?: return
        val bmp = previewView.bitmap ?: return toast(R.string.err_preview)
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
        if (n < 500) return toast(R.string.err_auto_not_enough)

        val lo = FloatArray(3)
        val hi = FloatArray(3)
        for (k in 0..2) {
            val sorted = vals[k].copyOf(n).also { it.sort() }
            lo[k] = sorted[(n * 0.002f).toInt()]
            hi[k] = sorted[min(n - 1, (n * 0.998f).toInt())]
            if (hi[k] - lo[k] < 0.05f) return toast(R.string.err_auto_flat)
        }
        w.lo = lo
        w.hi = hi
        live()
        toast(R.string.info_levels)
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

    // ---------------------------------------------------------------- réglages

    private fun openSettings() {
        setArmed(false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(12))
        }

        // Déclenchement : une icône par mode, et le seul réglage utile du mode choisi
        val modes = TriggerMode.entries
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modeButtons = modes.mapIndexed { i, mode ->
            iconButton(mode.icon, mode.title) {}.also { modeRow.addView(it, weightedH(52, start = if (i == 0) 0 else 6)) }
        }
        box.addView(modeRow, fullWidth(top = 8))
        val modeName = TextView(this).apply {
            gravity = Gravity.CENTER
            skin.status(this)
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(modeName, fullWidth())
        val intervalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        iconSlider(intervalBox, drawable(R.drawable.ic_timer), R.string.cd_interval, 1f, 30f, 29, null,
            { settings.intervalSec.toFloat() }, { settings.intervalSec = it.roundToInt() },
            { "${it.roundToInt()} s" }) {}
        val sharpBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        iconSlider(sharpBox, drawable(R.drawable.ic_hourglass_empty), R.string.cd_stable, 0.3f, 3f, 27, null,
            { settings.stableMs / 1000f }, { settings.stableMs = (it * 1000).roundToInt() },
            { String.format(Locale.US, "%.1f s", it) }) {}
        box.addView(intervalBox, fullWidth())
        box.addView(sharpBox, fullWidth())

        fun refreshModes() {
            modeButtons.forEachIndexed { i, b ->
                val m = modes[i]
                b.isSelected = settings.mode == m
                b.setImageDrawable(if (isLocked(m)) skin.withLock(drawable(m.icon), drawable(R.drawable.ic_lock)) else drawable(m.icon))
            }
            val name = getString(settings.mode.title)
            modeName.text = when {
                isLocked(settings.mode) -> getString(R.string.mode_pro, name)
                settings.mode == TriggerMode.VOICE -> getString(R.string.mode_voice_hint, name)
                else -> name
            }
            intervalBox.visibility = if (settings.mode == TriggerMode.INTERVAL) View.VISIBLE else View.GONE
            sharpBox.visibility = if (settings.mode == TriggerMode.SHARP) View.VISIBLE else View.GONE
        }
        modeButtons.forEachIndexed { i, b ->
            b.setOnClickListener {
                settings.mode = modes[i]
                refreshModes()
            }
        }
        refreshModes()

        box.addView(divider())

        // Recadrage automatique + marge
        val marginBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(settingRow(R.drawable.ic_crop, R.string.set_autocrop, settings.autoCrop) { on ->
            settings.autoCrop = on
            marginBox.visibility = if (on) View.VISIBLE else View.GONE
        })
        iconSlider(marginBox, drawable(R.drawable.ic_crop_free), R.string.cd_margin, -5f, 10f, 30, 0f,
            { settings.cropMarginPct }, { settings.cropMarginPct = it },
            { String.format(Locale.US, "%+.1f %%", it) }) {}
        marginBox.visibility = if (settings.autoCrop) View.VISIBLE else View.GONE
        box.addView(marginBox, fullWidth())

        // Garder le négatif (sert aux retouches)
        box.addView(settingRow(R.drawable.ic_invert_colors, R.string.set_keep_negative, settings.saveNegative) { on ->
            settings.saveNegative = on
        })

        // Exposition bloquée + correction
        lateinit var expoSwitch: SwitchCompat
        val expoRow = settingRow(R.drawable.ic_lock, R.string.set_lock_exposure, currentExposure() != null) { on ->
            if (on == (currentExposure() != null)) return@settingRow
            if (on) {
                if (!lockExposureNow(quiet = true)) expoSwitch.isChecked = false
            } else {
                setExposure(null)
            }
        }
        expoSwitch = expoRow.getChildAt(expoRow.childCount - 1) as SwitchCompat
        box.addView(expoRow)
        iconSlider(box, drawable(R.drawable.ic_exposure), R.string.cd_exposure_value, -2f, 2f, 12, 0f,
            { settings.expComp / 3f }, { settings.expComp = (it * 3).roundToInt() },
            { String.format(Locale.US, "%+.1f", it) }) { applyCameraOptions() }

        box.addView(divider())

        // Pro
        if (pro.isPro) {
            box.addView(TextView(this).apply {
                text = getString(R.string.pro_active)
                skin.status(this)
                setCompoundDrawablesRelative(smallIcon(R.drawable.ic_workspace_premium), null, null, null)
                setPadding(0, dp(10), 0, dp(4))
            }, fullWidth())
        } else {
            box.addView(smallButton(
                pro.price?.let { getString(R.string.pro_buy_price, it) } ?: getString(R.string.pro_buy),
                Skin.Kind.PRIMARY,
            ) { showProDialog() }.apply {
                setCompoundDrawablesRelative(smallIcon(R.drawable.ic_workspace_premium, 18), null, null, null)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(skin.onGold)
                compoundDrawablePadding = dp(8)
            }, fullWidth(top = 8))
        }
        if (pro.isDebugBuild) {
            box.addView(SwitchCompat(this).apply {
                skin.compound(this)
                text = getString(R.string.set_simulate_free)
                isChecked = pro.simulateFree
                setOnCheckedChangeListener { _, checked ->
                    pro.simulateFree = checked
                    refreshModes()
                }
            }, fullWidth(top = 6))
        }

        // Conseils de prise de vue (en anglais)
        box.addView(TextView(this).apply {
            text = getString(R.string.tips)
            skin.help(this)
            setCompoundDrawablesRelative(smallIcon(R.drawable.ic_lightbulb), null, null, null)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(skin.gold)
            compoundDrawablePadding = dp(10)
            setPadding(0, dp(14), 0, 0)
        }, fullWidth())

        AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener {
                refreshCropPreview()
                refreshExpoButton()
                updateStatus()
            }
            .showSkinned()
    }

    /** Ligne de réglage : icône or, libellé court, interrupteur. */
    private fun settingRow(icon: Int, label: Int, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        row.addView(ImageView(this).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(skin.gold)
            scaleType = ImageView.ScaleType.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(32), dp(36)))
        val sw = SwitchCompat(this).apply {
            skin.compound(this)
            text = getString(label)
            isChecked = checked
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        row.addView(sw, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) })
        return row
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(0x1FFFFFFF)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = dp(14)
            bottomMargin = dp(4)
        }
    }

    // ---------------------------------------------------------------- version Pro

    /** Minuteur, image nette et voix sont réservés à Pro. */
    private fun isLocked(mode: TriggerMode): Boolean = mode != TriggerMode.MANUAL && !pro.isPro

    private fun canAddCustom(): Boolean = pro.isPro || store.customs.size < FREE_PROFILES

    private fun onProChanged() {
        if (isDestroyed) return
        if (armed && isLocked(settings.mode)) setArmed(false)
        if (editing == null) rebuildChips()
        updateStatus()
    }

    private fun showProDialog() {
        val price = pro.price
        AlertDialog.Builder(this)
            .setTitle(R.string.pro_title)
            .setMessage(R.string.pro_message)
            .setPositiveButton(if (price != null) getString(R.string.pro_buy_price, price) else getString(R.string.pro_buy)) { _, _ ->
                if (!pro.buy()) toast(R.string.err_pro_store)
            }
            .setNegativeButton(R.string.action_later, null)
            .showSkinned()
    }


    // ---------------------------------------------------------------- séries

    private fun refreshSeriesButton() {
        val s = seriesStore.current()
        seriesButton.text = if (s == null) {
            getString(R.string.series_none)
        } else {
            skin.nameAndCount(s.name, s.count.toString(), gold = true)
        }
        refreshCoverButton()
    }

    /** Pochette de la série en cours (miniature), ou icône pour la photographier. */
    private fun refreshCoverButton() {
        val s = seriesStore.current()
        coverButton.alpha = if (s == null) 0.4f else 1f
        fun showIcon() {
            coverButton.scaleType = ImageView.ScaleType.CENTER
            coverButton.imageTintList = skin.states(skin.text)
            coverButton.setImageResource(R.drawable.ic_add_photo_alternate)
        }
        if (s == null || !s.hasCover) return showIcon()
        val id = s.id
        val name = "${s.folder}_pochette.jpg"
        val path = s.relativePath
        fun show(bmp: Bitmap?) {
            if (isDestroyed || seriesStore.current()?.id != id) return
            if (bmp == null) return showIcon()
            coverButton.imageTintList = null
            coverButton.scaleType = ImageView.ScaleType.CENTER_CROP
            coverButton.setImageBitmap(bmp)
        }
        thumbExecutor.execute {
            val uri = runCatching { Media.find(this, path, name) }.getOrNull()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (uri == null) return@runOnUiThread show(null)
                // Miniature refaite par l'appli (thread principal), sinon celle de la galerie
                freshThumbs[uri]?.let { return@runOnUiThread show(it) }
                thumbExecutor.execute {
                    val b = runCatching { contentResolver.loadThumbnail(uri, Size(160, 160), null) }.getOrNull()
                    runOnUiThread { show(b) }
                }
            }
        }
    }

    /** Rotation et miroir appliqués aux prochaines vues : ceux de la série, sinon le réglage général. */
    private fun currentRotation(): Int = seriesStore.current()?.rotation ?: settings.rotation

    private fun currentMirror(): Boolean = seriesStore.current()?.mirror ?: settings.mirror

    private fun rememberRotation(degrees: Int) {
        val s = seriesStore.current()
        if (s != null) {
            s.rotation = ((degrees % 360) + 360) % 360
            seriesStore.save()
        } else {
            settings.rotation = degrees
        }
    }

    private fun toggleMirror() {
        val on = !currentMirror()
        val s = seriesStore.current()
        if (s != null) {
            s.mirror = on
            seriesStore.save()
        } else {
            settings.mirror = on
        }
        toast(if (on) R.string.info_mirror_on else R.string.info_mirror_off)
    }

    private fun openSeriesMenu() {
        setArmed(false)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(8))
        }
        val current = seriesStore.current()
        val dialog = AlertDialog.Builder(this)
            .setTitle(current?.name ?: getString(R.string.series_title))
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton(R.string.series_new) { _, _ -> openNewSeries() }
            .setNegativeButton(R.string.action_close, null)
            .create()

        // Actions de la série en cours, en tuiles (4 par ligne)
        val tiles = mutableListOf<View>()
        fun tile(icon: Int, caption: Int, proOnly: Boolean = false, active: Boolean = false, run: () -> Unit) {
            val locked = proOnly && !pro.isPro
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(12), dp(2), dp(10))
                isClickable = true
                isFocusable = true
                isActivated = active
                contentDescription = getString(caption)
            }
            val img = ImageView(this).apply {
                setImageDrawable(if (locked) skin.withLock(drawable(icon), drawable(R.drawable.ic_lock)) else drawable(icon))
            }
            val text = TextView(this).apply {
                text = getString(caption)
                setSingleLine(true)
            }
            box.addView(img, LinearLayout.LayoutParams(dp(26), dp(26)))
            box.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            })
            skin.tile(box, img, text)
            box.setOnClickListener {
                dialog.dismiss()
                if (locked) showProDialog() else run()
            }
            tiles += box
        }
        if (current != null) {
            tile(R.drawable.ic_photo_library, R.string.tile_frames) { openReview(current) }
            tile(R.drawable.ic_share, R.string.tile_share) { shareSeries(current) }
            tile(R.drawable.ic_autorenew, R.string.tile_reprocess) { confirmReprocess(current, store.selected()) }
            tile(R.drawable.ic_grid_on, R.string.tile_sheet, proOnly = true) { makeContactSheet(current) }
            tile(R.drawable.ic_palette, R.string.tile_colors, proOnly = true) { rollColors(current) }
        }
        tile(R.drawable.ic_add_to_photos, R.string.tile_import, proOnly = true) {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        tile(R.drawable.ic_flip, R.string.tile_mirror, active = currentMirror()) { toggleMirror() }
        tiles.chunked(4).forEachIndexed { r, rowTiles ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until 4) {
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = dp(6)
                }
                row.addView(rowTiles.getOrNull(i) ?: View(this), lp)
            }
            list.addView(row, fullWidth(top = if (r == 0) 4 else 6))
        }

        // Séries (appui long : retirer de la liste)
        list.addView(divider())
        for (s in seriesStore.all.asReversed()) {
            list.addView(listRow(skin.nameAndCount(s.name, s.count.toString()), s.id == current?.id).apply {
                setOnClickListener {
                    dialog.dismiss()
                    switchSeries(s)
                }
                setOnLongClickListener {
                    dialog.dismiss()
                    confirmRemoveSeries(s)
                    true
                }
            })
        }
        list.addView(listRow(getString(R.string.series_none_row), current == null).apply {
            setOnClickListener {
                dialog.dismiss()
                switchSeries(null)
            }
        })
        dialog.show()
        skin.dialog(dialog)
    }

    private fun switchSeries(s: Series?) {
        if (coverPending) endCover()
        cancelRetake()
        seriesStore.select(s?.id)
        s?.profileId?.let { id -> store.find(id)?.let { selectProfile(it) } }
        applyCameraOptions() // exposition de la série
        refreshSeriesButton()
        refreshExpoButton()
    }

    private fun openNewSeries() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val name = EditText(this).apply {
            skin.edit(this)
            hint = getString(R.string.hint_series_name)
            setText(seriesStore.suggestName())
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            selectAll()
        }
        box.addView(name, fullWidth())
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.series_new)
            .setView(box)
            .setPositiveButton(R.string.action_create) { _, _ ->
                // La nouvelle série reprend l'orientation et l'exposition en cours (même support, même lumière).
                val rotation = currentRotation()
                val mirror = currentMirror()
                val exposure = currentExposure()
                val s = seriesStore.create(name.text.toString())
                s.rotation = rotation
                s.mirror = mirror
                s.exposure = exposure
                switchSeries(s)
                s.profileId = store.selectedId
                seriesStore.save()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        name.requestFocus()
    }

    private fun confirmRemoveSeries(s: Series) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.confirm_remove_series, s.name))
            .setPositiveButton(R.string.action_remove) { _, _ ->
                seriesStore.remove(s)
                refreshSeriesButton()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
    }

    // ---------------------------------------------------------------- pochette et reprise

    /** Bouton pochette en haut à gauche : la photographier (ou annuler). */
    private fun onCoverClick() {
        when {
            seriesStore.current() == null -> toast(R.string.info_cover_needs_series)
            coverPending -> endCover()
            else -> startCover()
        }
    }

    /** Prochaine photo = pochette : sans inversion, sans recadrage. */
    private fun startCover() {
        if (seriesStore.current() == null) return
        setArmed(false)
        cancelRetake()
        coverPending = true
        coverButton.isActivated = true
        showBanner(R.drawable.ic_add_photo_alternate, getString(R.string.banner_cover))
        applyFilter(store.presets.first { it.id == Presets.NORMAL_ID })
        applyWb(Wb.AUTO)
        refreshCropPreview()
        updateStatus()
    }

    private fun endCover() {
        if (!coverPending) return
        coverPending = false
        coverButton.isActivated = false
        coverBanner.visibility = View.GONE
        applyProfile(store.selected())
        refreshCropPreview()
        updateStatus()
    }

    /** Prochaine photo = remplace la vue [index] de la série en cours. */
    private fun startRetake(index: Int) {
        if (coverPending) endCover()
        setArmed(false)
        retakeIndex = index
        showBanner(R.drawable.ic_replay, String.format(Locale.US, "%02d", index))
        updateStatus()
    }

    private fun cancelRetake() {
        if (retakeIndex == null) return
        retakeIndex = null
        coverBanner.visibility = View.GONE
        updateStatus()
    }

    private fun showBanner(icon: Int, text: String) {
        bannerIcon.setImageResource(icon)
        bannerText.text = text
        coverBanner.visibility = View.VISIBLE
    }

    private fun onBannerAction() {
        if (coverPending) endCover() else cancelRetake()
    }

    // ---------------------------------------------------------------- revoir, partager

    private fun reviewLabel(item: Media.Item): String = when (item.kind) {
        Media.Kind.COVER -> getString(R.string.label_cover)
        Media.Kind.SHEET -> getString(R.string.label_sheet)
        else -> String.format(Locale.US, "%02d", item.index)
    }

    /** Grille des vues de la série : toucher une vue la retouche, appui long pour les autres actions. */
    private fun openReview(series: Series) {
        hideRotateButton(release = true) // la vue retouchée ne doit pas être réécrite par la flèche
        val items = Media.list(this, series.relativePath)
        val shown = items
            .filter { it.kind == Media.Kind.FRAME || it.kind == Media.Kind.COVER || it.kind == Media.Kind.SHEET }
            .sortedWith(compareBy({ if (it.kind == Media.Kind.FRAME) 1 else if (it.kind == Media.Kind.COVER) 0 else 2 }, { it.index }))
        if (shown.isEmpty()) return toast(R.string.info_no_frames)
        val frames = shown.filter { it.kind == Media.Kind.FRAME }
        val negatives = items.filter { it.kind == Media.Kind.NEGATIVE }.associateBy { it.index }
        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(dp(12), dp(4), dp(12), dp(8))
        }
        val cell = max(dp(60), (resources.displayMetrics.widthPixels - dp(120)) / 3)
        val dialog = AlertDialog.Builder(this)
            .setTitle("${series.name}  ${frames.size}")
            .setView(ScrollView(this).apply { addView(grid) })
            .setNegativeButton(R.string.action_close, null)
            .create()
        for (item in shown) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(3), dp(3), dp(3), dp(3))
                isClickable = true
                isFocusable = true
            }
            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFF1A1A1A.toInt())
            }
            box.addView(img, LinearLayout.LayoutParams(cell, cell))
            box.addView(TextView(this).apply {
                text = reviewLabel(item)
                gravity = Gravity.START
                skin.value(this)
                setTextColor(skin.gold)
                setPadding(0, dp(3), 0, 0)
            }, LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT))
            box.setOnClickListener {
                dialog.dismiss()
                if (item.kind == Media.Kind.FRAME) {
                    openRetouch(series, frames, negatives, frames.indexOf(item))
                } else {
                    reviewActions(series, item)
                }
            }
            box.setOnLongClickListener {
                dialog.dismiss()
                reviewActions(series, item)
                true
            }
            grid.addView(box)
            loadThumb(item.uri, img)
        }
        dialog.show()
        skin.dialog(dialog)
    }

    private fun loadThumb(uri: Uri, into: ImageView) {
        freshThumbs[uri]?.let {
            into.setImageBitmap(it)
            return
        }
        thumbExecutor.execute {
            val b = runCatching { contentResolver.loadThumbnail(uri, Size(320, 320), null) }.getOrNull()
            if (b != null) runOnUiThread { into.setImageBitmap(b) }
        }
    }

    private fun reviewActions(series: Series, item: Media.Item) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (item.kind == Media.Kind.FRAME) {
            actions += getString(R.string.action_edit) to {
                val items = Media.list(this, series.relativePath)
                val frames = items.filter { it.kind == Media.Kind.FRAME }.sortedBy { it.index }
                val negatives = items.filter { it.kind == Media.Kind.NEGATIVE }.associateBy { it.index }
                val i = frames.indexOfFirst { it.index == item.index }
                if (i >= 0) openRetouch(series, frames, negatives, i)
            }
        }
        actions += getString(R.string.action_view) to { openUri(item.uri) }
        actions += getString(R.string.action_rotate) to { rotateStored(series, item) }
        if (item.kind == Media.Kind.FRAME) actions += getString(R.string.action_retake) to { startRetake(item.index) }
        AlertDialog.Builder(this)
            .setTitle(reviewLabel(item))
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton(R.string.action_close, null)
            .showSkinned()
    }

    /**
     * Pivote une vue déjà enregistrée et son négatif s'il existe ; [turnEdit] = tourne aussi le cadre
     * mémorisé (la retouche s'en charge elle-même). [then] remplace le message de fin.
     */
    private fun rotateStored(series: Series, item: Media.Item, turnEdit: Boolean = true, then: (() -> Unit)? = null) {
        ioExecutor.execute {
            var negativeTurned = false
            val result = runCatching {
                Media.rotateFile(this, item.uri)
                if (item.kind == Media.Kind.FRAME) {
                    Media.list(this, series.relativePath)
                        .firstOrNull { it.kind == Media.Kind.NEGATIVE && it.index == item.index }
                        ?.let {
                            Media.rotateFile(this, it.uri)
                            negativeTurned = true
                        }
                }
                runCatching { Media.decode(this, item.uri, maxSide = 320) }.getOrNull()
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (negativeTurned && turnEdit) rotateEdit(series.id, item.index)
                result.onSuccess { t ->
                    freshThumbs.remove(item.uri)
                    if (t != null) freshThumbs[item.uri] = t
                    if (then == null) toast(R.string.info_rotated, reviewLabel(item))
                    then?.invoke()
                }.onFailure { toast(R.string.err_rotate, it.message.orEmpty()) }
            }
        }
    }

    // ---------------------------------------------------------------- retouche après coup

    /** Exécute [block] sur le thread principal une fois les écritures en attente terminées. */
    private fun whenWritten(block: () -> Unit) {
        if (ioExecutor.isShutdown) return
        ioExecutor.execute { runOnUiThread { if (!isDestroyed) block() } }
    }

    /**
     * Retouche plein écran des vues d'une série, une par une : cadre, redressement et profil
     * (à partir du négatif s'il a été enregistré). Les flèches, « Terminé » et le retour enregistrent.
     */
    private fun openRetouch(series: Series, frames: List<Media.Item>, negatives: Map<Int, Media.Item>, startAt: Int) {
        if (frames.isEmpty()) return
        val dialog = Dialog(this, R.style.Theme_Negatif)
        val rootBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(skin.bg)
        }
        ViewCompat.setOnApplyWindowInsetsListener(rootBox) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        var pos = startAt.coerceIn(0, frames.size - 1)
        var generation = 0
        var initial = FrameEdit.full()
        var crop = CropMath.FULL.copyOf()
        var angle = 0f
        var profileId: String? = null
        var fromNegative = false
        var after: (() -> Unit)? = { openReview(series) }

        val editor = CropEditView(this)
        val title = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            skin.caption(this)
        }
        val info = helpText("").apply { gravity = Gravity.CENTER }
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
        val sliderBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        val hideGrid = Runnable { editor.showGrid = false }

        fun current() = FrameEdit(crop.copyOf(), angle, profileId)

        fun matrixFor(id: String?): ColorMatrix = ColorMath.matrix(id?.let { store.find(it) } ?: store.selected())

        fun refreshChips() {
            for (i in 0 until chips.childCount) {
                val c = chips.getChildAt(i)
                c.isSelected = c.tag == profileId
            }
        }

        val angleRefresh = iconSlider(sliderBox, drawable(R.drawable.ic_straighten), R.string.cd_straighten, -10f, 10f, 400, 0f,
            { angle }, { angle = (it * 10f).roundToInt() / 10f },
            { String.format(Locale.US, "%+.1f°", it) }) {
            editor.angle = angle
            editor.showGrid = true
            handler.removeCallbacks(hideGrid)
            handler.postDelayed(hideGrid, 900)
        }
        editor.onEdit = { crop = editor.crop.copyOf() }

        /** Enregistre la vue affichée si elle a changé, puis [next] tout de suite (le rendu se fait en fond). */
        fun saveCurrent(next: (() -> Unit)?) {
            val edit = current()
            val item = frames[pos]
            if (edit.sameAs(initial) || editor.bitmap == null) {
                next?.invoke()
                return
            }
            val source = if (fromNegative) negatives[item.index]?.uri else item.uri
            val matrix = if (fromNegative) matrixFor(edit.profileId) else null
            if (source == null || ioExecutor.isShutdown) {
                next?.invoke()
                return
            }
            val label = reviewLabel(item)
            ioExecutor.execute {
                val result = runCatching {
                    val src = Media.decode(this, source)
                    val out = try {
                        EditRender.render(src, edit.crop, edit.angle, matrix)
                    } finally {
                        src.recycle()
                    }
                    try {
                        Media.overwrite(this, item.uri, out)
                        Media.scaled(out, 320)
                    } finally {
                        out.recycle()
                    }
                }
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    result.onSuccess { t ->
                        freshThumbs[item.uri] = t
                        if (item.uri == lastUri) thumb.setImageBitmap(t)
                    }.onFailure { toast(R.string.err_retouch_save, label) }
                }
            }
            // Le cadre est mémorisé tout de suite : le rendu suivant de cette vue part de là.
            if (fromNegative) {
                series.edits[item.index] = edit
                seriesStore.save()
            }
            initial = edit
            next?.invoke()
        }

        fun load(i: Int) {
            pos = i
            val gen = ++generation
            val item = frames[i]
            val negative = negatives[item.index]
            fromNegative = negative != null
            val stored = if (negative != null) series.edits[item.index] ?: FrameEdit.full(series.profileId) else FrameEdit.full()
            val pid = stored.profileId?.takeIf { store.find(it) != null } ?: store.selectedId
            initial = FrameEdit(stored.crop.copyOf(), stored.angle, if (negative != null) pid else null)
            crop = initial.crop.copyOf()
            angle = initial.angle
            profileId = initial.profileId
            title.text = "${reviewLabel(item)}   ${i + 1} / ${frames.size}"
            info.text = getString(if (negative != null) R.string.retouch_hint else R.string.retouch_no_negative)
            chipsScroll.visibility = if (negative != null) View.VISIBLE else View.GONE
            refreshChips()
            angleRefresh()
            editor.isEnabled = false
            thumbExecutor.execute {
                val bmp = runCatching { Media.decode(this, (negative ?: item).uri, maxSide = 1600) }.getOrNull()
                runOnUiThread {
                    if (gen != generation || !dialog.isShowing) {
                        bmp?.recycle()
                        return@runOnUiThread
                    }
                    if (bmp == null) {
                        toast(R.string.err_open, reviewLabel(item))
                        return@runOnUiThread
                    }
                    val old = editor.bitmap
                    editor.filter = if (fromNegative) ColorMatrixColorFilter(matrixFor(profileId)) else null
                    editor.bitmap = bmp
                    editor.crop = crop.copyOf()
                    editor.angle = angle
                    editor.isEnabled = true
                    old?.recycle()
                }
            }
        }

        for (p in store.all()) {
            val chip = makeChip(p.name)
            chip.tag = p.id
            chip.setOnClickListener {
                profileId = p.id
                editor.filter = ColorMatrixColorFilter(ColorMath.matrix(p))
                refreshChips()
            }
            chips.addView(chip)
        }

        // Barre du haut : vue précédente / suivante
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val prev = iconButton(R.drawable.ic_chevron_left, R.string.cd_previous) { if (pos > 0) saveCurrent { load(pos - 1) } }
        val next = iconButton(R.drawable.ic_chevron_right, R.string.cd_next) { if (pos < frames.size - 1) saveCurrent { load(pos + 1) } }
        top.addView(prev, square(48))
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(next, square(48))
        rootBox.addView(top, fullWidth())
        rootBox.addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        rootBox.addView(info, fullWidth(top = 2))
        rootBox.addView(chipsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(8)
            marginStart = dp(12)
        })
        rootBox.addView(sliderBox, fullWidth())

        // Outils : pivoter, cadre auto, image entière, rétablir
        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), 0)
        }
        tools.addView(iconButton(R.drawable.ic_rotate_right, R.string.cd_rotate) {
            if (!editor.isEnabled) return@iconButton
            val item = frames[pos]
            val b = editor.bitmap ?: return@iconButton
            editor.isEnabled = false
            // Fichiers tournés en fond ; le cadre en cours et le cadre mémorisé suivent tout de suite.
            rotateStored(series, item, turnEdit = false) { }
            if (fromNegative) {
                series.edits[item.index]?.let {
                    series.edits[item.index] = it.rotated90()
                    seriesStore.save()
                }
            }
            crop = CropMath.rotated90(crop)
            initial = initial.rotated90()
            val turned = Media.rotate90(b)
            editor.bitmap = turned
            editor.crop = crop.copyOf()
            editor.isEnabled = true
        }, weightedH(48))
        tools.addView(iconButton(R.drawable.ic_crop_free, R.string.cd_auto_crop) {
            val b = editor.bitmap ?: return@iconButton
            if (!editor.isEnabled) return@iconButton
            if (!fromNegative) return@iconButton toast(R.string.err_auto_crop_negative)
            val found = EditRender.detectCrop(b, angle, settings.cropMarginPct)
                ?: return@iconButton toast(R.string.err_frame_not_found)
            crop = found
            editor.crop = found.copyOf()
        }, weightedH(48, start = 6))
        tools.addView(iconButton(R.drawable.ic_fullscreen, R.string.cd_full_frame) {
            crop = CropMath.FULL.copyOf()
            editor.crop = crop.copyOf()
        }, weightedH(48, start = 6))
        tools.addView(iconButton(R.drawable.ic_undo, R.string.cd_undo) {
            crop = initial.crop.copyOf()
            angle = initial.angle
            profileId = initial.profileId
            editor.crop = crop.copyOf()
            editor.angle = angle
            editor.filter = if (fromNegative) ColorMatrixColorFilter(matrixFor(profileId)) else null
            angleRefresh()
            refreshChips()
        }, weightedH(48, start = 6))
        rootBox.addView(tools, fullWidth())

        // Voir, refaire la vue, terminé
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        bottom.addView(iconButton(R.drawable.ic_visibility, R.string.cd_view) {
            val uri = frames[pos].uri
            saveCurrent(null)
            whenWritten { openUri(uri) }
        }, weightedH(48))
        bottom.addView(iconButton(R.drawable.ic_replay, R.string.cd_retake) {
            val index = frames[pos].index
            after = { startRetake(index) }
            initial = current() // la reprise remplace la vue : rien à enregistrer
            dialog.dismiss()
        }, weightedH(48, start = 6))
        bottom.addView(iconButton(R.drawable.ic_check, R.string.cd_done, Skin.Kind.PRIMARY) { dialog.dismiss() },
            weightedH(48, start = 6))
        rootBox.addView(bottom, fullWidth())

        dialog.setContentView(rootBox)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.setOnDismissListener {
            retouchInfo = null
            handler.removeCallbacks(hideGrid)
            saveCurrent(null)
            generation++
            val b = editor.bitmap
            editor.bitmap = null
            b?.recycle()
            val then = after
            whenWritten { then?.invoke() } // grille rouverte avec les miniatures à jour
        }
        retouchInfo = { msg -> info.text = msg }
        dialog.show()
        load(pos)
    }


    private fun shareSeries(series: Series) {
        val items = Media.list(this, series.relativePath).filter { it.kind != Media.Kind.OTHER }
        if (items.isEmpty()) return toast(R.string.info_nothing_to_share)
        val hasNegatives = items.any { it.kind == Media.Kind.NEGATIVE }
        if (!hasNegatives) return sendAll(items.map { it.uri }, series.name)
        AlertDialog.Builder(this)
            .setTitle(series.name)
            .setItems(arrayOf(getString(R.string.share_positives), getString(R.string.share_all))) { _, which ->
                val chosen = if (which == 0) items.filter { it.kind != Media.Kind.NEGATIVE } else items
                sendAll(chosen.map { it.uri }, series.name)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
    }

    /** Menu de partage d'Android : Drive, Photos, mail, messagerie... */
    private fun sendAll(uris: List<Uri>, title: String) {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("image/jpeg")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(intent, title))
        } catch (e: ActivityNotFoundException) {
            toast(R.string.err_no_share_app)
        }
    }

    // ---------------------------------------------------------------- fonctions Pro de série

    private fun makeContactSheet(series: Series) {
        val frames = Media.list(this, series.relativePath).filter { it.kind == Media.Kind.FRAME }.sortedBy { it.index }
        if (frames.isEmpty()) return toast(R.string.info_no_frames)
        toast(R.string.info_sheet_wait)
        ioExecutor.execute {
            val result = runCatching {
                val sheet = ContactSheet.build(this, series.name, resources.getQuantityString(R.plurals.frames, frames.size, frames.size), frames)
                try {
                    Media.save(this, sheet, "${series.folder}_planche.jpg", series.relativePath, replace = true)
                } finally {
                    sheet.recycle()
                }
            }
            runOnUiThread {
                result.onSuccess { openUri(it) }.onFailure { toast(R.string.err_sheet, it.message.orEmpty()) }
            }
        }
    }

    /** Niveaux calculés sur toutes les vues de la série, dans un profil propre à la série. */
    private fun rollColors(series: Series) {
        val hist = series.rollHist
        if (hist == null || series.rollFrames < 3) {
            return toast(R.string.err_roll_min)
        }
        val src = store.selected()
        val levels = RollLevels.levels(hist, src.base, src.invert)
            ?: return toast(R.string.err_roll_data)
        val existing = series.rollProfileId?.let { store.find(it) }?.takeIf { !it.builtIn }
        val rp: Profile = if (existing == null) {
            src.copyAs(store.newId(), getString(R.string.roll_profile_name, series.name), false).also {
                store.customs += it
                series.rollProfileId = it.id
            }
        } else {
            if (existing !== src) existing.setFrom(src)
            existing
        }
        rp.lo = levels.first
        rp.hi = levels.second
        store.saveProfiles()
        seriesStore.save()
        rebuildChips()
        selectProfile(rp)

        val negatives = Media.list(this, series.relativePath).filter { it.kind == Media.Kind.NEGATIVE }
        if (negatives.isEmpty()) {
            toast(R.string.info_roll_done, series.rollFrames)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.roll_title)
            .setMessage(getString(R.string.roll_message, rp.name, series.rollFrames, negatives.size))
            .setPositiveButton(R.string.action_reprocess) { _, _ -> reprocess(series, negatives, rp) }
            .setNegativeButton(R.string.action_no, null)
            .showSkinned()
    }

    /** Demande avant de refaire toutes les vues d'une série avec un profil. */
    private fun confirmReprocess(series: Series, profile: Profile) {
        val negatives = Media.list(this, series.relativePath).filter { it.kind == Media.Kind.NEGATIVE }
        if (negatives.isEmpty()) {
            return toast(R.string.err_no_negatives)
        }
        AlertDialog.Builder(this)
            .setTitle(series.name)
            .setMessage(getString(R.string.reprocess_message, negatives.size, profile.name))
            .setPositiveButton(R.string.action_reprocess) { _, _ -> reprocess(series, negatives, profile) }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
    }

    /** Refait les positifs d'une série à partir des négatifs enregistrés, avec leur cadre et leur redressement. */
    private fun reprocess(series: Series, negatives: List<Media.Item>, profile: Profile) {
        if (busy) return toast(R.string.err_busy)
        val frames = Media.list(this, series.relativePath)
            .filter { it.kind == Media.Kind.FRAME }
            .associateBy { it.index }
        val edits = HashMap(series.edits) // copie : lue en fond
        val matrix = ColorMath.matrix(profile)
        busy = true
        shutter.isEnabled = false
        hideRotateButton(release = true)
        ioExecutor.execute {
            val done = mutableListOf<Int>()
            val thumbs = mutableMapOf<Uri, Bitmap>()
            negatives.forEachIndexed { i, neg ->
                val target = frames[neg.index]
                if (target != null) {
                    val edit = edits[neg.index] ?: FrameEdit.full()
                    runCatching {
                        val n = Media.decode(this, neg.uri)
                        val out = try {
                            EditRender.render(n, edit.crop, edit.angle, matrix)
                        } finally {
                            n.recycle()
                        }
                        try {
                            Media.overwrite(this, target.uri, out)
                            thumbs[target.uri] = Media.scaled(out, 320)
                        } finally {
                            out.recycle()
                        }
                    }.onSuccess { done += neg.index }
                }
                val step = i + 1
                runOnUiThread { showProgress(getString(R.string.progress_reprocess, step, negatives.size)) }
            }
            runOnUiThread {
                busy = false
                shutter.isEnabled = true
                freshThumbs.putAll(thumbs)
                for (index in done) {
                    series.edits[index] = (series.edits[index] ?: FrameEdit.full()).withProfile(profile.id)
                }
                series.profileId = profile.id
                seriesStore.save()
                updateStatus()
                val total = done.size
                toast(resources.getQuantityString(R.plurals.frames_reprocessed, total, total))
            }
        }
    }

    /** Négatifs déjà photographiés (boîtier, ancien scan...) traités comme des prises de vue. */
    private fun importNegatives(uris: List<Uri>) {
        if (busy) return toast(R.string.err_busy)
        if (coverPending) endCover()
        cancelRetake()
        setArmed(false)
        val series = seriesStore.current()
        val first = (series?.count ?: 0) + 1
        val jobs = uris.indices.map { i -> makeJob(series, first + i, cover = false, replace = false, suffix = "_${i + 1}") }
        busy = true
        shutter.isEnabled = false
        hideRotateButton(release = false)
        ioExecutor.execute {
            releaseLastShot()
            var ok = 0
            uris.forEachIndexed { i, uri ->
                val job = jobs[i]
                val result = runCatching { render(Media.decode(this, uri), 0, job, keep = false) }.getOrNull()
                if (result != null) ok++
                val step = i + 1
                runOnUiThread {
                    if (result != null && !isDestroyed) recordResult(job, result)
                    showProgress(getString(R.string.progress_import, step, uris.size))
                }
            }
            val total = ok
            runOnUiThread {
                busy = false
                shutter.isEnabled = true
                refreshSeriesButton()
                updateStatus()
                toast(resources.getQuantityString(R.plurals.negatives_imported, total, total))
            }
        }
    }

    private fun showProgress(text: String) {
        statusLine.text = text
        statusLine.visibility = View.VISIBLE
    }

    // ---------------------------------------------------------------- prise de vue

    private class ShotJob(
        val matrix: ColorMatrix?,
        val crop: Boolean,
        val marginPct: Float,
        val saveNegative: Boolean,
        val rotation: Int,
        val mirror: Boolean,
        val relativePath: String,
        val positiveName: String,
        val negativeName: String,
        val seriesId: String?,
        val index: Int,
        val cover: Boolean,
        val replace: Boolean,
        val profileId: String? = null,
    )

    /** crop = cadre retenu (fractions du négatif entier), null si photo entière. */
    private class ShotResult(
        val uri: Uri,
        val thumb: Bitmap,
        val crop: FloatArray?,
        val hist: IntArray?,
        val hasNegative: Boolean,
    )

    /** Dernière photo gardée en mémoire quelques secondes pour la flèche de rotation (thread ioExecutor seulement). */
    private class LastShot(var positive: Bitmap, val positiveUri: Uri, val negativeUri: Uri?)

    /** Vue concernée par la flèche de rotation (thread principal). */
    private class LastInfo(val seriesId: String?, val index: Int, val cover: Boolean, val hasNegative: Boolean)

    private var lastInfo: LastInfo? = null

    private var lastShot: LastShot? = null

    private fun makeJob(series: Series?, index: Int, cover: Boolean, replace: Boolean, suffix: String = ""): ShotJob {
        val path = series?.relativePath ?: (Environment.DIRECTORY_PICTURES + "/Negatif")
        if (cover && series != null) {
            return ShotJob(
                matrix = null, crop = false, marginPct = 0f, saveNegative = false, rotation = 0, mirror = false,
                relativePath = path, positiveName = "${series.folder}_pochette.jpg", negativeName = "",
                seriesId = series.id, index = 0, cover = true, replace = true,
            )
        }
        val stem = if (series != null) {
            String.format(Locale.US, "%s_%03d", series.folder, index)
        } else {
            "NEG_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + suffix
        }
        return ShotJob(
            matrix = ColorMath.matrix(store.selected()),
            crop = settings.autoCrop,
            marginPct = settings.cropMarginPct,
            saveNegative = settings.saveNegative,
            rotation = currentRotation(),
            mirror = currentMirror(),
            relativePath = path,
            positiveName = "$stem.jpg",
            negativeName = "${stem}_negatif.jpg",
            seriesId = series?.id,
            index = index,
            cover = false,
            replace = replace,
            profileId = store.selectedId,
        )
    }

    /** Lance une photo ; renvoie false si impossible maintenant (photo en cours, caméra absente...). */
    private fun takePhoto(): Boolean {
        val capture = imageCapture ?: return false
        if (busy || editing != null) return false

        val series = seriesStore.current()
        val retake = retakeIndex
        val job = when {
            coverPending && series != null -> makeJob(series, 0, cover = true, replace = true)
            retake != null && series != null -> makeJob(series, retake, cover = false, replace = true)
            else -> makeJob(series, (series?.count ?: 0) + 1, cover = false, replace = false)
        }

        busy = true
        if (!armed) shutter.isEnabled = false
        hideRotateButton(release = false)
        ioExecutor.execute { releaseLastShot() } // libère la mémoire avant la nouvelle photo
        shutterSound.play(MediaActionSound.SHUTTER_CLICK)
        flashView.animate().cancel()
        flashView.alpha = 0.85f
        flashView.animate().alpha(0f).setStartDelay(0).setDuration(220).start()

        capture.takePicture(ioExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val result = runCatching { process(image, job) }
                runOnUiThread { onSaved(job, result.getOrNull(), result.exceptionOrNull()) }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { onSaved(job, null, exception) }
            }
        })
        return true
    }

    private fun process(image: ImageProxy, job: ShotJob): ShotResult {
        val (rotation, src) = image.use { it.imageInfo.rotationDegrees to it.toBitmap() }
        return render(src, rotation, job, keep = true)
    }

    /**
     * Thread de fond : rotation (capteur + série) et miroir, recadrage, histogramme pour la
     * pellicule, filtre (même matrice que l'aperçu), enregistrement. [src] est libéré.
     */
    private fun render(src: Bitmap, sensorRotation: Int, job: ShotJob, keep: Boolean): ShotResult {
        val total = ((sensorRotation + job.rotation) % 360 + 360) % 360
        val turned = total % 180 != 0
        val outW = if (turned) src.height else src.width
        val outH = if (turned) src.width else src.height
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val m = Matrix().apply {
            postRotate(total.toFloat())
            when (total) {
                90 -> postTranslate(src.height.toFloat(), 0f)
                180 -> postTranslate(src.width.toFloat(), src.height.toFloat())
                270 -> postTranslate(0f, src.width.toFloat())
            }
            if (job.mirror) {
                postScale(-1f, 1f)
                postTranslate(outW.toFloat(), 0f)
            }
        }

        // 1. Négatif dans son orientation finale
        canvas.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))

        // 2. Analyse sur une version réduite : recadrage + histogramme de la vue
        val small = Media.scaled(out, 480)
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        val sw = small.width
        val sh = small.height
        small.recycle()
        var cropN: FloatArray? = null
        if (job.crop) {
            val lum = IntArray(px.size) { i ->
                val c = px[i]
                (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8
            }
            cropN = AutoCrop.detect(lum, sw, sh)?.let { AutoCrop.withMargin(it, job.marginPct) }
        }
        val hist = if (job.matrix != null) {
            val zone = cropN ?: floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f)
            val x0 = (zone[0] * sw).toInt()
            val y0 = (zone[1] * sh).toInt()
            val x1 = max(x0 + 1, (zone[2] * sw).toInt())
            val y1 = max(y0 + 1, (zone[3] * sh).toInt())
            val region = IntArray((x1 - x0) * (y1 - y0))
            var k = 0
            for (y in y0 until y1) for (x in x0 until x1) region[k++] = px[y * sw + x]
            RollLevels.histogram(region)
        } else {
            null
        }
        val rect = cropN?.let { c ->
            val l = (c[0] * outW).roundToInt().coerceIn(0, outW - 1)
            val t = (c[1] * outH).roundToInt().coerceIn(0, outH - 1)
            val r = (c[2] * outW).roundToInt().coerceIn(l + 1, outW)
            val b = (c[3] * outH).roundToInt().coerceIn(t + 1, outH)
            Rect(l, t, r, b)
        }

        // 3. Négatif (option), gardé en entier : il sert à refaire cadrage et couleurs après coup
        var negativeUri: Uri? = null
        if (job.saveNegative && !job.cover) {
            negativeUri = Media.save(this, out, job.negativeName, job.relativePath, job.replace)
        }

        // 4. Positif = même image passée dans la matrice du profil
        if (job.matrix != null) {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(job.matrix) }
            canvas.drawBitmap(src, m, paint)
        }
        src.recycle()
        val positive = if (rect != null) cropped(out, rect) else out
        if (positive !== out) out.recycle()
        val uri = Media.save(this, positive, job.positiveName, job.relativePath, job.replace)
        val small2 = Media.scaled(positive, 240)

        if (keep) {
            releaseLastShot()
            lastShot = LastShot(positive, uri, negativeUri)
        } else {
            positive.recycle()
        }
        val crop = cropN?.let { CropMath.clamp(it) }
        return ShotResult(uri, small2, crop, hist, negativeUri != null)
    }

    private fun cropped(bmp: Bitmap, r: Rect): Bitmap = Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height())

    private fun releaseLastShot() {
        lastShot?.positive?.recycle()
        lastShot = null
    }

    /** Tourne la dernière photo de 90° et réécrit ses fichiers (thread ioExecutor). */
    private fun rotateLastShot(): Bitmap? {
        val s = lastShot ?: return null
        s.positive = Media.rotate90(s.positive)
        Media.overwrite(this, s.positiveUri, s.positive)
        s.negativeUri?.let { Media.rotateFile(this, it) } // rare : relu sur le disque plutôt que gardé en mémoire
        return Media.scaled(s.positive, 240)
    }

    private fun onSaved(job: ShotJob, result: ShotResult?, error: Throwable?) {
        if (isDestroyed) return
        busy = false
        shutter.isEnabled = true
        if (result == null) {
            sharp.shotCancelled()
            toast(R.string.err_photo, error?.message ?: getString(R.string.err_unknown))
            return
        }
        recordResult(job, result)
        skin.onShot(thumb)
        lastInfo = LastInfo(job.seriesId, job.index, job.cover, result.hasNegative)
        if (job.cover) {
            endCover()
        } else {
            sharp.shotDone()
            if (job.replace) cancelRetake()
            if (job.crop && result.crop == null && !armed) toast(R.string.info_crop_none)
        }
        showRotateButton(job.cover)
        refreshSeriesButton()
        updateStatus()
    }

    /** Miniature, compteur de la série, retouche de départ et histogramme de pellicule. */
    private fun recordResult(job: ShotJob, result: ShotResult) {
        lastUri = result.uri
        thumb.setImageBitmap(result.thumb)
        freshThumbs.remove(result.uri)
        val series = job.seriesId?.let { id -> seriesStore.all.firstOrNull { it.id == id } } ?: return
        if (job.cover) {
            series.hasCover = true
            freshThumbs[result.uri] = result.thumb // miniature de la pochette en haut à gauche
        } else {
            series.count = max(series.count, job.index)
            if (result.hasNegative) {
                series.edits[job.index] = FrameEdit(result.crop ?: CropMath.FULL.copyOf(), 0f, job.profileId)
            } else {
                series.edits.remove(job.index)
            }
            result.hist?.let { h ->
                val total = series.rollHist ?: IntArray(768).also { series.rollHist = it }
                RollLevels.add(total, h)
                series.rollFrames++
            }
        }
        seriesStore.save()
    }

    // ---------------------------------------------------------------- flèche de rotation

    private val hideRotate = Runnable { hideRotateButton(release = true) }
    private var rotateIsCover = false

    private fun showRotateButton(cover: Boolean) {
        rotateIsCover = cover
        rotateButton.visibility = View.VISIBLE
        handler.removeCallbacks(hideRotate)
        handler.postDelayed(hideRotate, ROTATE_WINDOW_MS)
    }

    private fun hideRotateButton(release: Boolean) {
        handler.removeCallbacks(hideRotate)
        rotateButton.visibility = View.GONE
        if (release) ioExecutor.execute { releaseLastShot() }
    }

    /** Pivote la photo qui vient d'être prise ; la rotation est retenue pour les vues suivantes. */
    private fun onRotateClick() {
        handler.removeCallbacks(hideRotate)
        handler.postDelayed(hideRotate, ROTATE_WINDOW_MS)
        if (!rotateIsCover) {
            val degrees = (currentRotation() + 90) % 360
            rememberRotation(degrees)
            toast(R.string.info_rotation_next, degrees)
        }
        val info = lastInfo
        ioExecutor.execute {
            val t = runCatching { rotateLastShot() }.getOrNull()
            runOnUiThread {
                if (t == null || isDestroyed) return@runOnUiThread
                thumb.setImageBitmap(t)
                lastUri?.let { freshThumbs[it] = t }
                if (info?.cover == true) refreshCoverButton()
                // Le cadre mémorisé suit le négatif tourné.
                if (info != null && !info.cover && info.hasNegative) rotateEdit(info.seriesId, info.index)
            }
        }
    }

    /** Tourne de 90° le cadre mémorisé d'une vue (après rotation de son négatif). */
    private fun rotateEdit(seriesId: String?, index: Int) {
        val series = seriesId?.let { id -> seriesStore.all.firstOrNull { it.id == id } } ?: return
        val edit = series.edits[index] ?: return
        series.edits[index] = edit.rotated90()
        seriesStore.save()
    }

    private fun openUri(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.err_no_viewer)
        }
    }

    private fun openLast() {
        val uri = lastUri ?: return toast(R.string.info_no_photo)
        openUri(uri)
    }

    // ---------------------------------------------------------------- petits utilitaires

    private fun smallButton(
        label: String,
        kind: Skin.Kind = Skin.Kind.NORMAL,
        onClick: () -> Unit,
    ): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(12), dp(10), dp(12))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        skin.button(this, kind)
    }

    private fun iconButton(
        icon: Int,
        description: Int,
        kind: Skin.Kind = Skin.Kind.NORMAL,
        onClick: () -> Unit,
    ): ImageView = ImageView(this).apply {
        setImageResource(icon)
        contentDescription = getString(description)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        skin.icon(this, kind)
    }

    /** Icône prête à teinter (copie : ne modifie pas les autres usages de la même icône). */
    private fun drawable(res: Int): Drawable = requireNotNull(ContextCompat.getDrawable(this, res)).mutate()

    /** Icône à placer dans un texte (taille fixe). */
    private fun smallIcon(res: Int, size: Int = 16): Drawable = drawable(res).apply { setBounds(0, 0, dp(size), dp(size)) }

    private fun listRow(label: CharSequence, selected: Boolean): TextView = TextView(this).apply {
        text = label
        isSelected = selected
        setPadding(dp(16), dp(12), dp(16), dp(12))
        isClickable = true
        isFocusable = true
        layoutParams = fullWidth(top = 6)
        skin.row(this)
    }

    private fun helpText(label: String): TextView = TextView(this).apply {
        text = label
        skin.help(this)
    }

    private fun fullWidth(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    private fun weightedH(height: Int, start: Int = 0) = LinearLayout.LayoutParams(0, dp(height), 1f)
        .apply { marginStart = dp(start) }

    private fun square(size: Int, start: Int = 0) = LinearLayout.LayoutParams(dp(size), dp(size))
        .apply { marginStart = dp(start) }

    private fun fmt2(v: Float) = String.format(Locale.US, "%.2f", v)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private val hideInfo = Runnable {
        infoBanner.animate().alpha(0f).setDuration(220L).withEndAction { infoBanner.visibility = View.GONE }.start()
    }

    /** Message court en haut de l'aperçu (jamais sur le déclencheur). */
    private fun toast(msg: String) {
        retouchInfo?.let {
            it(msg)
            return
        }
        handler.removeCallbacks(hideInfo)
        infoBanner.animate().cancel()
        infoBanner.text = msg
        if (infoBanner.visibility != View.VISIBLE) {
            infoBanner.alpha = 0f
            infoBanner.translationY = -dp(6).toFloat()
            infoBanner.visibility = View.VISIBLE
        }
        infoBanner.animate().alpha(1f).translationY(0f).setDuration(180L).start()
        handler.postDelayed(hideInfo, (1800L + msg.length * 35L).coerceAtMost(4500L))
    }

    private fun toast(id: Int, vararg args: Any) = toast(getString(id, *args))

    private companion object {
        /** Taille du carré de pipette, en fraction du petit côté de l'aperçu. */
        const val RETICLE_FRACTION = 0.06f

        const val FREE_PROFILES = ProfileStore.FREE_CUSTOM_PROFILES

        /** Durée d'affichage de la flèche de rotation après une photo. */
        const val ROTATE_WINDOW_MS = 6000L
    }
}
