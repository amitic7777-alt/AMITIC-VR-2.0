package com.amitic.vr

import android.Manifest
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Context
import android.media.AudioManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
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
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var root: FrameLayout
    private lateinit var homeOverlay: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var panel: TextView
    private lateinit var airPointer: TextView
    private var pinchActive = false
    private var pinchStartedAt = 0L
    private var lastPinchAt = 0L
    private var pinchTapCount = 0
    private var pinchDownX = 0f
    private var pinchDownY = 0f
    private var pinchHoldTriggered = false
    private var previousTwoHandDistance = 0f
    private var previousTwoHandAngle = 0f
    private var lastHandSeenAt = 0L
    private lateinit var systemMenu: LinearLayout
    private lateinit var palmHud: TextView
    private var hudVisible = false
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
    private lateinit var workspaceBrowser: FrameLayout
    private lateinit var browserView: WebView
    private lateinit var browserAddress: EditText
    private var launchableApps: List<ApplicationInfo> = emptyList()
    private var previousWristX = Float.NaN
    private var previousWristY = Float.NaN
    private var previousWristAt = 0L
    private var lastAirSwipeAt = 0L
    private var pinchDistanceThreshold = 0.055f
    private var swipeDistanceThreshold = 0.22f
    private lateinit var controlsBar: LinearLayout
    private lateinit var tutorialCard: TextView
    private var tutorialStep = 0
    private val tutorialSteps = listOf(
        "☝️ INDEX POINT — move one index finger to steer the air cursor",
        "👌 QUICK PINCH — tap thumb + index briefly to select",
        "🤏 PINCH HOLD — keep the pinch closed and move to grab and drag",
        "↔️ AIR SWIPE — sweep your wrist left/right to navigate browser pages",
        "⬆️ SWIPE UP — open the app library; swipe down to dismiss it",
        "🖐️ OPEN PALM — show the status HUD",
        "✊ CLOSED FIST — hide the active floating panel",
        "🎯 RECENTER — hold a steady pinch for 2 seconds to recenter"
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

        val header = makeLabel("AMITIC AR 4.9  •  YOUR PERSONAL SPACE", 15f)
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
            background = glassDrawable(0xAE0D1B29.toInt(), 24f, 0x88FFFFFF.toInt())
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
        createSystemOverlays()
        createAppLibrary()
        createWorkspaceBrowserWindow()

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
            background = glassDrawable(0xB5081522.toInt(), 24f, 0x77FFFFFF)
        }
        listOf("WORKSPACE", "HAND", "APPS", "BROWSER", "RECENTER").forEach { mode ->
            val b = Button(this).apply {
                text = mode
                textSize = 10f
                isAllCaps = false
                setTextColor(0xFFF1F7FC.toInt())
                backgroundTintList = android.content.res.ColorStateList.valueOf(0x664B6C86)
                setPadding(4, 0, 4, 0)
                setOnClickListener { when (mode) { "APPS" -> openAppLibrary(); "BROWSER" -> openInWorkspaceBrowser("https://www.google.com"); "RECENTER" -> recenterWorkspace(); "WORKSPACE" -> setMode("AR"); else -> setMode(mode) } }
            }
            controlsBar.addView(b, LinearLayout.LayoutParams(0, 54, 1f))
        }
        root.addView(controlsBar, FrameLayout.LayoutParams(-1, 62).apply {
            gravity = Gravity.BOTTOM
            setMargins(8, 0, 8, 12)
        })

        setContentView(root)
        // AR workspace uses one continuous camera passthrough surface.
        tutorialStep = 0
        createTutorialOverlay()
        createHomeExperience()
        tutorialCard.bringToFront()
        airPointer.bringToFront()
        setMode("HAND")
        requestCamera()
    }


    private fun createHomeExperience() {
        // Transparent dashboard over the live CameraX preview (no synthetic wallpaper).
        homeOverlay = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
        }
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 12, 22, 12) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brand.addView(ImageView(this).apply {
            setImageResource(R.drawable.amitic_vr_logo_real); scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "AMITIC VR logo"
        }, LinearLayout.LayoutParams(56, 48))
        val titleStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        titleStack.addView(TextView(this).apply {
            text = "AMITIC AR"; textSize = 20f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt()); letterSpacing = 0.04f
        })
        titleStack.addView(TextView(this).apply {
            text = "LIQUID GLASS • SPATIAL WORKSPACE"; textSize = 9f; setTextColor(0xFFB9D0E2.toInt()); letterSpacing = 0.14f
        })
        brand.addView(titleStack, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 7 })
        top.addView(brand, LinearLayout.LayoutParams(0, 50, 1f))
        top.addView(TextView(this).apply {
            text = "●  CAMERA PASSTHROUGH"; textSize = 10f; setTextColor(0xFFEAF7FF.toInt())
            gravity = Gravity.CENTER; setPadding(14, 9, 14, 9)
            background = glassDrawable(0x88304456.toInt(), 22f, 0x667BE3FF)
        })
        shell.addView(top)

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(5, 8, 5, 8)
            background = glassDrawable(0x80202D3C.toInt(), 26f, 0x66FFFFFF)
        }
        fun railItem(glyph: String, label: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                isClickable = true; isFocusable = true; setPadding(4, 7, 4, 7)
                background = glassDrawable(0x443D6B87, 18f, 0x447BCBFF)
                setOnClickListener { action() }
            }
            item.addView(TextView(this).apply {
                text = glyph; textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
            }, LinearLayout.LayoutParams(48, 34))
            item.addView(TextView(this).apply {
                text = label; textSize = 8f; gravity = Gravity.CENTER; setTextColor(0xFFD4E5F2.toInt())
            })
            rail.addView(item, LinearLayout.LayoutParams(56, 58).apply { topMargin = 4; bottomMargin = 4 })
        }
        railItem("⌂", "HOME") { setMode("HAND") }
        railItem("▦", "APPS") { openAppLibrary() }
        railItem("▣", "CINEMA") { setMode("CINEMA") }
        railItem("☰", "MENU") { openSystemMenu() }
        body.addView(rail, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = 16 })

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        content.addView(TextView(this).apply {
            text = "Your world. Your floating workspace."; textSize = 23f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt()); letterSpacing = 0.01f
            setShadowLayer(8f, 0f, 2f, 0xAA000000.toInt())
        })
        content.addView(TextView(this).apply {
            text = "Rear camera passthrough • One-hand gestures • Floating web windows"; textSize = 12f
            setTextColor(0xFFE0ECF5.toInt()); setPadding(0, 2, 0, 10)
        })
        val cards = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun experienceCard(icon: String, name: String, sub: String, click: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(13, 9, 13, 9)
                background = glassDrawable(0xA5122030.toInt(), 22f, 0x77FFFFFF)
                isClickable = true; isFocusable = true; elevation = 10f; setOnClickListener { click() }
            }
            card.addView(TextView(this).apply {
                text = icon; textSize = 25f; setTextColor(0xFF9DDEFF.toInt())
            }, LinearLayout.LayoutParams(-1, 31))
            card.addView(TextView(this).apply {
                text = name; textSize = 14f; typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
            })
            card.addView(TextView(this).apply {
                text = sub; textSize = 10f; maxLines = 1; setTextColor(0xFFBFD0DE.toInt())
            })
            cards.addView(card, LinearLayout.LayoutParams(0, 104, 1f).apply { leftMargin = 4; rightMargin = 4 })
        }
        experienceCard("▦", "All apps", "Open phone apps") { openAppLibrary() }
        experienceCard("▣", "Cinema", "Big-screen mode") { setMode("CINEMA") }
        experienceCard("✋", "Hand control", "Gesture workspace") { setMode("HAND") }
        content.addView(cards)

        content.addView(TextView(this).apply {
            text = "QUICK LAUNCH"; textSize = 9f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            letterSpacing = 0.16f; setTextColor(0xFFD8E8F4.toInt()); setPadding(4, 10, 0, 4)
        })
        val quickApps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val quick = launchableApps.take(4)
        quick.forEach { info ->
            val app = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(9, 5, 12, 5)
                background = glassDrawable(0x77202F40.toInt(), 18f, 0x55FFFFFF)
                isClickable = true; isFocusable = true
                setOnClickListener {
                    val appName = packageManager.getApplicationLabel(info).toString()
                    val webUrl = supportedWebAppUrl(appName)
                    if (webUrl != null) openInWorkspaceBrowser(webUrl)
                    else openInWorkspaceBrowser("https://www.google.com/search?q=" + android.net.Uri.encode("$appName official web app"))
                }
            }
            app.addView(ImageView(this).apply {
                setImageDrawable(packageManager.getApplicationIcon(info)); scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(34, 34))
            app.addView(TextView(this).apply {
                text = packageManager.getApplicationLabel(info).toString(); textSize = 10f
                maxLines = 1; setTextColor(0xFFFFFFFF.toInt()); setPadding(7, 0, 0, 0)
            })
            quickApps.addView(app, LinearLayout.LayoutParams(0, 44, 1f).apply { leftMargin = 4; rightMargin = 4 })
        }
        if (quick.isEmpty()) quickApps.addView(TextView(this).apply {
            text = "Open All Apps to see your installed apps"; textSize = 11f; setTextColor(0xFFE1ECF5.toInt())
        })
        content.addView(quickApps)
        body.addView(content, LinearLayout.LayoutParams(0, -1, 1f))
        shell.addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 5; bottomMargin = 6 })

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(9, 6, 9, 6)
            background = glassDrawable(0xB20B1725.toInt(), 25f, 0x77FFFFFF); elevation = 14f
        }
        fun dockItem(label: String, glyph: String, action: () -> Unit) {
            dock.addView(TextView(this).apply {
                text = "$glyph  $label"; textSize = 10f; gravity = Gravity.CENTER
                setTextColor(0xFFF2F8FC.toInt()); setPadding(10, 9, 10, 9)
                background = glassDrawable(0x66344F66, 18f, 0x337BCBFF)
                isClickable = true; isFocusable = true; setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, 40, 1f).apply { leftMargin = 4; rightMargin = 4 })
        }
        dockItem("Home", "⌂") { setMode("HAND") }
        dockItem("Apps", "▦") { openAppLibrary() }
        dockItem("Cinema", "▣") { setMode("CINEMA") }
        dockItem("Hand", "✋") { setMode("HAND") }
        dockItem("Recenter", "⟳") { recenterWorkspace() }
        shell.addView(dock)
        homeOverlay.addView(shell, FrameLayout.LayoutParams(-1, -1))
        root.addView(homeOverlay, FrameLayout.LayoutParams(-1, -1))
        homeOverlay.bringToFront()
        airPointer.bringToFront()
    }

    private fun glassDrawable(color: Int, radius: Float = 20f, stroke: Int = -1711276033): android.graphics.drawable.GradientDrawable {
        // Liquid-glass look: translucent layered tint, diagonal sheen and a bright hairline rim.
        val a = android.graphics.Color.alpha(color)
        val r = android.graphics.Color.red(color)
        val g = android.graphics.Color.green(color)
        val b = android.graphics.Color.blue(color)
        val sheen = android.graphics.Color.argb((a * 0.72f).toInt().coerceAtMost(255),
            (r + 255) / 2, (g + 255) / 2, (b + 255) / 2)
        val deep = android.graphics.Color.argb((a * 0.92f).toInt(),
            (r * 0.72f).toInt(), (g * 0.78f).toInt(), (b * 0.88f).toInt())
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(sheen, color, deep, color)
        ).apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radius
            setStroke(2, stroke)
        }
    }

    private fun // AR workspace uses one continuous camera passthrough surface. {
        // One continuous full-screen VR scene. No left/right split panels.
        vrContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        vrLeftEye = TextView(this).apply {
            text = "AMITIC VR\n\nIMMERSIVE SPACE\n\nOpen Palm • show interface\nPinch • resize panel\nMove hand • reposition panel\nPoint Up • app library"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(34, 34, 34, 34)
            background = glassDrawable(0xBF0D1C2C.toInt(), 30f, 0x88FFFFFF.toInt())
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
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(30, 26, 30, 26)
            background = glassDrawable(0xE00D1B29.toInt(), 24f, 0x99FFFFFF.toInt())
            elevation = 40f
        }
        root.addView(tutorialCard, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.88f).toInt(), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(12, 0, 12, 108)
        })
        tutorialCard.setOnClickListener { advanceTutorial() }
        tutorialCard.setOnLongClickListener { tutorialCard.visibility = View.GONE; true }
        showTutorialStep()
    }

    private fun showTutorialStep() {
        if (!::tutorialCard.isInitialized) return
        tutorialCard.visibility = if (tutorialStep < tutorialSteps.size) View.VISIBLE else View.GONE
        if (tutorialStep < tutorialSteps.size) {
            tutorialCard.text = "GESTURE GUIDE  ${tutorialStep + 1}/${tutorialSteps.size}\n\n${tutorialSteps[tutorialStep]}\n\nTAP CARD: NEXT TIP   •   HOLD: HIDE"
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
        background = glassDrawable(0x8A172635.toInt(), 18f, 0x55FFFFFF)
    }

    private fun setupGestureRecognizer() {
        try {
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setResultListener { result: GestureRecognizerResult, _ ->
                    runOnUiThread { handleGestureResult(result) }
                }
                .setErrorListener { error ->
                    runOnUiThread { gestureReadout.text = "HAND MODEL: ${error.message ?: "error"}" }
                }
                .build()
            gestureRecognizer = GestureRecognizer.createFromOptions(this, options)
        } catch (error: Exception) {
            if (::gestureReadout.isInitialized) gestureReadout.text = "HAND MODEL UNAVAILABLE"
        }
    }

    private fun setMode(mode: String) {
        currentMode = mode
        if (::homeOverlay.isInitialized) homeOverlay.visibility = if (mode == "HAND" || mode == "AR") View.VISIBLE else View.GONE
        lastGesture = ""
        controlsBar.visibility = if (mode == "HAND" || mode == "AR") View.GONE else View.VISIBLE
        // No VR stereo mode in AMITIC AR.
        panel.visibility = if (mode == "HAND" || mode == "AR") View.GONE else View.VISIBLE
        if (::motionReadout.isInitialized) motionReadout.visibility = if (mode == "HAND") View.GONE else View.VISIBLE
        if (::gestureReadout.isInitialized) gestureReadout.visibility = if (mode == "HAND") View.GONE else View.VISIBLE
        if (::status.isInitialized) status.visibility = if (mode == "HAND") View.GONE else View.VISIBLE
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
            "LEGACY_VR_DISABLED" -> {
                panelVisible = true
                previewView.visibility = View.VISIBLE
                panel.text = "AMITIC VR VIEWER"
                vrLeftEye.text = "AMITIC VR\n\nIMMERSIVE SPACE\n\nFloating interface • Hand tracking\nPinch to resize • Air movement to control"
                vrRightEye.text = ""
                status.text = "MODE: IMMERSIVE SINGLE-SCREEN • HAND CONTROL"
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
                panel.text = "HAND CONTROL\n✋ Open palm = show panel  •  👌 Pinch = select\n👌 Hold pinch + move = drag  •  ✊ Fist = hide"
                status.text = "MODE: REAR CAMERA • ONE-HAND TRACKING"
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
            background = glassDrawable(0xE10B1725.toInt(), 26f, 0x99FFFFFF.toInt())
            elevation = 32f
            visibility = View.GONE
        }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(makeLabel("AMITIC AR APP SPACE", 18f), LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(Button(this).apply {
            text = "CLOSE  ✕"; isAllCaps = false
            setOnClickListener { closeAppLibrary() }
        }, LinearLayout.LayoutParams(-2, 48))
        libraryPanel.addView(titleRow)
        appSearch = EditText(this).apply {
            hint = "Search installed apps…"; setSingleLine(true); textSize = 15f
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFFB7C5D4.toInt())
            setPadding(14, 6, 14, 6); background = glassDrawable(0xAA263647.toInt(), 16f, 0x66FFFFFF)
        }
        libraryPanel.addView(appSearch, LinearLayout.LayoutParams(-1, 52).apply { topMargin = 10; bottomMargin = 8 })
        val webShortcuts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("YouTube" to "https://m.youtube.com", "Google" to "https://www.google.com", "WhatsApp" to "https://web.whatsapp.com").forEach { (name, url) ->
            webShortcuts.addView(Button(this).apply {
                text = name; isAllCaps = false; textSize = 11f
                setOnClickListener { openInWorkspaceBrowser(url) }
            }, LinearLayout.LayoutParams(0, 44, 1f).apply { setMargins(3, 2, 3, 8) })
        }
        libraryPanel.addView(webShortcuts)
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


    // A genuine in-app web window: web content stays inside the live AMITIC camera scene.
    // Android does not allow arbitrary installed native apps to be embedded as child views.
    private fun createWorkspaceBrowserWindow() {
        workspaceBrowser = FrameLayout(this).apply {
            visibility = View.GONE
            elevation = 80f
            background = glassDrawable(0xF20A1422.toInt(), 22f, 0xAA75DFFF.toInt())
        }
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassDrawable(0xFF13283B.toInt(), 14f, 0x6675DFFF.toInt())
            setPadding(6, 4, 6, 4)
        }
        val dragTitle = TextView(this).apply {
            text = "  AMITIC AR • FLOATING WINDOW"
            textSize = 13f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(4, 8, 4, 8)
        }
        toolbar.addView(dragTitle, LinearLayout.LayoutParams(0, -2, 1f))
        val close = Button(this).apply {
            text = "✕"; isAllCaps = false
            setOnClickListener { workspaceBrowser.visibility = View.GONE }
        }
        toolbar.addView(close, LinearLayout.LayoutParams(48, 42))
        shell.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        var dragRawX = 0f
        var dragRawY = 0f
        var dragStartX = 0f
        var dragStartY = 0f
        toolbar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragRawX = event.rawX; dragRawY = event.rawY
                    dragStartX = workspaceBrowser.translationX; dragStartY = workspaceBrowser.translationY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    workspaceBrowser.translationX = dragStartX + event.rawX - dragRawX
                    workspaceBrowser.translationY = dragStartY + event.rawY - dragRawY
                    true
                }
                else -> true
            }
        }
        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 6)
        }
        browserAddress = EditText(this).apply {
            hint = "Enter website or app web URL"
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            textSize = 13f
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFB7C5D4.toInt())
            setPadding(12, 4, 12, 4)
            background = glassDrawable(0xFF20364A.toInt(), 12f, 0x6675DFFF.toInt())
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) { loadBrowserAddress(); true } else false
            }
        }
        addressRow.addView(browserAddress, LinearLayout.LayoutParams(0, 46, 1f))
        addressRow.addView(Button(this).apply {
            text = "GO"; isAllCaps = false
            setOnClickListener { loadBrowserAddress() }
        }, LinearLayout.LayoutParams(62, 46))
        shell.addView(addressRow)
        val shortcuts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 2, 0, 5)
        }
        listOf(
            "YouTube" to "https://m.youtube.com",
            "Instagram" to "https://www.instagram.com",
            "WhatsApp" to "https://web.whatsapp.com",
            "Telegram" to "https://web.telegram.org",
            "Chrome / Search" to "https://www.google.com",
            "Gmail" to "https://mail.google.com",
            "Drive" to "https://drive.google.com",
            "ChatGPT" to "https://chatgpt.com",
            "Spotify" to "https://open.spotify.com",
            "Discord" to "https://discord.com/app",
            "Facebook" to "https://www.facebook.com",
            "X" to "https://x.com",
            "Netflix" to "https://www.netflix.com",
            "Amazon" to "https://www.amazon.in",
            "LinkedIn" to "https://www.linkedin.com",
            "Outlook" to "https://outlook.live.com",
            "Canva" to "https://www.canva.com",
            "Notion" to "https://www.notion.so",
            "Reddit" to "https://www.reddit.com"
        ).forEach { (name, url) ->
            shortcuts.addView(Button(this).apply {
                text = name
                textSize = 10f
                isAllCaps = false
                minWidth = 0
                setPadding(8, 0, 8, 0)
                setOnClickListener { openInWorkspaceBrowser(url) }
            }, LinearLayout.LayoutParams(-2, 38).apply { rightMargin = 4 })
        }
        val shortcutScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(shortcuts)
        }
        shell.addView(shortcutScroll, LinearLayout.LayoutParams(-1, 42))
        browserView = WebView(this).apply {
            setBackgroundColor(0xFF101820.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }
        shell.addView(browserView, LinearLayout.LayoutParams(-1, 0, 1f))
        workspaceBrowser.addView(shell, FrameLayout.LayoutParams(-1, -1))
        root.addView(workspaceBrowser, FrameLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.78f).toInt(),
            (resources.displayMetrics.heightPixels * 0.72f).toInt(),
            Gravity.CENTER
        ))
    }

    private fun loadBrowserAddress() {
        var address = browserAddress.text?.toString()?.trim().orEmpty()
        if (address.isBlank()) return
        if (!address.contains("://")) {
            address = if (address.contains(".") && !address.contains(" ")) "https://$address"
                else "https://www.google.com/search?q=" + android.net.Uri.encode(address)
        }
        browserAddress.setText(address)
        browserView.loadUrl(address)
    }

    private fun openInWorkspaceBrowser(url: String) {
        closeAppLibrary()
        workspaceBrowser.visibility = View.VISIBLE
        workspaceBrowser.bringToFront()
        browserAddress.setText(url)
        browserView.loadUrl(url)
        status.text = "IN-APP FLOATING WINDOW • " + url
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
                setPadding(6, 10, 6, 10); background = glassDrawable(0x99203347.toInt(), 18f, 0x66FFFFFF)
                isClickable = true; isFocusable = true
                setOnClickListener {
                    val appName = packageManager.getApplicationLabel(info).toString()
                    val supportedUrl = supportedWebAppUrl(appName)
                    if (supportedUrl != null) {
                        openInWorkspaceBrowser(supportedUrl)
                    } else {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle(appName)
                            .setMessage("This app does not expose a supported in-VR web version yet. Native Android app screens cannot be embedded by a regular Android app. You can search for its official web version.")
                            .setNegativeButton("CANCEL", null)
                            .setPositiveButton("SEARCH WEB VERSION") { _, _ ->
                                openInWorkspaceBrowser("https://www.google.com/search?q=" + android.net.Uri.encode("$appName official web app"))
                            }.show()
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


    private fun supportedWebAppUrl(appName: String): String? {
        val name = appName.lowercase()
        return when {
            "youtube" in name -> "https://m.youtube.com"
            "chrome" in name || "google" in name -> "https://www.google.com"
            "gmail" in name -> "https://mail.google.com"
            "drive" in name -> "https://drive.google.com"
            "whatsapp" in name -> "https://web.whatsapp.com"
            "spotify" in name -> "https://open.spotify.com"
            "discord" in name -> "https://discord.com/app"
            "telegram" in name -> "https://web.telegram.org"
            "chatgpt" in name || "openai" in name -> "https://chatgpt.com"
            "canva" in name -> "https://www.canva.com"
            "notion" in name -> "https://www.notion.so"
            "reddit" in name -> "https://www.reddit.com"
            "facebook" in name -> "https://www.facebook.com"
            "instagram" in name -> "https://www.instagram.com"
            "x " in name || name == "x" || "twitter" in name -> "https://x.com"
            "netflix" in name -> "https://www.netflix.com"
            "amazon" in name -> "https://www.amazon.in"
            "linkedin" in name -> "https://www.linkedin.com"
            "outlook" in name -> "https://outlook.live.com"
            else -> null
        }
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
            dx > swipeDistanceThreshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f -> "RIGHT"
            dx < -swipeDistanceThreshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f -> "LEFT"
            dy < -swipeDistanceThreshold && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.25f -> "UP"
            dy > swipeDistanceThreshold && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.25f -> "DOWN"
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
                val selector = CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider?.bindToLifecycle(this, selector, preview, analyzer)
                cameraRunning = true
                status.text = "REAR CAMERA LIVE • HAND MODEL ${if (gestureRecognizer != null) "READY" else "OFF"}"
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
        val hands = result.landmarks()
        val now = SystemClock.elapsedRealtime()
        if (hands.isEmpty()) {
            if (now - lastHandSeenAt > 650L) {
                airPointer.visibility = View.GONE
                gestureReadout.text = "SHOW YOUR HAND IN FRONT OF CAMERA"
                pinchActive = false
                previousTwoHandDistance = 0f
            }
            return
        }
        lastHandSeenAt = now
        val primary = hands[0]
        if (primary.size < 21) return
        val label = result.gestures().firstOrNull()?.firstOrNull()?.categoryName() ?: "None"
        val dx = primary[4].x() - primary[8].x()
        val dy = primary[4].y() - primary[8].y()
        val pinching = sqrt(dx * dx + dy * dy) < pinchDistanceThreshold
        val x = ((1f - primary[8].x()) * root.width).coerceIn(0f, root.width.toFloat())
        val y = (primary[8].y() * root.height).coerceIn(0f, root.height.toFloat())
        updatePointer(x, y)
        // One-hand mode: no second hand is required.
        gestureReadout.text = (if (pinching) "PINCH: thumb + index together" else "GESTURE: " + label.replace('_', ' ')) + "  •  " + hands.size + " HAND(S)"
        if (pinching && !pinchActive) {
            pinchActive = true; pinchStartedAt = now; pinchDownX = x; pinchDownY = y; pinchHoldTriggered = false
            pinchTapCount = if (now - lastPinchAt < 420L) 2 else 1
            lastPinchAt = now
            if (pinchTapCount == 2) { feedback("DOUBLE PINCH • OPEN APP LIBRARY"); openAppLibrary(); dispatchTap(x, y) }
            else { feedback("PINCH • SELECT"); dispatchDown(x, y) }
        } else if (pinching && pinchActive) {
            if (now - pinchStartedAt > 280L) {
                if (!pinchHoldTriggered) { pinchHoldTriggered = true; feedback("PINCH HOLD • GRAB") }
                dispatchMove(x, y)
            }
        } else if (!pinching && pinchActive) {
            dispatchUp(x, y)
            if (pinchHoldTriggered) feedback("RELEASE • DROP")
            else if (now - pinchStartedAt > 2200L) { recenterWorkspace(); feedback("RECENTERED") }
            else if (now - pinchStartedAt > 1200L) { openSystemMenu(); feedback("LONG PINCH • SYSTEM MENU") }
            else feedback("SELECTED")
            pinchActive = false; pinchHoldTriggered = false
        }
        val swipe = detectAirSwipe(primary)
        if (swipe != null && !pinchActive) {
            when (swipe) {
                "UP" -> { openAppLibrary(); feedback("AIR SWIPE UP • APP LIBRARY") }
                "DOWN" -> { closeAppLibrary(); feedback("AIR SWIPE DOWN • CLOSE LIBRARY") }
                "LEFT" -> { if (browserView.canGoBack()) browserView.goBack(); feedback("AIR SWIPE LEFT • BACK") }
                "RIGHT" -> { if (browserView.canGoForward()) browserView.goForward(); feedback("AIR SWIPE RIGHT • FORWARD") }
            }
        }
        if (!pinchActive) when (label) {
            "Open_Palm" -> { panelVisible = true; panel.visibility = View.VISIBLE; togglePalmHud(); feedback("OPEN PALM • STATUS HUD") }
            "Closed_Fist" -> { panelVisible = false; panel.visibility = View.INVISIBLE; closeAppLibrary(); feedback("FIST • HIDE PANEL") }
            "Pointing_Up" -> { openAppLibrary(); feedback("POINT • APP LIBRARY") }
            "Victory" -> { setMode("AR"); feedback("AR WORKSPACE") }
            "Thumb_Up" -> { feedback("THUMBS UP • CONFIRMED"); if (currentMode != "CINEMA") setMode("CINEMA") }
            "Thumb_Down" -> { closeSystemMenu(); closeAppLibrary(); setMode("HAND"); feedback("CANCEL / PAUSE") }
            "ILoveYou" -> { setMode("HAND"); feedback("WAKE UP") }
        }
    }

    private fun createSystemOverlays() {
        systemMenu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 16, 20, 16); background = glassDrawable(0xF00C1724.toInt(), 26f, 0xAAFFFFFF.toInt()); elevation = 70f; visibility = View.GONE }
        systemMenu.addView(makeLabel("AMITIC UNIVERSAL MENU", 18f))
        val actions = listOf("HOME", "APPS", "GESTURE LAB", "SAVE WORKSPACE", "LOAD WORKSPACE", "VOLUME +", "VOLUME -", "BRIGHTNESS +", "BRIGHTNESS -", "CINEMA", "RECENTER", "CLOSE")
        actions.forEach { action -> systemMenu.addView(Button(this).apply { text = action; isAllCaps = false; setOnClickListener { when (action) { "HOME" -> setMode("HAND"); "APPS" -> openAppLibrary(); "CINEMA" -> setMode("CINEMA"); "RECENTER" -> recenterWorkspace(); "GESTURE LAB" -> openGestureLab(); "SAVE WORKSPACE" -> saveWorkspace(); "LOAD WORKSPACE" -> loadWorkspace(); "VOLUME +" -> changeVolume(true); "VOLUME -" -> changeVolume(false); "BRIGHTNESS +" -> changeBrightness(true); "BRIGHTNESS -" -> changeBrightness(false) }; closeSystemMenu() } }, LinearLayout.LayoutParams(-1, 48)) }
        root.addView(systemMenu, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.46f).toInt(), -2, Gravity.CENTER))
        palmHud = makeLabel("AMITIC STATUS", 14f).apply { visibility = View.GONE; elevation = 80f }
        root.addView(palmHud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 58, 18, 0) })
    }

    private fun openGestureLab() {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 12, 22, 4) }
        content.addView(TextView(this).apply {
            text = "ONE-HAND AIR CONTROL"; textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD; setTextColor(0xFF10283A.toInt())
        })
        content.addView(TextView(this).apply {
            text = "Index point: cursor • Quick pinch: select • Pinch hold: drag\nSwipe up/down: apps • Swipe left/right: browser back/forward\nOpen palm: status HUD • Fist: hide active panel"
            textSize = 14f; setTextColor(0xFF263B4A.toInt()); setPadding(0, 10, 0, 14)
        })
        val pinchLabel = TextView(this).apply { text = "Pinch sensitivity"; setTextColor(0xFF10283A.toInt()) }
        content.addView(pinchLabel)
        val pinchSeek = android.widget.SeekBar(this).apply { max = 80; progress = 30 }
        pinchSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                pinchDistanceThreshold = 0.025f + progress / 1000f
                pinchLabel.text = "Pinch sensitivity adjusted"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
        })
        content.addView(pinchSeek)
        val swipeLabel = TextView(this).apply { text = "Swipe distance"; setTextColor(0xFF10283A.toInt()) }
        content.addView(swipeLabel)
        val swipeSeek = android.widget.SeekBar(this).apply { max = 30; progress = 10 }
        swipeSeek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                swipeDistanceThreshold = 0.12f + progress / 100f
                swipeLabel.text = "Swipe distance adjusted"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
        })
        content.addView(swipeSeek)
        AlertDialog.Builder(this@MainActivity).setTitle("AMITIC • GESTURE LAB").setView(content)
            .setPositiveButton("SAVE SETTINGS", null).setNeutralButton("RECENTER") { _, _ -> recenterWorkspace() }
            .setNegativeButton("CLOSE", null).show()
    }
    private fun saveWorkspace() {
        val prefs = getSharedPreferences("amitic_ar_workspace", Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat("panel_x", panel.x)
            .putFloat("panel_y", panel.y)
            .putFloat("panel_scale_x", panel.scaleX)
            .putFloat("panel_scale_y", panel.scaleY)
            .putFloat("panel_rotation", panel.rotation)
            .putFloat("pinch_threshold", pinchDistanceThreshold)
            .putFloat("swipe_threshold", swipeDistanceThreshold)
            .apply()
        feedback("WORKSPACE SAVED")
    }

    private fun loadWorkspace() {
        val prefs = getSharedPreferences("amitic_ar_workspace", Context.MODE_PRIVATE)
        if (!prefs.contains("panel_x")) { feedback("NO SAVED WORKSPACE"); return }
        root.post {
            panel.x = prefs.getFloat("panel_x", (root.width - panel.width) / 2f)
            panel.y = prefs.getFloat("panel_y", (root.height - panel.height) / 2f)
            panel.scaleX = prefs.getFloat("panel_scale_x", 1f)
            panel.scaleY = prefs.getFloat("panel_scale_y", 1f)
            panel.rotation = prefs.getFloat("panel_rotation", 0f)
            pinchDistanceThreshold = prefs.getFloat("pinch_threshold", 0.055f)
            swipeDistanceThreshold = prefs.getFloat("swipe_threshold", 0.22f)
            feedback("WORKSPACE RESTORED")
        }
    }

    private fun changeVolume(up: Boolean) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI)
        feedback(if (up) "VOLUME UP" else "VOLUME DOWN")
    }

    private fun changeBrightness(up: Boolean) {
        val attrs = window.attributes
        val current = if (attrs.screenBrightness < 0f) 0.65f else attrs.screenBrightness
        attrs.screenBrightness = (current + if (up) 0.12f else -0.12f).coerceIn(0.08f, 1f)
        window.attributes = attrs
        feedback(if (up) "DISPLAY BRIGHTNESS UP" else "DISPLAY BRIGHTNESS DOWN")
    }

    private fun togglePalmHud() {
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra("level", -1) ?: -1; val scale = battery?.getIntExtra("scale", -1) ?: -1
        val pct = if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "—"
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        val net = when {
            caps == null -> "OFFLINE"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "MOBILE"
            else -> "CONNECTED"
        }
        palmHud.text = "STATUS HUD\nTIME  $time\nBATTERY  $pct\nNETWORK  $net"
        hudVisible = !hudVisible; palmHud.visibility = if (hudVisible) View.VISIBLE else View.GONE
    }
    private fun openSystemMenu() { systemMenu.visibility = View.VISIBLE; systemMenu.bringToFront(); feedback("SYSTEM MENU OPEN") }
    private fun closeSystemMenu() { if (::systemMenu.isInitialized) systemMenu.visibility = View.GONE }
    private fun recenterWorkspace() { val v = if (currentMode == "VR") vrLeftEye else panel; v.rotation = 0f; v.scaleX = 1f; v.scaleY = 1f; v.translationX = 0f; v.translationY = 0f; v.x = (root.width - v.width) / 2f; v.y = (root.height - v.height) / 2f; status.text = "VIEW RECENTERED" }
    private fun feedback(message: String) { status.text = message; gestureReadout.text = message }
    private fun updatePointer(x: Float, y: Float) { airPointer.visibility = View.VISIBLE; airPointer.x = (x - airPointer.width / 2f).coerceIn(0f, (root.width - airPointer.width).coerceAtLeast(0).toFloat()); airPointer.y = (y - airPointer.height / 2f).coerceIn(0f, (root.height - airPointer.height).coerceAtLeast(0).toFloat()) }
    private fun dispatchTouch(action: Int, x: Float, y: Float) { val t = SystemClock.uptimeMillis(); root.dispatchTouchEvent(MotionEvent.obtain(t, t, action, x, y, 0)) }
    private fun dispatchDown(x: Float, y: Float) = dispatchTouch(MotionEvent.ACTION_DOWN, x, y)
    private fun dispatchMove(x: Float, y: Float) = dispatchTouch(MotionEvent.ACTION_MOVE, x, y)
    private fun dispatchUp(x: Float, y: Float) = dispatchTouch(MotionEvent.ACTION_UP, x, y)
    private fun dispatchTap(x: Float, y: Float) { dispatchDown(x, y); dispatchUp(x, y) }

    private fun updateTwoHandControls(hands: List<List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>>) {
        if (hands.size < 2 || hands[0].size < 9 || hands[1].size < 9) { previousTwoHandDistance = 0f; return }
        val a = hands[0][8]; val b = hands[1][8]; val dx = a.x() - b.x(); val dy = a.y() - b.y()
        val distance = sqrt(dx * dx + dy * dy); val angle = kotlin.math.atan2(dy, dx)
        if (previousTwoHandDistance > 0f) {
            val ratio = (distance / previousTwoHandDistance).coerceIn(0.92f, 1.08f); val v: View = if (::workspaceBrowser.isInitialized && workspaceBrowser.visibility == View.VISIBLE) workspaceBrowser else if (currentMode == "VR") vrLeftEye else panel
            v.scaleX = (v.scaleX * ratio).coerceIn(0.55f, 2f); v.scaleY = (v.scaleY * ratio).coerceIn(0.55f, 2f)
            var da = angle - previousTwoHandAngle; while (da > Math.PI.toFloat()) da -= 2 * Math.PI.toFloat(); while (da < -Math.PI.toFloat()) da += 2 * Math.PI.toFloat()
            v.rotation = (v.rotation + Math.toDegrees(da.toDouble()).toFloat()).coerceIn(-180f, 180f)
            if (kotlin.math.abs(ratio - 1f) > 0.025f) feedback(if (ratio > 1f) "TWO-HAND ZOOM IN" else "TWO-HAND ZOOM OUT") else if (kotlin.math.abs(da) > 0.06f) feedback("TWO-HAND ORBIT")
        }
        previousTwoHandDistance = distance; previousTwoHandAngle = angle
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
        saveWorkspace()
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
        // Keep gyro parallax out of VR mode so it never fights the hand-grab
        // coordinates. AR/MOTION retain phone-orientation feedback.
        if (currentMode == "MOTION" || currentMode == "AR") {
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
