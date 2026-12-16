package com.amitic.vr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var sensorManager: SensorManager
    private var gyro: Sensor? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraRunning = false
    private lateinit var root: FrameLayout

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
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        root = FrameLayout(this).apply { setBackgroundColor(0xFF05070B.toInt()) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val header = TextView(this).apply {
            text = "AMITIC VR 2.0  •  PHONE PROTOTYPE"
            textSize = 15f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(22, 16, 22, 16)
            setBackgroundColor(0xBB101820.toInt())
        }
        root.addView(header, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.START
            setMargins(16, 16, 0, 0)
        })

        status = TextView(this).apply {
            text = "Starting camera…"
            textSize = 13f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(18, 12, 18, 12)
            setBackgroundColor(0xAA101820.toInt())
        }
        root.addView(status, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.TOP or Gravity.END
            setMargins(0, 16, 16, 0)
        })

        val panel = TextView(this).apply {
            text = "FLOATING PANEL\nDrag to move • Pinch with two fingers to resize\nGyroscope: " +
                if (gyro != null) "available" else "not available"
            textSize = 16f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(28, 24, 28, 24)
            setBackgroundColor(0xDD172A3A.toInt())
            elevation = 12f
        }
        root.addView(panel, FrameLayout.LayoutParams(440, 230).apply { gravity = Gravity.CENTER })
        makePanelDraggableAndScalable(panel)

        val cameraButton = Button(this).apply {
            text = "Stop Camera"
            setOnClickListener {
                if (cameraRunning) {
                    stopCamera()
                    text = "Start Camera"
                } else {
                    requestCamera()
                    text = "Stop Camera"
                }
            }
        }
        root.addView(cameraButton, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = 16
        })
        setContentView(root)
        requestCamera()
    }

    private fun makePanelDraggableAndScalable(view: View) {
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
                    startX = lp.leftMargin.toFloat()
                    startY = lp.topMargin.toFloat()
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        initialDistance = distance(event)
                        initialWidth = v.width
                        initialHeight = v.height
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount >= 2 && initialDistance > 0f) {
                        val scale = (distance(event) / initialDistance).coerceIn(0.65f, 1.8f)
                        lp.width = (initialWidth * scale).toInt().coerceIn(240, root.width.coerceAtLeast(240))
                        lp.height = (initialHeight * scale).toInt().coerceIn(130, root.height.coerceAtLeast(130))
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

    private fun distance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return sqrt(dx * dx + dy * dy)
    }

    private fun requestCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                cameraRunning = true
                status.text = "Rear camera: LIVE • Gyro: " + if (gyro != null) "available" else "not available"
            } catch (error: Exception) {
                status.text = "Camera error: ${error.localizedMessage ?: "unknown"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCamera() {
        cameraProvider?.unbindAll()
        cameraRunning = false
        status.text = "Camera stopped"
    }

    override fun onResume() {
        super.onResume()
        gyro?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            status.text = "Camera: ${if (cameraRunning) "LIVE" else "OFF"} • Motion tracking active"
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        sensorManager.unregisterListener(this)
        super.onDestroy()
    }
}