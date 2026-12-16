package com.amitic.vr

import android.Manifest
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Rect
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.text.Editable
import android.text.TextWatcher
import android.content.pm.ApplicationInfo
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var root: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var panel: TextView
    private lateinit var airPointer: TextView
    private var pinchActive = false
    private lateinit var motionReadout: TextView
    private lateinit var gestureReadout: TextView
    private lateinit var sensorManager: SensorManager
    private var rotationSensor: Sensor? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraRunning = false
    private var analysis: ImageAnalysis? = null
    private var gestureRecognizer: GestureRecognizer? = null
    private lateinit var cameraExecutor: ExecutorService
    private var currentMode = "AR"
    private var lastGesture = ""
    private var lastGestureAt = 0L
    private var panelVisible = true
    private var pinchScale = 1f
    private lateinit var libraryPanel: LinearLayout
    private lateinit var appGrid: GridLayout
    private lateinit var appSearch: EditText
    private var launchableApps: List<ApplicationInfo> = emptyList()
    private var previousWristX = Float.NaN
    private var previousWristY = Float.NaN
    private var previousWristAt = 0L
    private var lastAirSwipeAt = 0L
    private lateinit var controlsBar: LinearLayout
    private lateinit var tutorialCard: TextView
    private var tutorialStep = 0
    private val tutorialSteps = listOf(
        "OPEN PALM  — show your open hand to reveal the floating panel",
        "VICTORY ✌️  — enter immersive single-screen VR",
        "THUMB UP 👍  — open Cinema mode",
        "POINT UP ☝️  — open your phone app library",
        "CLOSED FIST ✊  — hide the floating panel",
        "PINCH  — resize the floating panel",
        "AIR SWIPE RIGHT  — open app library",
        "AIR SWIPE LEFT  — close app library",
        "THUMB DOWN 👎  — return to hands-free control mode"
    )
    private lateinit var vrContainer: LinearLayout
    private lateinit var vrLeftEye: TextView
    private lateinit var vrRightEye: TextView

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else status.text = "Camera permission denied. Enable it in Android Settings."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        cameraExecutor = Executors.newSingleThreadExecutor()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        setupGestureRecognizer()

        root = FrameLayout(this).apply { setBackgroundColor(0xFF05070B.toInt()) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val header = makeLabel("AMITIC VR 4.0  •  HANDS-FREE SPACE INTERFACE", 15f)
        root.addView(header, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.START
            setMargins(14, 12, 0, 0)
        })

        status = makeLabel("Starting camera…", 12f)
        root.addView(status, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.END
            setMargins(0, 12, 14, 0)
        })

        panel = TextView(this).apply {
            text = "AMITIC FLOATING PANEL\nHead tracking • Drag to reposition\nHand gestures • Pinch to scale"
            textSize = 16f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(26, 22, 26, 22)
            setBackgroundColor(0xE6172A3A.toInt())
            elevation = 18f
            gravity = Gravity.CENTER
        }
        root.addView(panel, FrameLayout.LayoutParams(440, 220).apply { gravity = Gravity.CENTER })
        makePanelDraggable(panel)
        airPointer = TextView(this).apply {
            text = "●"
            textSize = 25f
            setTextColor(0xFF65E8FF.toInt())
            setShadowLayer(14f, 0f, 0f, 0xFF65E8FF.toInt())
            visibility = View.GONE
            elevation = 60f
        }
        root.addView(airPointer, FrameLayout.LayoutParams(52, 52))
        createAppLibrary()

        motionReadout = makeLabel("MOTION  PITCH 0°  •  ROLL 0°", 12f)
        root.addView(motionReadout, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            setMargins(14, 0, 0, 100)
        })

        gestureReadout = makeLabel("HAND GESTURE: waiting for camera", 12f)
        root.addView(gestureReadout, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            setMargins(0, 0, 14, 100)
        })

        controlsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(5, 5, 5, 5)
            setBackgroundColor(0xDD08121D.toInt())
        }
        listOf("AR", "VR", "CINEMA", "MOTION", "HAND", "APPS").forEach { mode ->
            val b = Button(this).apply {
                text = mode
                textSize = 10f
                isAllCaps = false
                setPadding(4, 0, 4, 0)
                setOnClickListener { if (mode == "APPS") openAppLibrary() else setMode(mode) }
            }
            controlsBar.addView(b, LinearLayout.LayoutParams(0, 54, 1f))
        }
        root.addView(controlsBar, FrameLayout.LayoutParams(-1, 62).apply {
            gravity = Gravity.BOTTOM
            setMargins(8, 0, 8, 12)
        })

        setContentView(root)
        createVrStereoView()
        createTutorialOverlay()
        setMode("HAND")
        requestCamera()
    }

    private fun createVrStereoView() {
        // One continuous full-screen VR scene. No left/right split panels.
        vrContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(0xFF020711.toInt())
        }
        vrLeftEye = TextView(this).apply {
            text = "AMITIC VR\n\nIMMERSIVE SPACE\n\nOpen Palm • show interface\nPinch • resize panel\nMove hand • reposition panel\nPoint Up • app library"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(34, 34, 34, 34)
            setBackgroundColor(0xE6102034.toInt())
            elevation = 28f
        }
        // Kept as an unused compatibility view; it is never attached or displayed.
        vrRightEye = TextView(this)
        vrContainer.addView(vrLeftEye, LinearLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.82f).toInt(),
            (resources.displayMetrics.heightPixels * 0.58f).toInt()
        ).apply { gravity = Gravity.CENTER })
        root.addView(vrContainer, FrameLayout.LayoutParams(-1, -1))
    }

    private fun createTutorialOverlay() {
        tutorialCard = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(30, 26, 30, 26)
            setBackgroundColor(0xE6192D42.toInt())
            elevation = 40f
        }
        root.addView(tutorialCard, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.72f).toInt(), -2, Gravity.CENTER))
        showTutorialStep()
    }

    private fun showTutorialStep() {
        if (!::tutorialCard.isInitialized) return
        tutorialCard.visibility = if (tutorialStep < tutorialSteps.size) View.VISIBLE else View.GONE
        if (tutorialStep < tutorialSteps.size) {
            tutorialCard.text = "TRY GESTURES\n\n${tutorialStep + 1} / ${tutorialSteps.size}\n${tutorialSteps[tutorialStep]}\n\nNo screen touch needed"
        } else {
            status.text = "GESTURE TOUR COMPLETE • HANDS-FREE CONTROL READY"
            tutorialCard.visibility = View.GONE
        }
    }

    private fun advanceTutorial() {
        if (tutorialStep < tutorialSteps.size) {
            tutorialStep++
            showTutorialStep()
        }
    }

    private fun makeLabel(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(0xFFFFFFFF.toInt())
        setPadding(14, 10, 14, 10)
        setBackgroundColor(0xCC101820.toInt())
    }

    private fun setupGestureRecognizer() {
        try {
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setResultListener { result: GestureRecognizerResult, _ ->
                    runOnUiThread { handleGestureResult(result) }
                }
                .setErrorListener { error ->
                    runOnUiThread { gestureReadout.text = "HAND MODEL: ${error.message ?: "error"}" }
                }
                .build()
            gestureRecognizer = GestureRecognizer.createFromOptions(this, options)
        } catch (error: Exception) {
            gestureReadout.text = "HAND MODEL UNAVAILABLE"
        }
    }

    private fun setMode(mode: String) {
        currentMode = mode
        lastGesture = ""
        controlsBar.visibility = if (mode == "HAND" || mode == "VR") View.GONE else View.VISIBLE
        vrContainer.visibility = if (mode == "VR") View.VISIBLE else View.GONE
        panel.visibility = if (mode == "VR") View.GONE else View.VISIBLE
        previousWristX = Float.NaN
        previousWristY = Float.NaN
        when (mode) {
            "AR" -> {
                panelVisible = true
                previewView.visibility = View.VISIBLE
                panel.visibility = View.VISIBLE
                panel.text = "AMITIC AR PANEL\nCamera passthrough + floating overlay\nTilt • Drag • Pinch"
                status.text = "MODE: AR OVERLAY"
            }
            "VR" -> {
                panelVisible = true
                previewView.visibility = View.GONE
                panel.text = "AMITIC VR VIEWER"
                vrLeftEye.text = "AMITIC VR\n\nIMMERSIVE SPACE\n\nFloating interface • Hand tracking\nPinch to resize • Air movement to control"
                vrRightEye.text = ""
                status.text = "MODE: STEREO VR • USE A PHONE VR VIEWER"
            }
            "CINEMA" -> {
                panelVisible = true
                previewView.visibility = View.VISIBLE
                panel.visibility = View.VISIBLE
                panel.text = "AMITIC CINEMA\nWide-screen floating theatre panel\nGesture control active"
                panel.textSize = 20f
                status.text = "MODE: CINEMA THEATRE"
            }
            "MOTION" -> {
                panelVisible = true
                previewView.visibility = View.VISIBLE
                panel.visibility = View.VISIBLE
                panel.text = "MOTION CONTROL\nPhone orientation moves this panel\nPitch and roll shown below"
                status.text = "MODE: GYROSCOPE CONTROL"
            }
            "HAND" -> {
                panelVisible = true
                previewView.visibility = View.VISIBLE
                panel.visibility = View.VISIBLE
                panel.text = "HAND CONTROL ACTIVE\nAir gestures control AMITIC VR"
                status.text = "MODE: FRONT CAMERA HAND TRACKING"
            }
        }
        if (cameraRunning) {
            cameraProvider?.unbindAll()
            startCamera()
        }
    }

    private fun createAppLibrary() {
        libraryPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 16)
            setBackgroundColor(0xF0121D2B.toInt())
            elevation = 32f
            visibility = View.GONE
        }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(makeLabel("PHONE APP LIBRARY", 18f), LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(Button(this).apply {
            text = "CLOSE  ✕"; isAllCaps = false
            setOnClickListener { closeAppLibrary() }
        }, LinearLayout.LayoutParams(-2, 48))
        libraryPanel.addView(titleRow)
        appSearch = EditText(this).apply {
            hint = "Search apps on this phone…"; setSingleLine(true); textSize = 15f
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFFB7C5D4.toInt())
            setPadding(14, 6, 14, 6); setBackgroundColor(0xFF263647.toInt())
        }
        libraryPanel.addView(appSearch, LinearLayout.LayoutParams(-1, 52).apply { topMargin = 10; bottomMargin = 8 })
        val scroll = ScrollView(this)
        appGrid = GridLayout(this).apply { columnCount = 4; useDefaultMargins = true }
        scroll.addView(appGrid)
        libraryPanel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(libraryPanel, FrameLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.86f).toInt(),
            (resources.displayMetrics.heightPixels * 0.82f).toInt(), Gravity.CENTER
        ))
        appSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refreshAppGrid(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        loadPhoneApps()
    }

    private fun loadPhoneApps() {
        launchableApps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { packageManager.getLaunchIntentForPackage(it.packageName) != null }
            .sortedBy { packageManager.getApplicationLabel(it).toString().lowercase() }
        refreshAppGrid(appSearch.text?.toString().orEmpty())
    }

    private fun refreshAppGrid(query: String) {
        if (!::appGrid.isInitialized) return
        appGrid.removeAllViews()
        val filtered = launchableApps.filter { packageManager.getApplicationLabel(it).toString().contains(query, ignoreCase = true) }
        filtered.forEachIndexed { index, info ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(6, 10, 6, 10); setBackgroundColor(0xFF1B2A3A.toInt())
                isClickable = true; isFocusable = true
                setOnClickListener {
                    val launch = packageManager.getLaunchIntentForPackage(info.packageName)
                    if (launch != null) {
                        closeAppLibrary()
                        try {
                            // Request a separate freeform window where the Android
                            // device/desktop shell supports launch bounds (e.g. DeX).
                            val width = (resources.displayMetrics.widthPixels / 2).coerceAtLeast(1)
                            val height = (resources.displayMetrics.heightPixels / 2).coerceAtLeast(1)
                            val slot = index % 4
                            val left = (slot % 2) * width
                            val top = (slot / 2) * height
                            val bounds = Rect(left, top, left + width, top + height)
                            launch.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                            val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
                            startActivity(launch, options.toBundle())
                        } catch (_: Exception) {
                            try { startActivity(launch) } catch (_: Exception) {
                                status.text = "Could not open " + packageManager.getApplicationLabel(info)
                            }
                        }
                    }
                }
            }
            item.addView(ImageView(this).apply {
                setImageDrawable(packageManager.getApplicationIcon(info)); scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(52, 52))
            item.addView(TextView(this).apply {
                text = packageManager.getApplicationLabel(info).toString(); textSize = 11f
                maxLines = 2; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt()); setPadding(2, 6, 2, 0)
            }, LinearLayout.LayoutParams(-1, -2))
            val params = GridLayout.LayoutParams().apply {
                width = 0; height = 112
                columnSpec = GridLayout.spec(index % 4, 1f)
                rowSpec = GridLayout.spec(index / 4)
                setMargins(5, 5, 5, 5)
            }
            appGrid.addView(item, params)
        }
        if (filtered.isEmpty()) appGrid.addView(TextView(this).apply {
            text = "No matching apps found"; textSize = 15f; setTextColor(0xFFFFFFFF.toInt()); setPadding(18, 24, 18, 24)
        })
    }

    private fun openAppLibrary() {
        if (!::libraryPanel.isInitialized) return
        if (launchableApps.isEmpty()) loadPhoneApps()
        libraryPanel.visibility = View.VISIBLE
        libraryPanel.bringToFront()
        status.text = "PHONE APP LIBRARY • " + launchableApps.size + " APPS"
        appSearch.clearFocus()
    }

    private fun closeAppLibrary() {
        if (::libraryPanel.isInitialized) libraryPanel.visibility = View.GONE
    }

    private fun detectAirSwipe(landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>): String? {
        if (landmarks.isEmpty()) return null
        val x = landmarks[0].x()
        val y = landmarks[0].y()
        val now = SystemClock.elapsedRealtime()
        if (previousWristX.isNaN() || previousWristAt == 0L || now - previousWristAt > 900L) {
            previousWristX = x
            previousWristY = y
            previousWristAt = now
            return null
        }
        val elapsed = now - previousWristAt
        if (elapsed < 160L) return null
        val dx = x - previousWristX
        val dy = y - previousWristY
        previousWristX = x
        previousWristY = y
        previousWristAt = now
        if (now - lastAirSwipeAt < 850L) return null
        val swipe = when {
            dx > 0.22f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f -> "RIGHT"
            dx < -0.22f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f -> "LEFT"
            dy < -0.22f && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.25f -> "UP"
            dy > 0.22f && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.25f -> "DOWN"
            else -> null
        }
        if (swipe != null) lastAirSwipeAt = now
        return swipe
    }

    private fun makePanelDraggable(view: View) {
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var initialDistance = 0f
        var initialWidth = 0
        var initialHeight = 0
        view.setOnTouchListener { v, event ->
            val lp = v.layoutParams as FrameLayout.LayoutParams
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = if (lp.gravity == (Gravity.CENTER)) (root.width - v.width) / 2f else lp.leftMargin.toFloat()
                    startY = if (lp.gravity == (Gravity.CENTER)) (root.height - v.height) / 2f else lp.topMargin.toFloat()
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        initialDistance = touchDistance(event)
                        initialWidth = v.width
                        initialHeight = v.height
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount >= 2 && initialDistance > 0f) {
                        val scale = (touchDistance(event) / initialDistance).coerceIn(0.65f, 1.8f)
                        lp.width = (initialWidth * scale).toInt().coerceIn(220, root.width.coerceAtLeast(220))
                        lp.height = (initialHeight * scale).toInt().coerceIn(120, root.height.coerceAtLeast(120))
                        lp.gravity = Gravity.TOP or Gravity.START
                        v.layoutParams = lp
                    } else if (event.pointerCount == 1) {
                        lp.gravity = Gravity.TOP or Gravity.START
                        lp.leftMargin = (startX + event.rawX - downX).toInt().coerceIn(0, (root.width - v.width).coerceAtLeast(0))
                        lp.topMargin = (startY + event.rawY - downY).toInt().coerceIn(0, (root.height - v.height).coerceAtLeast(0))
                        v.layoutParams = lp
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    initialDistance = 0f
                    true
                }
                else -> true
            }
        }
    }

    private fun touchDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return sqrt(dx * dx + dy * dy)
    }

    private fun requestCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analyzer = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analyzer.setAnalyzer(cameraExecutor) { imageProxy -> analyzeFrame(imageProxy) }
                analysis = analyzer
                cameraProvider?.unbindAll()
                val selector = if (currentMode == "HAND" || currentMode == "VR" || tutorialStep < tutorialSteps.size) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider?.bindToLifecycle(this, selector, preview, analyzer)
                cameraRunning = true
                status.text = "CAMERA LIVE • HAND MODEL ${if (gestureRecognizer != null) "READY" else "OFF"}"
            } catch (error: Exception) {
                status.text = "Camera error: ${error.localizedMessage ?: "unknown"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(proxy: ImageProxy) {
        try {
            val bitmap = proxy.toBitmap()
            val mpImage = BitmapImageBuilder(bitmap).build()
            gestureRecognizer?.recognizeAsync(mpImage, SystemClock.uptimeMillis())
        } catch (_: Exception) {
        } finally {
            proxy.close()
        }
    }

    private fun handleGestureResult(result: GestureRecognizerResult) {
        val landmarks = result.landmarks().firstOrNull()
        if ((currentMode == "HAND" || currentMode == "VR" || tutorialStep < tutorialSteps.size) && landmarks != null) {
            val swipe = detectAirSwipe(landmarks)
            if (swipe != null) {
                gestureReadout.text = "AIR SWIPE " + swipe
                when (swipe) { "RIGHT", "DOWN" -> { openAppLibrary(); if (tutorialStep == 6) advanceTutorial() }; "LEFT", "UP" -> { closeAppLibrary(); if (tutorialStep == 7) advanceTutorial() } }
                return
            }
        } else { previousWristX = Float.NaN; previousWristY = Float.NaN }
        var label = result.gestures().firstOrNull()?.firstOrNull()?.categoryName() ?: "None"
        var pinching = false
        if (landmarks != null && landmarks.size > 8) {
            val dx = landmarks[4].x() - landmarks[8].x()
            val dy = landmarks[4].y() - landmarks[8].y()
            val distance = sqrt(dx * dx + dy * dy)
            pinching = distance < 0.065f
            if (pinching) {
                label = "Pinch"
                // Thumb-index opening controls the active floating surface size.
                pinchScale = (0.8f + (distance / 0.065f) * 0.55f).coerceIn(0.8f, 1.35f)
                val target = if (currentMode == "VR") vrLeftEye else panel
                target.scaleX = pinchScale
                target.scaleY = pinchScale
            }
            updateAirPointer(landmarks, pinching)
        } else {
            airPointer.visibility = View.GONE
            pinchActive = false
        }
        gestureReadout.text = "HAND GESTURE: $label"
        if (label == "None") lastGesture = ""
        if ((currentMode != "HAND" && currentMode != "VR" && tutorialStep >= tutorialSteps.size) || label == "None" || label == lastGesture) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastGestureAt < 1100L) return
        lastGesture = label
        lastGestureAt = now
        if (tutorialStep < tutorialSteps.size) {
            val expected = when (tutorialStep) { 0 -> "Open_Palm"; 1 -> "Victory"; 2 -> "Thumb_Up"; 3 -> "Pointing_Up"; 4 -> "Closed_Fist"; 5 -> "Pinch"; 8 -> "Thumb_Down"; else -> "" }
            if (label == expected && expected.isNotEmpty()) advanceTutorial()
        }
        when (label) {
            "Open_Palm" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                if (currentMode == "VR") vrLeftEye.visibility = View.VISIBLE
                panel.text = "OPEN PALM DETECTED\nPanel shown"
            }
            "Closed_Fist" -> {
                panelVisible = false
                panel.visibility = View.INVISIBLE
                if (currentMode == "VR") vrLeftEye.visibility = View.INVISIBLE
                closeAppLibrary()
            }
            "Pointing_Up" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                panel.text = "POINT DETECTED\nOpening phone app library"
                openAppLibrary()
            }
            "Victory" -> setMode("VR")
            "Thumb_Up" -> setMode("CINEMA")
            "Thumb_Down" -> setMode("HAND")
            "ILoveYou" -> setMode("MOTION")
        }
    }

    /**
     * Camera-based air pointer. Pinch grabs and repositions the active surface;
     * thumb/index opening scales it. This is 2D hand interaction, not headset 6DoF.
     */
    private fun updateAirPointer(
        landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>,
        pinching: Boolean
    ) {
        if (root.width <= 0 || root.height <= 0 || landmarks.size <= 8) return
        val tip = landmarks[8]
        val x = ((1f - tip.x()) * root.width).coerceIn(0f, root.width.toFloat())
        val y = (tip.y() * root.height).coerceIn(0f, root.height.toFloat())
        airPointer.visibility = View.VISIBLE
        airPointer.x = (x - airPointer.width / 2f).coerceIn(0f, (root.width - airPointer.width).coerceAtLeast(0).toFloat())
        airPointer.y = (y - airPointer.height / 2f).coerceIn(0f, (root.height - airPointer.height).coerceAtLeast(0).toFloat())

        val target: View = if (currentMode == "VR") vrLeftEye else panel
        if (pinching) {
            val targetX = (x - target.width / 2f).coerceIn(0f, (root.width - target.width).coerceAtLeast(0).toFloat())
            val targetY = (y - target.height / 2f).coerceIn(0f, (root.height - target.height).coerceAtLeast(0).toFloat())
            target.x = targetX
            target.y = targetY
            pinchActive = true
        } else if (pinchActive) {
            pinchActive = false
            status.text = "AIR GRAB RELEASED • PANEL PLACED"
        }
    }

    private fun stopCamera() {
        cameraProvider?.unbindAll()
        cameraRunning = false
        status.text = "CAMERA STOPPED"
    }

    override fun onResume() {
        super.onResume()
        rotationSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        val matrix = FloatArray(9)
        val orientation = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        SensorManager.getOrientation(matrix, orientation)
        val pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
        val roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
        if (currentMode == "MOTION" || currentMode == "AR" || currentMode == "VR") {
            if (currentMode == "VR" && ::vrContainer.isInitialized) {
                vrLeftEye.translationX = (-roll * 2f - 4f).coerceIn(-120f, 120f)
                vrRightEye.translationX = 0f
                vrLeftEye.translationY = (pitch * 2f).coerceIn(-120f, 120f)
                vrRightEye.translationY = 0f
            }
            panel.translationX = (-roll * 2f).coerceIn(-110f, 110f)
            panel.translationY = (pitch * 2f).coerceIn(-110f, 110f)
            panel.rotation = (-roll * 0.12f).coerceIn(-8f, 8f)
        }
        motionReadout.text = "MOTION  PITCH ${pitch.toInt()}°  •  ROLL ${roll.toInt()}°"
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        sensorManager.unregisterListener(this)
        gestureRecognizer?.close()
        if (::cameraExecutor.isInitialized) cameraExecutor.shutdown()
        super.onDestroy()
    }
}
