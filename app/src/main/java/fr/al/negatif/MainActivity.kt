package fr.al.negatif

import android.Manifest
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.ExifInterface
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Size
import android.util.TypedValue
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
import android.widget.FrameLayout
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
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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
    private lateinit var previewView: PreviewView
    private lateinit var cropOverlay: CropOverlayView
    private lateinit var reticle: View
    private lateinit var focusRing: View
    private lateinit var flashView: View
    private lateinit var zoomLabel: TextView
    private lateinit var expoBadge: TextView
    private lateinit var infoBanner: TextView
    private lateinit var levelView: LevelView
    private lateinit var coverBanner: View
    private lateinit var bannerIcon: ImageView
    private lateinit var bannerText: TextView
    private lateinit var bannerAction: ImageView
    private lateinit var rotateButton: ImageView
    private lateinit var seriesButton: TextView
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
    private var rawSupported: Boolean? = null // null = pas encore su (caméra pas ouverte)
    private var boundRaw = false // la caméra est ouverte en RAW + JPEG
    private var hasAnalysis = false
    // Files d'attente à un seul fil, qui s'arrête tout seul quand il n'a plus rien à faire. On ne les ferme
    // jamais : une photo encore en cours quand on quitte l'appli est quand même enregistrée, sans plantage.
    private val ioExecutor: ExecutorService = serialExecutor()
    private val analysisExecutor: ExecutorService = serialExecutor()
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
    private var askMicOnFocus = false // mode voix choisi dans les réglages : demander le micro à leur fermeture
    private var focusPoint: FloatArray? = null
    private val tick = Runnable { onTick() }

    // Reprise d'une vue et recadrage
    private var retakeIndex: Int? = null
    private val thumbExecutor: ExecutorService = serialExecutor()
    @Volatile
    private var cropPreviewOn = false
    private var lastCropAt = 0L   // thread d'analyse

    // Exposition bloquée : l'image d'analyse est-elle presque toute blanche ou toute noire au capteur ?
    // (on ne le dit qu'au moment d'une photo : entre deux bandes, la table lumineuse seule est blanche, c'est normal)
    @Volatile
    private var expoWatch = false
    @Volatile
    private var frameBadlyExposed = false
    private var lastExpoCheckAt = 0L // thread d'analyse
    private var expoWarned = false
    private var cameraBoundAt = 0L
    private val reapplyCamera = Runnable { applyCameraOptions() }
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
            onTrigger = { if (armed && settings.mode == TriggerMode.VOICE && hasWindowFocus()) takePhoto() },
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
        expoBadge = findViewById(R.id.expoBadge)
        infoBanner = findViewById(R.id.infoBanner)
        levelView = findViewById(R.id.levelView)
        coverBanner = findViewById(R.id.coverBanner)
        bannerIcon = findViewById(R.id.bannerIcon)
        bannerText = findViewById(R.id.bannerText)
        bannerAction = findViewById(R.id.coverSkip)
        rotateButton = findViewById(R.id.rotateButton)
        seriesButton = findViewById(R.id.seriesButton)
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
                settings.mode == TriggerMode.MANUAL -> takePhoto()
                isLocked(settings.mode) -> showProDialog()
                // Mode voix : le micro écoute déjà, le déclencheur prend la photo.
                settings.mode == TriggerMode.VOICE && armed -> takePhoto()
                else -> setArmed(!armed)
            }
        }
        thumb.setOnClickListener { openLast() }
        modeButton.setOnClickListener {
            setArmed(false)
            settings.mode = settings.mode.next()
            val name = getString(settings.mode.title)
            toast(
                if (isLocked(settings.mode)) getString(R.string.mode_pro, name)
                else getString(R.string.mode_toast, name, getString(settings.mode.hint))
            )
            updateStatus()
            listenIfVoice(ask = true)
        }
        modeButton.setOnLongClickListener {
            openSettings()
            true
        }
        settingsButton.setOnClickListener { openSettings() }
        seriesButton.setOnClickListener { openSeriesMenu() }
        bannerAction.setOnClickListener { onBannerAction() }
        rotateButton.setOnClickListener { onRotateClick() }
        levelView.setOnClickListener { toast(R.string.info_level_hint) }
        levelView.setOnLongClickListener {
            calibrateLevel()
            true
        }

        findViewById<View>(R.id.btnSave).setOnClickListener { closeEditor(save = true) }
        findViewById<View>(R.id.btnCancel).setOnClickListener { closeEditor(save = false) }
        btnDelete.setOnClickListener { confirmDelete() }
        onBackPressedDispatcher.addCallback(this, backCallback)

        shutterSound.load(MediaActionSound.SHUTTER_CLICK)

        pro = ProManager(this) { onProChanged() }
        pro.start()
        applyQuality()
        refreshExpoBadge()

        rebuildChips()
        applyFilter(store.selected())
        refreshSeriesButton()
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
        refreshLevel()
    }

    override fun onPause() {
        stopLevel()
        super.onPause()
    }

    override fun onStop() {
        setArmed(false)
        super.onStop()
    }

    /** Retour sur l'écran principal (menu fermé, appli rouverte) : le mode voix se remet à écouter. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val ask = askMicOnFocus
        askMicOnFocus = false
        listenIfVoice(ask)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voice.destroy()
        pro.end()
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

    /** Noir et or, icônes. */
    private fun applySkin() {
        root.setBackgroundColor(skin.bg)
        editorPanel.setBackgroundColor(skin.panel)
        skin.row(seriesButton)
        seriesButton.setCompoundDrawablesRelative(seriesIcon(), null, null, null)
        seriesButton.compoundDrawableTintList = skin.states(skin.text)
        seriesButton.compoundDrawablePadding = dp(10)
        skin.icon(settingsButton)
        skin.icon(modeButton)
        skin.status(statusLine)
        shutter.background = skin.shutter()
        skin.thumb(thumb)
        skin.icon(rotateButton, Skin.Kind.PRIMARY)
        skin.pill(zoomLabel)
        skin.body(zoomLabel, 13f)
        skin.pill(expoBadge)
        skin.status(expoBadge)
        expoBadge.setCompoundDrawablesRelative(smallIcon(R.drawable.ic_keep), null, null, null)
        expoBadge.setOnClickListener {
            setExposure(null)
            toast(R.string.info_expo_auto)
        }
        skin.pill(infoBanner)
        levelView.gold = skin.gold
        levelView.face = Fonts.mono(this)
        skin.body(infoBanner, 13.5f)
        skin.pill(coverBanner)
        skin.body(bannerText)
        bannerIcon.imageTintList = android.content.res.ColorStateList.valueOf(skin.gold)
        skin.icon(bannerAction)
        cropOverlay.color = skin.gold
        skin.icon(btnDelete, Skin.Kind.DANGER)
        skin.icon(findViewById(R.id.btnCancel))
        skin.icon(findViewById(R.id.btnSave), Skin.Kind.PRIMARY)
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

                // RAW (DNG) : seulement si le téléphone sait prendre RAW et JPEG ensemble.
                if (rawSupported == null) {
                    rawSupported = runCatching {
                        val info = provider.getCameraInfo(CameraSelector.DEFAULT_BACK_CAMERA)
                        ImageCapture.getImageCaptureCapabilities(info).supportedOutputFormats
                            .contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
                    }.getOrDefault(false)
                }
                fun buildCapture(raw: Boolean): ImageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                            .build()
                    )
                    .apply { if (raw) setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG) }
                    .build()
                val raw = wantRaw()
                var capture = buildCapture(raw)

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
                var rawRefused = false
                camera = try {
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                        .also { hasAnalysis = true }
                } catch (e: Exception) {
                    provider.unbindAll()
                    if (raw) {
                        // RAW refusé avec l'analyse en direct : on garde l'analyse, photos en JPEG seul.
                        rawRefused = true
                        rawSupported = false
                        capture = buildCapture(false)
                    }
                    try {
                        provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                            .also { hasAnalysis = true }
                    } catch (e2: Exception) {
                        // Combinaison refusée par l'appareil : on se passe de l'analyse.
                        provider.unbindAll()
                        hasAnalysis = false
                        provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    }
                }
                boundRaw = raw && !rawRefused
                cameraBoundAt = SystemClock.elapsedRealtime()
                if (rawRefused) toast(R.string.err_raw_combo)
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
        refreshExpoBadge()
        val cam = camera ?: return
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val available = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
        val wb = activeWb.mode
        val mode = if (available == null || available.contains(wb)) wb else CameraMetadata.CONTROL_AWB_MODE_AUTO
        val builder = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, mode)
        val lock = currentExposure()
        if (lock != null && lock.manual && manualSensor) {
            val (t, iso) = effectiveExposure(lock)
            builder
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, t)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                .setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, max(t, ExposureMath.FRAME_NS))
        } else if (lock != null) {
            // Sans réglage manuel du capteur : on ne peut que figer l'auto. Juste après l'ouverture de la caméra,
            // l'auto n'a pas encore trouvé la bonne exposition (image souvent noire) : on attend un peu avant de figer.
            val wait = cameraBoundAt + 1500L - SystemClock.elapsedRealtime()
            if (wait > 0) {
                handler.removeCallbacks(reapplyCamera)
                handler.postDelayed(reapplyCamera, wait)
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
            }
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(builder.build())
        if (lock == null) applyCompensation(expComp())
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
            lock.timeNs, lock.iso, expComp() - lock.comp,
            tr?.lower ?: 1_000L, tr?.upper ?: 1_000_000_000L,
            ir?.lower ?: 25, ir?.upper ?: 6400,
        )
    }

    /** Pro acheté (faux tant que la boutique n'est pas prête). */
    private fun proActive(): Boolean = ::pro.isInitialized && pro.isPro

    /** Correction d'exposition (Pro). */
    private fun expComp(): Int = if (proActive()) settings.expComp else 0

    /** Qualité JPEG : réglable avec Pro, 95 sinon. */
    private fun applyQuality() {
        Media.quality = if (proActive()) settings.jpegQuality else 95
    }

    /** Exposition bloquée (Pro) de la série en cours, sinon le réglage hors série. */
    private fun currentExposure(): ExposureLock? {
        if (!proActive()) return null
        val s = seriesStore.current()
        return if (s != null) s.exposure else settings.exposure
    }

    private fun setExposure(lock: ExposureLock?) {
        expoWarned = false
        val s = seriesStore.current()
        if (s != null) {
            s.exposure = lock
            seriesStore.save()
        } else {
            settings.exposure = lock
        }
        applyCameraOptions()
    }

    /** Fige l'exposition actuelle ; renvoie false si la caméra n'a pas encore de mesure. */
    private fun lockExposureNow(quiet: Boolean): Boolean {
        if (!proActive()) return false
        if (camera == null) {
            if (!quiet) toast(R.string.err_camera)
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

    private fun currentWb(): Wb = currentProfile().wb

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
        val flags = if (currentExposure() != null) {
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

    /** Pastille « Expo bloquée » en haut de l'aperçu, visible tant que l'exposition est bloquée. */
    private fun refreshExpoBadge() {
        val locked = currentExposure() != null
        if (locked && !expoWatch) frameBadlyExposed = false // pas encore mesuré
        expoWatch = locked
        expoBadge.visibility = if (locked) View.VISIBLE else View.GONE
    }

    /** Photo prise avec l'exposition bloquée sur une image toute blanche ou toute noire : on le dit (une fois par blocage). */
    private fun warnBadExposure() {
        if (expoWarned || !expoWatch || !frameBadlyExposed || currentExposure() == null) return
        expoWarned = true
        toast(R.string.info_expo_bad)
        expoBadge.animate().cancel()
        expoBadge.scaleX = 1.25f
        expoBadge.scaleY = 1.25f
        expoBadge.animate().scaleX(1f).scaleY(1f).setDuration(450L).start()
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
            val needExpo = expoWatch && now - lastExpoCheckAt > 400
            if (!needSharp && !needCrop && !needExpo) return
            if (needExpo) {
                lastExpoCheckAt = now
                frameBadlyExposed = ExposureMath.badlyExposed(lumaGrid(image, 80).lum)
            }
            if (needSharp) {
                val grid = lumaGrid(image, 160)
                if (sharp.process(grid.lum, now)) runOnUiThread { onSharpShot() }
            }
            if (needCrop) {
                // Grille plus fine pour le recadrage : les bandes de séparation n'y font que quelques pixels.
                lastCropAt = now
                val grid = lumaGrid(image, 320)
                val r = AutoCrop.detect(grid.lum, grid.w, grid.h)
                runOnUiThread { updateCropOverlay(r, grid.w, grid.h) }
            }
        } catch (e: Exception) {
            // une trame ratée n'a pas d'importance
        } finally {
            image.close()
        }
    }

    private class Grid(val lum: IntArray, val w: Int, val h: Int)

    /** Luminance moyennée par blocs (~160x120), tournée dans le sens de l'aperçu. */
    /** Luminance réduite de l'image d'analyse, [long] pixels sur le grand côté, tournée comme l'aperçu. */
    private fun lumaGrid(image: ImageProxy, long: Int): Grid {
        val plane = image.planes[0]
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = image.width
        val h = image.height
        val short = long * 3 / 4
        val sw = if (w >= h) long else short
        val sh = if (w >= h) short else long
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

    private fun updateCropOverlay(r: FloatArray?, gw: Int, gh: Int) {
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
        val m = AutoCrop.withMargin(r, settings.cropMarginMm, gw, gh)
        val old = cropOverlay.rect
        cropOverlay.rect = if (old == null) m else FloatArray(4) { old[it] * 0.6f + m[it] * 0.4f }
    }

    private fun refreshCropPreview() {
        cropPreviewOn = settings.autoCrop && editing == null
        if (!cropPreviewOn) cropOverlay.rect = null
    }

    // ---------------------------------------------------------------- déclenchement auto

    private fun setArmed(on: Boolean) {
        if (on) {
            if (settings.mode == TriggerMode.MANUAL || editing != null) return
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
        // Carré « en cours » pour minuteur et stable ; en mode voix le déclencheur reste un disque (il prend la photo).
        shutter.isActivated = on && settings.mode != TriggerMode.VOICE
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

    /**
     * Mode voix : le micro écoute dès que l'écran principal est affiché, sans toucher le déclencheur.
     * [ask] = demander l'accès au micro s'il manque (seulement quand on vient de choisir ce mode).
     */
    private fun listenIfVoice(ask: Boolean = false) {
        if (settings.mode != TriggerMode.VOICE || armed || editing != null || isLocked(TriggerMode.VOICE)) return
        if (!hasWindowFocus()) return // appli en arrière-plan, ou menu ouvert : on reprendra au retour
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted || ask) setArmed(true)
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
        if (!armed || settings.mode != TriggerMode.SHARP || busy || cam == null) {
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
            skin.lockedIcon(modeButton, icon, if (locked) drawable(R.drawable.ic_lock) else null)
            modeButton.contentDescription = getString(settings.mode.title)
        }
        val remaining = ceil((nextShotAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L) / 1000.0).toInt()
        val text: String? = when {
            retakeIndex != null -> null // le bandeau le dit déjà
            settings.mode == TriggerMode.MANUAL -> null
            locked -> getString(R.string.status_pro, getString(settings.mode.title))
            !armed -> when (settings.mode) {
                TriggerMode.INTERVAL -> getString(R.string.status_interval_ready, settings.intervalSec)
                TriggerMode.VOICE -> getString(R.string.status_voice_off) // micro refusé
                else -> getString(R.string.status_ready)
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
        applyProfile(p)
        for (i in 0 until profileRow.childCount) {
            val chip = profileRow.getChildAt(i)
            chip.isSelected = chip.tag == p.id
        }
        refreshChipIcons()
        profileRow.findViewWithTag<View>(p.id)?.let { chip ->
            profileScroll.smoothScrollTo(max(0, chip.left - (profileScroll.width - chip.width) / 2), 0)
        }
        // Une fois : dire qu'on retouche le profil en le touchant à nouveau (crayon)
        if (canEdit(p) && !settings.editHintShown) {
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
            // Profil déjà choisi : un nouvel appui (sur le crayon) l'ouvre ; sans Pro, on explique.
            chip.setOnClickListener {
                when {
                    p.id != store.selectedId -> selectProfile(p)
                    canEdit(p) -> openEditor(p.copyAs(), p)
                    p.editable -> showCustomInfo()
                }
            }
            if (p.editable) {
                chip.setOnLongClickListener {
                    if (canEdit(p)) openEditor(p.copyAs(), p) else showCustomInfo()
                    true
                }
            }
            profileRow.addView(chip)
        }
        refreshChipIcons()
        // « Profil custom » : crée un profil avec Pro ; sans Pro (grisé), explique ce qu'on peut faire.
        val custom = makeChip(getString(R.string.profile_custom))
        custom.contentDescription = getString(R.string.cd_new_profile)
        custom.alpha = if (proActive()) 1f else LOCKED_ALPHA
        custom.setOnClickListener {
            if (proActive()) {
                val src = store.selected()
                openEditor(src.copyAs(store.newId(), getString(R.string.profile_new_name, store.customs.size + 1), false), null)
            } else {
                showCustomInfo()
            }
        }
        profileRow.addView(custom)
    }

    /** Crayon sur le profil choisi quand il est modifiable (Normal et Inversé ne le sont pas). */
    private fun refreshChipIcons() {
        for (i in 0 until profileRow.childCount) {
            val chip = profileRow.getChildAt(i) as? TextView ?: continue
            val p = (chip.tag as? String)?.let { store.find(it) } ?: continue
            val pencil = if (canEdit(p) && p.id == store.selectedId) smallIcon(R.drawable.ic_edit, 14) else null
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
        editing = working
        refreshLevel()
        editingTarget = target
        buildEditor(working)
        controls.visibility = View.GONE
        editorPanel.visibility = View.VISIBLE
        // En gratuit, on ne supprime pas un profil de départ (on ne pourrait plus le recréer) : il reste « Réinitialiser ».
        btnDelete.visibility = if (target != null && (proActive() || !target.starter)) View.VISIBLE else View.GONE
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
                if (!proActive()) {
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
        refreshLevel()
        listenIfVoice()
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
            // Profil de départ : retour à son réglage d'origine (C-41, ECN-2 ou N&B). Sinon : tout à neutre.
            // Dans les deux cas, la balance des blancs choisie reste.
            val origin = editingTarget?.origin ?: -1
            val ref = if (origin >= 0) Presets.starters(this) { "" }.getOrNull(origin) else null
            if (ref != null) {
                val keepWb = w.wb
                w.setFrom(ref)
                w.wb = keepWb
            } else {
                w.resetAdjustments()
            }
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

        // Déclencheur : une tuile par mode (grisée = Pro), la phrase du mode choisi et son réglage
        val modeBefore = settings.mode
        box.addView(sectionTitle(R.string.set_trigger), fullWidth(top = 6))
        val modes = TriggerMode.entries
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modeTiles = modes.mapIndexed { i, mode ->
            tileView(mode.icon, getString(mode.title), isLocked(mode)).also {
                modeRow.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = dp(6)
                })
            }
        }
        box.addView(modeRow, fullWidth(top = 8))
        val modeHint = TextView(this).apply {
            gravity = Gravity.CENTER
            skin.help(this)
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(modeHint, fullWidth())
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
            modeTiles.forEachIndexed { i, t ->
                val m = modes[i]
                t.isSelected = settings.mode == m
                t.alpha = if (isLocked(m)) LOCKED_ALPHA else 1f
            }
            val locked = isLocked(settings.mode)
            modeHint.text = getString(settings.mode.hint)
            for (b in listOf(intervalBox, sharpBox)) {
                b.alpha = if (locked) LOCKED_ALPHA else 1f
                b.isEnabled = !locked
            }
            intervalBox.visibility = if (settings.mode == TriggerMode.INTERVAL) View.VISIBLE else View.GONE
            sharpBox.visibility = if (settings.mode == TriggerMode.SHARP) View.VISIBLE else View.GONE
        }
        modeTiles.forEachIndexed { i, t ->
            t.setOnClickListener {
                if (isLocked(modes[i])) return@setOnClickListener showProDialog()
                settings.mode = modes[i]
                refreshModes()
            }
        }
        refreshModes()

        box.addView(divider())

        // Recadrage automatique et sa marge, en mm sur le film (toucher l'icône : 0)
        val marginBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(settingRow(R.drawable.ic_crop, R.string.set_autocrop, settings.autoCrop) { on ->
            settings.autoCrop = on
            marginBox.visibility = if (on) View.VISIBLE else View.GONE
        })
        iconSlider(marginBox, drawable(R.drawable.ic_crop_free), R.string.cd_margin, -1.5f, 3f, 45, 0f,
            { settings.cropMarginMm }, { settings.cropMarginMm = it },
            { String.format(Locale.US, "%+.1f mm", it) }) {}
        marginBox.visibility = if (settings.autoCrop) View.VISIBLE else View.GONE
        box.addView(marginBox, fullWidth())

        // Garder le négatif (sert aux retouches)
        box.addView(settingRow(R.drawable.ic_invert_colors, R.string.set_keep_negative, settings.saveNegative) { on ->
            settings.saveNegative = on
        })

        // Son du déclencheur (imposé dans certains pays)
        box.addView(settingRow(R.drawable.ic_volume_up, R.string.set_sound, soundOn()) { on ->
            settings.shutterSound = on
        }.also { row ->
            if (soundForced()) (row.getChildAt(row.childCount - 1) as SwitchCompat).isEnabled = false
        })

        box.addView(divider())

        // ---- Pro : qualité, RAW, exposition bloquée et sa correction, niveau. Sans Pro, tout le bloc
        // est grisé et un appui n'importe où dessus ouvre l'offre.
        val isPro = pro.isPro
        box.addView(sectionTitle(R.string.set_pro_section).apply { setTextColor(skin.gold) }, fullWidth(top = 4))
        val proBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Qualité JPEG (toucher l'icône : 95)
        iconSlider(proBox, drawable(R.drawable.ic_high_quality), R.string.cd_quality, 80f, 100f, 20, 95f,
            { if (isPro) settings.jpegQuality.toFloat() else 95f }, {
                settings.jpegQuality = it.roundToInt()
                applyQuality()
            }, { "${it.roundToInt()}" }) {}

        // RAW (DNG) : négatif brut à côté de chaque photo ; petit message (lourd, téléphone compatible)
        val rawRow = settingRow(R.drawable.ic_raw_on, R.string.set_raw, settings.raw && isPro && rawSupported != false) { on ->
            settings.raw = on
        }
        if (rawSupported == false) (rawRow.getChildAt(rawRow.childCount - 1) as SwitchCompat).isEnabled = false
        proBox.addView(rawRow)
        proBox.addView(helpText(getString(if (rawSupported == false) R.string.raw_unsupported else R.string.raw_hint)).apply {
            setPadding(dp(38), 0, 0, dp(2))
        }, fullWidth())

        // Exposition bloquée + correction
        lateinit var expoSwitch: SwitchCompat
        val expoRow = settingRow(R.drawable.ic_keep, R.string.set_lock_exposure, currentExposure() != null) { on ->
            if (on == (currentExposure() != null)) return@settingRow
            if (on) {
                if (!lockExposureNow(quiet = true)) expoSwitch.isChecked = false
            } else {
                setExposure(null)
            }
        }
        expoSwitch = expoRow.getChildAt(expoRow.childCount - 1) as SwitchCompat
        proBox.addView(expoRow)
        iconSlider(proBox, drawable(R.drawable.ic_exposure), R.string.cd_exposure_value, -2f, 2f, 12, 0f,
            { expComp() / 3f }, { settings.expComp = (it * 3).roundToInt() },
            { String.format(Locale.US, "%+.1f", it) }) { applyCameraOptions() }

        // Niveau à bulle
        proBox.addView(settingRow(R.drawable.ic_adjust, R.string.set_level, settings.level && isPro) { on ->
            settings.level = on
            refreshLevel()
        })
        box.addView(if (isPro) proBox else lockedGroup(proBox), fullWidth())

        // Achat, ou Pro actif
        if (isPro) {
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
                setCompoundDrawablesRelative(smallIcon(R.drawable.ic_lock, 18), null, null, null)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(skin.onGold)
                compoundDrawablePadding = dp(8)
            }, fullWidth(top = 10))
        }
        var reopen = false // version de test : bascule gratuit / Pro, la fenêtre se reconstruit
        if (pro.isDebugBuild) {
            box.addView(SwitchCompat(this).apply {
                skin.compound(this)
                text = getString(R.string.set_simulate_free)
                isChecked = pro.simulateFree
                setOnCheckedChangeListener { _, checked ->
                    pro.simulateFree = checked // appelle onProChanged()
                    reopen = true
                    settingsDialog?.dismiss()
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

        // Version et empreinte des fichiers (voir app/sources.sha256) : sert à vérifier qu'on a la bonne version.
        box.addView(TextView(this).apply {
            text = "${getString(R.string.app_name)} ${BuildConfig.VERSION_NAME} · ${BuildConfig.SOURCE_ID}"
            skin.help(this)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }, fullWidth())

        settingsDialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener {
                settingsDialog = null
                syncRaw()
                refreshCropPreview()
                refreshLevel()
                updateStatus()
                if (settings.mode != modeBefore) askMicOnFocus = true
                if (reopen) openSettings()
            }
            .showSkinned()
    }

    private var settingsDialog: AlertDialog? = null

    /** Bloc Pro sans Pro : grisé (texte et boutons), un voile transparent ouvre l'offre au moindre appui. */
    private fun lockedGroup(content: View): View = FrameLayout(this).apply {
        content.alpha = LOCKED_ALPHA
        addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(View(this@MainActivity).apply {
            isClickable = true
            contentDescription = getString(R.string.pro_title)
            setOnClickListener { showProDialog() }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun sectionTitle(text: Int): TextView = TextView(this).apply {
        this.text = getString(text)
        skin.section(this)
    }

    /** Tuile : icône et petit libellé ; grisée quand c'est réservé à Pro. */
    private fun tileView(icon: Int, caption: String, locked: Boolean): FrameLayout {
        val box = FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            contentDescription = if (locked) getString(R.string.mode_pro, caption) else caption
            alpha = if (locked) LOCKED_ALPHA else 1f
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(12), dp(2), dp(10))
            isDuplicateParentStateEnabled = true
        }
        val img = ImageView(this).apply { setImageResource(icon) }
        val text = TextView(this).apply {
            this.text = caption
            setSingleLine(true)
        }
        inner.addView(img, LinearLayout.LayoutParams(dp(26), dp(26)))
        inner.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })
        box.addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        skin.tile(box, img, text)
        // Libellés longs (« Kontaktbogen », « Temporizador ») : le texte rétrécit pour tenir dans la tuile.
        text.setAutoSizeTextTypeUniformWithConfiguration(7, 10, 1, TypedValue.COMPLEX_UNIT_SP)
        return box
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

    // ---------------------------------------------------------------- son et niveau

    /** Son du déclencheur : réglage, sauf dans les pays où il est obligatoire. */
    private fun soundForced(): Boolean = Build.VERSION.SDK_INT >= 33 && MediaActionSound.mustPlayShutterSound()

    private fun soundOn(): Boolean = settings.shutterSound || soundForced()

    private var sensors: SensorManager? = null
    private var levelSensor: Sensor? = null
    private val gravity = FloatArray(3)
    private var gravitySeen = false

    private val levelListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // Capteur de gravité déjà lissé ; l'accéléromètre (repli) a besoin d'un lissage plus fort.
            val k = if (e.sensor.type == Sensor.TYPE_GRAVITY) 0.5f else 0.12f
            for (i in 0..2) gravity[i] = if (gravitySeen) gravity[i] + k * (e.values[i] - gravity[i]) else e.values[i]
            gravitySeen = true
            showLevel()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** Niveau affiché (Pro, réglage actif, hors retouche de profil) et capteur branché seulement alors. */
    private fun refreshLevel() {
        val on = settings.level && pro.isPro && editing == null
        levelView.visibility = if (on) View.VISIBLE else View.GONE
        if (!on) return stopLevel()
        if (levelSensor != null) return
        val sm = sensors ?: getSystemService(SensorManager::class.java).also { sensors = it } ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        gravitySeen = false
        if (sm.registerListener(levelListener, sensor, SensorManager.SENSOR_DELAY_UI)) levelSensor = sensor
    }

    private fun stopLevel() {
        if (levelSensor == null) return
        sensors?.unregisterListener(levelListener)
        levelSensor = null
    }

    /** Écart entre la position du téléphone et la référence (à plat, ou calée sur la table). */
    private fun showLevel() {
        val a = LevelView.angles(gravity, settings.levelRef) ?: return
        levelView.set(a[0], a[1])
    }

    /** Appui long sur le niveau : la position actuelle devient la référence (téléphone posé sur la table). */
    private fun calibrateLevel() {
        val g = if (gravitySeen) LevelView.unit(gravity) else null
        if (g == null) return toast(R.string.info_level_hint)
        settings.levelRef = g
        skin.haptic(levelView)
        showLevel()
        toast(R.string.info_level_set)
    }

    // ---------------------------------------------------------------- version Pro

    /** Minuteur, image nette et voix sont réservés à Pro. */
    private fun isLocked(mode: TriggerMode): Boolean = mode != TriggerMode.MANUAL && !pro.isPro

    /**
     * C-41, ECN-2 et N&B se modifient aussi en gratuit (pipette, Auto, réglages) : sans ça, une dominante
     * de couleur ne se corrige pas. Les profils custom sont Pro ; Normal et Inversé ne se modifient pas.
     */
    private fun canEdit(p: Profile): Boolean = p.editable && (p.starter || proActive())

    /** Version gratuite : ce que permettent les profils custom, et l'offre Pro. */
    private fun showCustomInfo() {
        val price = pro.price
        AlertDialog.Builder(this)
            .setTitle(R.string.custom_title)
            .setMessage(R.string.custom_message)
            .setPositiveButton(if (price != null) getString(R.string.pro_buy_price, price) else getString(R.string.pro_buy)) { _, _ ->
                if (!pro.buy()) toast(R.string.err_pro_store)
            }
            .setNegativeButton(R.string.action_later, null)
            .showSkinned()
    }

    private fun onProChanged() {
        if (isDestroyed) return
        if (armed && isLocked(settings.mode)) setArmed(false)
        if (editing == null) rebuildChips()
        refreshLevel()
        applyQuality()
        applyCameraOptions()
        syncRaw()
        updateStatus()
        listenIfVoice()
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
    }

    /** Icône des séries (la même pour toutes), devant leur nom. */
    private fun seriesIcon(): Drawable = smallIcon(R.drawable.ic_grid_on, 20)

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

    /** Menu de la série : son nom, ses vues juste dessous, les actions en tuiles, puis les autres séries. */
    private fun openSeriesMenu() {
        setArmed(false)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(8))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(seriesStore.current()?.name ?: getString(R.string.series_title))
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton(R.string.series_new) { _, _ -> openNewSeries() }
            .setNegativeButton(R.string.action_close, null)
            .create()
        fillSeriesMenu(dialog, list)
        dialog.show()
        skin.dialog(dialog)
    }

    /** Contenu du menu des séries, refait sur place quand on choisit une autre série (le menu reste ouvert). */
    private fun fillSeriesMenu(dialog: AlertDialog, list: LinearLayout) {
        list.removeAllViews()
        val current = seriesStore.current()
        val title = current?.name ?: getString(R.string.series_title)
        dialog.setTitle(title)
        if (dialog.isShowing) skin.retitle(dialog, title) // à l'ouverture, skin.dialog() s'en charge

        // Vues de la série, en bande : toucher une vue la retouche, appui long pour les autres actions
        if (current != null) {
            val items = Media.list(this, current.relativePath)
            val shown = items
                .filter { it.kind == Media.Kind.FRAME || it.kind == Media.Kind.COVER || it.kind == Media.Kind.SHEET }
                .sortedWith(compareBy({ if (it.kind == Media.Kind.FRAME) 1 else if (it.kind == Media.Kind.COVER) 0 else 2 }, { it.index }))
            val frames = shown.filter { it.kind == Media.Kind.FRAME }
            val negatives = items.filter { it.kind == Media.Kind.NEGATIVE }.associateBy { it.index }
            if (shown.isEmpty()) {
                list.addView(helpText(getString(R.string.info_no_frames)).apply { setPadding(0, dp(4), 0, dp(4)) }, fullWidth())
            } else {
                val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val size = dp(76)
                for (item in shown) {
                    val cell = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(2), dp(2), dp(2), dp(2))
                        isClickable = true
                        isFocusable = true
                        contentDescription = reviewLabel(item)
                        skin.press(this)
                    }
                    val img = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(0xFF1A1A1A.toInt())
                    }
                    cell.addView(img, LinearLayout.LayoutParams(size, size))
                    cell.addView(TextView(this).apply {
                        text = reviewLabel(item)
                        skin.value(this)
                        setTextColor(skin.gold)
                        setSingleLine(true)
                        setPadding(0, dp(3), 0, 0)
                    }, LinearLayout.LayoutParams(size, ViewGroup.LayoutParams.WRAP_CONTENT))
                    cell.setOnClickListener {
                        dialog.dismiss()
                        if (item.kind == Media.Kind.FRAME) openRetouch(current, frames, negatives, frames.indexOf(item))
                        else openUri(item.uri)
                    }
                    cell.setOnLongClickListener {
                        dialog.dismiss()
                        reviewActions(current, item)
                        true
                    }
                    strip.addView(cell, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (strip.childCount > 0) marginStart = dp(4)
                    })
                    loadThumb(item.uri, img)
                }
                list.addView(HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(strip)
                }, fullWidth(top = 2))
            }
        }

        // Actions, en tuiles (cadenas or = Pro)
        val tiles = mutableListOf<View>()
        fun tile(icon: Int, caption: Int, proOnly: Boolean = false, active: Boolean = false, run: () -> Unit) {
            val locked = proOnly && !pro.isPro
            tiles += tileView(icon, getString(caption), locked).apply {
                isActivated = active
                setOnClickListener {
                    dialog.dismiss()
                    if (locked) showProDialog() else run()
                }
            }
        }
        if (current != null) {
            tile(R.drawable.ic_share, R.string.tile_share) { shareSeries(current) }
            tile(R.drawable.ic_grid_on, R.string.tile_sheet, proOnly = true) { makeContactSheet(current) }
        }
        tile(R.drawable.ic_add_to_photos, R.string.tile_import, proOnly = true) {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        tile(R.drawable.ic_flip, R.string.tile_mirror, active = currentMirror()) { toggleMirror() }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 4) {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) marginStart = dp(6)
            }
            row.addView(tiles.getOrNull(i) ?: View(this), lp)
        }
        list.addView(row, fullWidth(top = 10))

        // Séries (appui long : retirer de la liste)
        list.addView(divider())
        for (s in seriesStore.all.asReversed()) {
            list.addView(listRow(skin.nameAndCount(s.name, s.count.toString()), s.id == current?.id, icon = true).apply {
                setOnClickListener {
                    if (s.id != current?.id) {
                        switchSeries(s)
                        fillSeriesMenu(dialog, list)
                    }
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
                if (current != null) {
                    switchSeries(null)
                    fillSeriesMenu(dialog, list)
                }
            }
        })
    }

    private fun switchSeries(s: Series?) {
        cancelRetake()
        expoWarned = false
        seriesStore.select(s?.id)
        s?.profileId?.let { id -> store.find(id)?.let { selectProfile(it) } }
        applyCameraOptions() // exposition de la série
        refreshSeriesButton()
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
                val wasCurrent = seriesStore.currentId == s.id
                seriesStore.remove(s)
                if (wasCurrent) {
                    // Plus de série en cours : plus de reprise de vue, et l'exposition hors série reprend la main.
                    cancelRetake()
                    expoWarned = false
                    applyCameraOptions()
                }
                refreshSeriesButton()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSkinned()
    }

    // ---------------------------------------------------------------- reprise d'une vue

    /** Prochaine photo = remplace la vue [index] de la série en cours. */
    private fun startRetake(index: Int) {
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

    private fun onBannerAction() = cancelRetake()

    // ---------------------------------------------------------------- revoir, partager

    private fun reviewLabel(item: Media.Item): String = when (item.kind) {
        Media.Kind.COVER -> getString(R.string.label_cover)
        Media.Kind.SHEET -> getString(R.string.label_sheet)
        else -> String.format(Locale.US, "%02d", item.index)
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
        var after: (() -> Unit)? = { openSeriesMenu() }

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
            val found = EditRender.detectCrop(b, angle, settings.cropMarginMm)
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
            whenWritten { then?.invoke() } // menu rouvert avec les miniatures à jour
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

    /** Planche contact enregistrée dans le dossier de la série, à côté des vues (remplace la précédente). */
    private fun makeContactSheet(series: Series) {
        val frames = Media.list(this, series.relativePath).filter { it.kind == Media.Kind.FRAME }.sortedBy { it.index }
        if (frames.isEmpty()) return toast(R.string.info_no_frames)
        toast(R.string.info_sheet_wait)
        ioExecutor.execute {
            val result = runCatching {
                val sheet = ContactSheet.build(this, series.name, resources.getQuantityString(R.plurals.frames, frames.size, frames.size), frames)
                try {
                    val uri = Media.save(this, sheet, "${series.folder}_planche.jpg", series.relativePath, replace = true)
                    uri to Media.scaled(sheet, 320)
                } finally {
                    sheet.recycle()
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onSuccess { (uri, small) ->
                    freshThumbs.remove(uri)
                    freshThumbs[uri] = small
                    toast(R.string.info_sheet_saved, series.relativePath)
                }.onFailure { toast(R.string.err_sheet, it.message.orEmpty()) }
            }
        }
    }

    /** Négatifs déjà photographiés (boîtier, ancien scan...) traités comme des prises de vue. */
    private fun importNegatives(uris: List<Uri>) {
        if (busy) return toast(R.string.err_busy)
        cancelRetake()
        setArmed(false)
        val series = seriesStore.current()
        val first = (series?.count ?: 0) + 1
        val jobs = uris.indices.map { i -> makeJob(series, first + i, replace = false, suffix = "_${i + 1}") }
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
        val marginMm: Float,
        val saveNegative: Boolean,
        val rotation: Int,
        val mirror: Boolean,
        val relativePath: String,
        val positiveName: String,
        val negativeName: String,
        val seriesId: String?,
        val index: Int,
        val replace: Boolean,
        val profileId: String? = null,
        val rawName: String? = null, // DNG du négatif à enregistrer à côté (null = pas de RAW)
    )

    /** crop = cadre retenu (fractions du négatif entier), null si photo entière. */
    private class ShotResult(
        val uri: Uri,
        val thumb: Bitmap,
        val crop: FloatArray?,
        val hasNegative: Boolean,
    )

    /** Dernière photo gardée en mémoire quelques secondes pour la flèche de rotation (thread ioExecutor seulement). */
    private class LastShot(var positive: Bitmap, val positiveUri: Uri, val negativeUri: Uri?)

    /** Vue concernée par la flèche de rotation (thread principal). */
    private class LastInfo(val seriesId: String?, val index: Int, val hasNegative: Boolean)

    private var lastInfo: LastInfo? = null

    private var lastShot: LastShot? = null

    private fun makeJob(series: Series?, index: Int, replace: Boolean, suffix: String = ""): ShotJob {
        val path = series?.relativePath ?: (Environment.DIRECTORY_PICTURES + "/Negatif")
        val stem = if (series != null) {
            String.format(Locale.US, "%s_%03d", series.folder, index)
        } else {
            "NEG_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + suffix
        }
        return ShotJob(
            matrix = ColorMath.matrix(store.selected()),
            crop = settings.autoCrop,
            marginMm = settings.cropMarginMm,
            saveNegative = settings.saveNegative,
            rotation = currentRotation(),
            mirror = currentMirror(),
            relativePath = path,
            positiveName = "$stem.jpg",
            negativeName = "${stem}_negatif.jpg",
            seriesId = series?.id,
            index = index,
            replace = replace,
            profileId = store.selectedId,
            rawName = if (boundRaw) "${stem}_raw.dng" else null,
        )
    }

    /** Lance une photo ; renvoie false si impossible maintenant (photo en cours, caméra absente...). */
    private fun takePhoto(): Boolean {
        val capture = imageCapture ?: return false
        if (busy || editing != null) return false

        val series = seriesStore.current()
        val retake = retakeIndex
        val job = when {
            retake != null && series != null -> makeJob(series, retake, replace = true)
            else -> makeJob(series, (series?.count ?: 0) + 1, replace = false)
        }

        busy = true
        if (!armed) shutter.isEnabled = false
        hideRotateButton(release = false)
        warnBadExposure()
        ioExecutor.execute { releaseLastShot() } // libère la mémoire avant la nouvelle photo
        if (soundOn()) shutterSound.play(MediaActionSound.SHUTTER_CLICK)
        flashView.animate().cancel()
        flashView.alpha = 0.85f
        flashView.animate().alpha(0f).setStartDelay(0).setDuration(220).start()

        val rawName = job.rawName
        if (rawName != null) {
            takeRawAndJpeg(capture, job, rawName)
            return true
        }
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

    /** RAW demandé (Pro), téléphone compatible et réglage actif. */
    private fun wantRaw(): Boolean = settings.raw && proActive() && rawSupported == true

    /** La caméra est rouverte si le RAW voulu ne correspond plus à celui qui est ouvert. */
    private fun syncRaw() {
        if (camera != null && !busy && wantRaw() != boundRaw) startCamera()
    }

    /**
     * RAW + JPEG d'un seul déclenchement : le DNG va directement dans le dossier de la série (négatif
     * brut, sans traitement), le JPEG passe par un fichier temporaire puis suit le traitement habituel.
     */
    private fun takeRawAndJpeg(capture: ImageCapture, job: ShotJob, rawName: String) {
        if (job.replace) Media.find(this, job.relativePath, rawName)?.let { old -> runCatching { contentResolver.delete(old, null, null) } }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, rawName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.MediaColumns.RELATIVE_PATH, job.relativePath)
        }
        val rawOut = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values,
        ).build()
        val temp = File(cacheDir, "capture_${SystemClock.elapsedRealtimeNanos()}.jpg")
        val jpegOut = ImageCapture.OutputFileOptions.Builder(temp).build()
        val done = AtomicBoolean(false) // le JPEG (ou l'échec) n'est traité qu'une fois
        capture.takePicture(rawOut, jpegOut, ioExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                val isJpeg = results.imageFormat == ImageFormat.JPEG || results.savedUri?.scheme == "file"
                if (!isJpeg) return // le DNG est déjà à sa place
                if (!done.compareAndSet(false, true)) {
                    temp.delete()
                    return
                }
                val result = runCatching { processFile(temp, job) }
                temp.delete()
                runOnUiThread { onSaved(job, result.getOrNull(), result.exceptionOrNull()) }
            }

            override fun onError(exception: ImageCaptureException) {
                if (!done.compareAndSet(false, true)) {
                    runOnUiThread { toast(R.string.err_raw_save) } // la photo est prise, pas le DNG
                    return
                }
                temp.delete()
                runOnUiThread { onSaved(job, null, exception) }
            }
        })
    }

    /** JPEG enregistré par la caméra : décodé, tourné d'après son EXIF, puis traité comme une prise en mémoire. */
    private fun processFile(file: File, job: ShotJob): ShotResult {
        val rotation = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
        val src = BitmapFactory.decodeFile(file.path) ?: throw IOException(getString(R.string.err_unreadable))
        return render(src, rotation, job, keep = true)
    }

    private fun process(image: ImageProxy, job: ShotJob): ShotResult {
        val (rotation, src) = image.use { it.imageInfo.rotationDegrees to it.toBitmap() }
        return render(src, rotation, job, keep = true)
    }

    /**
     * Thread de fond : rotation (capteur + série) et miroir, recadrage, filtre (même matrice
     * que l'aperçu), enregistrement. [src] est libéré.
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

        // 2. Analyse sur une version réduite : recadrage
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
            cropN = AutoCrop.detect(lum, sw, sh)?.let { AutoCrop.withMargin(it, job.marginMm, sw, sh) }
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
        if (job.saveNegative) {
            negativeUri = Media.save(this, out, job.negativeName, job.relativePath, job.replace)
        } else if (job.replace) {
            // Reprise sans négatif : l'ancien négatif de cette vue ne correspond plus à la photo
            // (la retouche repartirait de l'ancienne image et écraserait la nouvelle).
            Media.find(this, job.relativePath, job.negativeName)?.let { old -> runCatching { contentResolver.delete(old, null, null) } }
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
        return ShotResult(uri, small2, crop, negativeUri != null)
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
        lastInfo = LastInfo(job.seriesId, job.index, result.hasNegative)
        sharp.shotDone()
        if (job.replace) cancelRetake()
        // Image mal exposée : le message sur l'exposition bloquée compte plus que « pas de cadre trouvé ».
        if (job.crop && result.crop == null && !armed && !(expoWatch && frameBadlyExposed)) toast(R.string.info_crop_none)
        showRotateButton()
        refreshSeriesButton()
        updateStatus()
    }

    /** Miniature, compteur de la série, retouche de départ et histogramme de pellicule. */
    private fun recordResult(job: ShotJob, result: ShotResult) {
        lastUri = result.uri
        thumb.setImageBitmap(result.thumb)
        freshThumbs.remove(result.uri)
        freshThumbs[result.uri] = result.thumb // la galerie peut tarder à refaire la sienne (reprise = même fichier)
        val series = job.seriesId?.let { id -> seriesStore.all.firstOrNull { it.id == id } } ?: return
        series.count = max(series.count, job.index)
        if (result.hasNegative) {
            series.edits[job.index] = FrameEdit(result.crop ?: CropMath.FULL.copyOf(), 0f, job.profileId)
        } else {
            series.edits.remove(job.index)
        }
        seriesStore.save()
    }

    // ---------------------------------------------------------------- flèche de rotation

    private val hideRotate = Runnable { hideRotateButton(release = true) }

    private fun showRotateButton() {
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
        // Avec le miroir, un quart de tour horaire de la photo = un quart de tour antihoraire avant le miroir.
        val degrees = (currentRotation() + if (currentMirror()) 270 else 90) % 360
        rememberRotation(degrees)
        toast(R.string.info_rotation_next, degrees)
        val info = lastInfo
        ioExecutor.execute {
            val t = runCatching { rotateLastShot() }.getOrNull()
            runOnUiThread {
                if (t == null || isDestroyed) return@runOnUiThread
                thumb.setImageBitmap(t)
                lastUri?.let { freshThumbs[it] = t }
                // Le cadre mémorisé suit le négatif tourné.
                if (info != null && info.hasNegative) rotateEdit(info.seriesId, info.index)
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

    /** Ligne de liste ; [icon] = icône des séries, sinon un blanc de même largeur pour aligner les noms. */
    private fun listRow(label: CharSequence, selected: Boolean, icon: Boolean = false): TextView = TextView(this).apply {
        text = label
        isSelected = selected
        setPadding(dp(14), dp(12), dp(16), dp(12))
        isClickable = true
        isFocusable = true
        layoutParams = fullWidth(top = 6)
        skin.row(this)
        val start = if (icon) seriesIcon() else android.graphics.drawable.ColorDrawable(0).apply { setBounds(0, 0, dp(20), dp(20)) }
        setCompoundDrawablesRelative(start, null, null, null)
        compoundDrawableTintList = skin.states(skin.text)
        compoundDrawablePadding = dp(10)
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

    /** Un seul fil, arrêté après 10 s sans travail (rien à fermer à la sortie de l'appli). */
    private fun serialExecutor(): ExecutorService =
        ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue()).apply { allowCoreThreadTimeOut(true) }

    private companion object {
        /** Taille du carré de pipette, en fraction du petit côté de l'aperçu. */
        const val RETICLE_FRACTION = 0.06f

        /** Opacité de ce qui est réservé à Pro (grisé). */
        const val LOCKED_ALPHA = 0.38f

        /** Durée d'affichage de la flèche de rotation après une photo. */
        const val ROTATE_WINDOW_MS = 6000L
    }
}
