package com.amitic.vr

import android.Manifest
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
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var root: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var panel: TextView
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

        val header = makeLabel("AMITIC VR 3.5  •  IMMERSIVE CONTROL", 15f)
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

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(5, 5, 5, 5)
            setBackgroundColor(0xDD08121D.toInt())
        }
        listOf("AR", "VR", "CINEMA", "MOTION", "HAND").forEach { mode ->
            val b = Button(this).apply {
                text = mode
                textSize = 10f
                isAllCaps = false
                setPadding(4, 0, 4, 0)
                setOnClickListener { setMode(mode) }
            }
            controls.addView(b, LinearLayout.LayoutParams(0, 54, 1f))
        }
        root.addView(controls, FrameLayout.LayoutParams(-1, 62).apply {
            gravity = Gravity.BOTTOM
            setMargins(8, 0, 8, 12)
        })

        setContentView(root)
        setMode("AR")
        requestCamera()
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
        when (mode) {
            "AR" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                previewView.visibility = View.VISIBLE
                panel.text = "AMITIC AR PANEL\nCamera passthrough + floating overlay\nTilt • Drag • Pinch"
                status.text = "MODE: AR OVERLAY"
            }
            "VR" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                previewView.visibility = View.VISIBLE
                panel.text = "AMITIC VR VIEWER\nMotion-tracked floating interface\nFor immersive stereo use a compatible VR viewer"
                panel.textSize = 18f
                status.text = "MODE: VR VIEWER • PHONE MOTION TRACKING"
            }
            "CINEMA" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                previewView.visibility = View.VISIBLE
                panel.text = "AMITIC CINEMA\nWide-screen floating theatre panel\nDrag to position • Pinch to resize"
                panel.textSize = 20f
                status.text = "MODE: CINEMA THEATRE"
            }
            "MOTION" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                previewView.visibility = View.VISIBLE
                panel.text = "MOTION CONTROL\nPhone orientation moves this panel\nPitch and roll shown below"
                status.text = "MODE: GYROSCOPE CONTROL"
            }
            "HAND" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                previewView.visibility = View.VISIBLE
                panel.text = "HAND CONTROL ACTIVE\nShow one hand to the front camera\nOpen palm • Fist • Point • Victory • Thumb up • Pinch"
                status.text = "MODE: FRONT CAMERA HAND TRACKING"
            }
        }
        if (cameraRunning) {
            cameraProvider?.unbindAll()
            startCamera()
        }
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
                val selector = if (currentMode == "HAND") CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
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
        var label = result.gestures().firstOrNull()?.firstOrNull()?.categoryName() ?: "None"
        if (landmarks != null && landmarks.size > 8) {
            val dx = landmarks[4].x() - landmarks[8].x()
            val dy = landmarks[4].y() - landmarks[8].y()
            val distance = sqrt(dx * dx + dy * dy)
            if (distance < 0.065f) {
                label = "Pinch"
                pinchScale = (0.8f + (distance / 0.065f) * 0.55f).coerceIn(0.8f, 1.35f)
                panel.scaleX = pinchScale
                panel.scaleY = pinchScale
            }
        }
        gestureReadout.text = "HAND GESTURE: $label"
        if (label == "None") lastGesture = ""
        if (currentMode != "HAND" || label == "None" || label == lastGesture) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastGestureAt < 1100L) return
        lastGesture = label
        lastGestureAt = now
        when (label) {
            "Open_Palm" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                panel.text = "OPEN PALM DETECTED\nPanel shown"
            }
            "Closed_Fist" -> {
                panelVisible = false
                panel.visibility = View.INVISIBLE
            }
            "Pointing_Up" -> {
                panelVisible = true
                panel.visibility = View.VISIBLE
                panel.text = "POINT DETECTED\nAMITIC selection pointer"
            }
            "Victory" -> setMode("VR")
            "Thumb_Up" -> setMode("CINEMA")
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
