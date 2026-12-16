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

        val header = makeLabel("AMITIC VR 4.2  •  HANDS-FREE SPACE INTERFACE", 15f)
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
        createSystemOverlays()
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
        tutorialStep = tutorialSteps.size
        createTutorialOverlay()
        createHomeExperience()
        setMode("HAND")
        requestCamera()
    }


    private fun createHomeExperience() {
        homeOverlay = FrameLayout(this).apply {
            isClickable = true
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF142B3B.toInt(),0xFF294C57.toInt(),0xFF101D2B.toInt()))
        }
        val scenery = object : View(this) {
            private val p = android.graphics.Paint(3)
            override fun onDraw(c: android.graphics.Canvas) {
                val w=width.toFloat(); val h=height.toFloat()
                p.color=0xFF607B7D.toInt()
                c.drawPath(android.graphics.Path().apply { moveTo(0f,h*.48f);lineTo(w*.16f,h*.20f);lineTo(w*.28f,h*.39f);lineTo(w*.47f,h*.13f);lineTo(w*.66f,h*.42f);lineTo(w*.82f,h*.22f);lineTo(w,h*.45f);lineTo(w,h);lineTo(0f,h);close() },p)
                p.color=0xFF263F43.toInt()
                c.drawPath(android.graphics.Path().apply { moveTo(0f,h*.58f);lineTo(w*.19f,h*.34f);lineTo(w*.34f,h*.58f);lineTo(w*.58f,h*.31f);lineTo(w*.76f,h*.59f);lineTo(w*.91f,h*.37f);lineTo(w,h*.57f);lineTo(w,h);lineTo(0f,h);close() },p)
                p.color=0xFF244B50.toInt()
                c.drawPath(android.graphics.Path().apply { moveTo(w*.43f,h);lineTo(w*.54f,h*.67f);lineTo(w*.49f,h*.58f);lineTo(w*.63f,h*.70f);lineTo(w*.57f,h);close() },p)
                p.color=0x55202B35
                c.drawRect(0f,0f,w,h,p)
            }
        }
        homeOverlay.addView(scenery,FrameLayout.LayoutParams(-1,-1))
        val shell=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(24,16,24,14) }
        val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        val brand=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        brand.addView(ImageView(this).apply { setImageResource(R.drawable.amitic_vr_logo);scaleType=ImageView.ScaleType.FIT_CENTER },LinearLayout.LayoutParams(74,52))
        brand.addView(TextView(this).apply { text="AMITIC VR";textSize=23f;typeface=android.graphics.Typeface.DEFAULT_BOLD;setTextColor(-1);setShadowLayer(12f,0f,2f,0xAA000000.toInt()) },LinearLayout.LayoutParams(-2,-2))
        top.addView(brand,LinearLayout.LayoutParams(0,54,1f))
        top.addView(TextView(this).apply { text="HOME  •  4.2";textSize=13f;setTextColor(0xFFE5F4FF.toInt());gravity=Gravity.CENTER },LinearLayout.LayoutParams(-2,54))
        shell.addView(top)
        val body=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        val rail=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(5,10,5,10);background=android.graphics.drawable.GradientDrawable().apply { setColor(0x55203140);cornerRadius=32f;setStroke(1,0x55FFFFFF) } }
        listOf("⌂","⌕","▦","◉","⚙").forEachIndexed { i,g ->
            rail.addView(TextView(this).apply { text=g;textSize=25f;gravity=Gravity.CENTER;setTextColor(-1);setPadding(12,13,12,13);setOnClickListener { if(i==2)openAppLibrary() else if(i==4)openSystemMenu() else feedback("AMITIC HOME") } },LinearLayout.LayoutParams(58,58))
        }
        body.addView(rail,LinearLayout.LayoutParams(-2,-2).apply { rightMargin=18 })
        val content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        content.addView(TextView(this).apply { text="Your space. Your apps.";textSize=25f;typeface=android.graphics.Typeface.DEFAULT_BOLD;setTextColor(-1);setShadowLayer(10f,0f,2f,0xAA000000.toInt()) })
        content.addView(TextView(this).apply { text="Choose an experience to get started";textSize=13f;setTextColor(0xFFD6E2EA.toInt());setPadding(0,3,0,14) })
        val grid=GridLayout(this).apply { columnCount=4;useDefaultMargins=true }
        val apps=launchableApps.take(8)
        apps.forEachIndexed { index,info ->
            val tile=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(10,10,10,8);background=android.graphics.drawable.GradientDrawable().apply { setColor(0x55313F50);cornerRadius=22f;setStroke(1,0x66FFFFFF) };setOnClickListener { packageManager.getLaunchIntentForPackage(info.packageName)?.let { closeAppLibrary();startActivity(it) } } }
            tile.addView(ImageView(this).apply { setImageDrawable(packageManager.getApplicationIcon(info));scaleType=ImageView.ScaleType.FIT_CENTER },LinearLayout.LayoutParams(54,54))
            tile.addView(TextView(this).apply { text=packageManager.getApplicationLabel(info).toString();textSize=11f;maxLines=1;gravity=Gravity.CENTER;setTextColor(-1);setPadding(0,7,0,0) },LinearLayout.LayoutParams(-1,-2))
            grid.addView(tile,GridLayout.LayoutParams().apply { width=0;height=116;columnSpec=GridLayout.spec(index%4,1f);rowSpec=GridLayout.spec(index/4);setMargins(5,5,5,5) })
        }
        val all=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(10,10,10,8);background=android.graphics.drawable.GradientDrawable().apply { setColor(0x663C5870);cornerRadius=22f;setStroke(1,0x88FFFFFF.toInt()) };setOnClickListener { openAppLibrary() } }
        all.addView(TextView(this).apply { text="＋";textSize=42f;gravity=Gravity.CENTER;setTextColor(-1) },LinearLayout.LayoutParams(54,54))
        all.addView(TextView(this).apply { text="All Apps";textSize=11f;gravity=Gravity.CENTER;setTextColor(-1) })
        grid.addView(all,GridLayout.LayoutParams().apply { width=0;height=116;columnSpec=GridLayout.spec(apps.size%4,1f);rowSpec=GridLayout.spec(apps.size/4);setMargins(5,5,5,5) })
        content.addView(grid)
        body.addView(content,LinearLayout.LayoutParams(0,-2,1f))
        shell.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        val dock=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;setPadding(12,8,12,8);background=android.graphics.drawable.GradientDrawable().apply { setColor(0xAA0D1824.toInt());cornerRadius=30f;setStroke(1,0x55FFFFFF) } }
        listOf("HOME","APPS","CINEMA","HAND","RECENTER").forEach { action ->
            dock.addView(Button(this).apply { text=action;textSize=10f;isAllCaps=false;setTextColor(-1);backgroundTintList=android.content.res.ColorStateList.valueOf(0x443E627D);setOnClickListener { when(action) { "APPS"->openAppLibrary();"CINEMA"->setMode("CINEMA");"HAND"->setMode("HAND");"RECENTER"->recenterWorkspace();else->setMode("HAND") } } },LinearLayout.LayoutParams(0,48,1f).apply { leftMargin=5;rightMargin=5 })
        }
        shell.addView(dock,LinearLayout.LayoutParams(-1,-2).apply { topMargin=8 })
        homeOverlay.addView(shell,FrameLayout.LayoutParams(-1,-1))
        root.addView(homeOverlay,FrameLayout.LayoutParams(-1,-1))
        homeOverlay.bringToFront()
        airPointer.bringToFront()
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
                .setNumHands(2)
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
        if (::homeOverlay.isInitialized) homeOverlay.visibility = if (mode == "HAND") View.VISIBLE else View.GONE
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
        val pinching = sqrt(dx * dx + dy * dy) < 0.055f
        val x = ((1f - primary[8].x()) * root.width).coerceIn(0f, root.width.toFloat())
        val y = (primary[8].y() * root.height).coerceIn(0f, root.height.toFloat())
        updatePointer(x, y)
        updateTwoHandControls(hands)
        gestureReadout.text = "HAND: " + (if (pinching) "PINCH" else label.uppercase()) + " • " + hands.size + " HAND(S)"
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
            feedback("SWIPE " + swipe)
            if (swipe == "RIGHT" || swipe == "DOWN") openAppLibrary() else closeAppLibrary()
        }
        if (!pinchActive) when (label) {
            "Open_Palm" -> { panelVisible = true; panel.visibility = View.VISIBLE; if (currentMode == "VR") vrLeftEye.visibility = View.VISIBLE; togglePalmHud(); feedback("OPEN PALM • STATUS HUD") }
            "Closed_Fist" -> { panelVisible = false; panel.visibility = View.INVISIBLE; if (currentMode == "VR") vrLeftEye.visibility = View.INVISIBLE; closeAppLibrary(); feedback("FIST • HIDE PANEL") }
            "Pointing_Up" -> { openAppLibrary(); feedback("POINT • APP LIBRARY") }
            "Victory" -> { setMode("VR"); feedback("IMMERSIVE WORKSPACE") }
            "Thumb_Up" -> { feedback("THUMBS UP • CONFIRMED"); if (currentMode != "CINEMA") setMode("CINEMA") }
            "Thumb_Down" -> { closeSystemMenu(); closeAppLibrary(); setMode("HAND"); feedback("CANCEL / PAUSE") }
            "ILoveYou" -> { setMode("HAND"); feedback("WAKE UP") }
        }
    }

    private fun createSystemOverlays() {
        systemMenu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 16, 20, 16); setBackgroundColor(0xF0182638.toInt()); elevation = 70f; visibility = View.GONE }
        systemMenu.addView(makeLabel("AMITIC UNIVERSAL MENU", 18f))
        val actions = listOf("HOME", "APPS", "CINEMA", "RECENTER", "CLOSE")
        actions.forEach { action -> systemMenu.addView(Button(this).apply { text = action; isAllCaps = false; setOnClickListener { when (action) { "HOME" -> setMode("HAND"); "APPS" -> openAppLibrary(); "CINEMA" -> setMode("CINEMA"); "RECENTER" -> recenterWorkspace() }; closeSystemMenu() } }, LinearLayout.LayoutParams(-1, 48)) }
        root.addView(systemMenu, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.46f).toInt(), -2, Gravity.CENTER))
        palmHud = makeLabel("AMITIC STATUS", 14f).apply { visibility = View.GONE; elevation = 80f }
        root.addView(palmHud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 58, 18, 0) })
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
            val ratio = (distance / previousTwoHandDistance).coerceIn(0.92f, 1.08f); val v = if (currentMode == "VR") vrLeftEye else panel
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
