package org.supersimpledaydream.app.shell

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import org.supersimpledaydream.app.input.ControllerStatusRegistry
import org.supersimpledaydream.app.input.DaydreamControllerManager
import org.supersimpledaydream.app.input.DaydreamInputService
import org.supersimpledaydream.app.launcher.VrApp
import org.supersimpledaydream.app.launcher.VrAppCatalog
import org.supersimpledaydream.app.settings.SettingsRepository
import org.supersimpledaydream.core.daydream.DaydreamPacket
import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.shell.PanelLayout
import org.supersimpledaydream.core.shell.buildPanelLayout
import org.supersimpledaydream.core.settings.AppSettings
import org.supersimpledaydream.core.tracking.LockState
import kotlin.math.PI

class VrShellActivity : Activity(), SensorEventListener {
    private lateinit var surfaceView: GLSurfaceView
    private lateinit var renderer: ShellRenderer
    private lateinit var sensorManager: SensorManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var panelPainter: PanelPainter
    private lateinit var settings: AppSettings

    private var rotationSensor: Sensor? = null
    private var apps: List<VrApp> = emptyList()
    private var scrollOffset = 0
    private var layout: PanelLayout? = null
    private var lockState = LockState.UNLOCKED

    @Volatile private var rawHead = Quat.IDENTITY
    @Volatile private var yawOffset = Quat.IDENTITY
    private var cursorX = 0.5f
    private var cursorY = 0.5f
    private var lastTouchX: Float? = null
    private var lastTouchY: Float? = null

    private var lastClick = false
    private var lastHome = false
    private var clickArmed = false
    private var homeArmed = false
    private var dockOnly = false
    private var lastApp = false
    private var lastVolumeUp = false
    private var lastVolumeDown = false
    private var permissionsRequested = false

    private val handler = Handler(Looper.getMainLooper())
    private var homeDownAt = 0L
    private var homeConsumed = false
    private var holdProgress: Float? = null

    private val holdTick = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime() - homeDownAt
            val progress = (elapsed.toFloat() / HOLD_TO_RECENTER_MS).coerceIn(0f, 1f)
            holdProgress = progress
            if (progress >= 1f) {
                homeConsumed = true
                recenter()
                holdProgress = null
                handler.removeCallbacks(this)
            } else {
                handler.postDelayed(this, HOLD_TICK_MS)
            }
            rebuildPanel()
        }
    }

    private val rotationMatrix = FloatArray(9)
    private val remapped = FloatArray(9)

    private val controllerListener: (List<DaydreamControllerManager.ControllerState>) -> Unit = { controllers ->
        val packet = controllers.firstOrNull { it.connected && it.packet != null }?.packet
        if (packet != null) runOnUiThread { handlePacket(packet) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()

        settingsRepository = SettingsRepository(this)
        settings = settingsRepository.load()
        lockState = settings.tracking.lockState
        panelPainter = PanelPainter(PANEL_SIZE, PANEL_SIZE)

        renderer = ShellRenderer().apply {
            ipdMeters = settings.display.ipdMeters
            horizontalUsage = settings.display.horizontalUsage
            verticalUsage = settings.display.verticalUsage
            distortionK1 = settings.display.distortionK1
            distortionK2 = settings.display.distortionK2
        }

        surfaceView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        setContentView(surfaceView)

        sensorManager = getSystemService(SensorManager::class.java)
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        // Back in the launcher: the dock overlay is not needed.
        runCatching {
            startService(
                Intent(this, DaydreamInputService::class.java)
                    .setAction(DaydreamInputService.ACTION_OVERLAY_STOP),
            )
        }
        surfaceView.onResume()
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        ControllerStatusRegistry.addListener(controllerListener)
        apps = runCatching { VrAppCatalog(this).list() }.getOrElse { emptyList() }
        rebuildPanel()
        ensureInputService()
    }

    override fun onPause() {
        isForeground = false
        handler.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        ControllerStatusRegistry.removeListener(controllerListener)
        surfaceView.onPause()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                rotationMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remapped,
            )
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                rotationMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remapped,
            )
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                rotationMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remapped,
            )
            else -> SensorManager.remapCoordinateSystem(
                rotationMatrix, SensorManager.AXIS_X, SensorManager.AXIS_Y, remapped,
            )
        }

        // Android's world frame is ENU (Z up); the VR world is Y up.
        // Only the world basis changes, so the camera frame is not conjugated.
        val enuToWorld = Quat.fromPitch((-PI / 2).toFloat())
        val deviceToEnu = Quat.fromRotationMatrixRowMajor(remapped)
        rawHead = (enuToWorld * deviceToEnu).normalized()
        renderer.headQuat = (yawOffset * rawHead).normalized()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun handlePacket(packet: DaydreamPacket) {
        val touch = packet.touchpad
        if (touch == null) {
            lastTouchX = null
            lastTouchY = null
        } else {
            val x = touch.normalizedX
            val y = touch.normalizedY
            val lastX = lastTouchX
            val lastY = lastTouchY
            if (lastX != null && lastY != null) {
                cursorX = (cursorX + (x - lastX) * POINTER_SENSITIVITY).coerceIn(0f, 1f)
                cursorY = (cursorY + (y - lastY) * POINTER_SENSITIVITY).coerceIn(0f, 1f)
            }
            lastTouchX = x
            lastTouchY = y
            renderer.cursorX = cursorX
            renderer.cursorY = cursorY
        }

        if (!packet.buttons.touchpadClick) clickArmed = true
        if (clickArmed && packet.buttons.touchpadClick && !lastClick) handleClick()
        lastClick = packet.buttons.touchpadClick

        if (!packet.buttons.home) homeArmed = true
        if (!homeArmed) {
            lastHome = packet.buttons.home
            return
        }

        if (packet.buttons.home && !lastHome) {
            homeDownAt = SystemClock.elapsedRealtime()
            homeConsumed = false
            handler.post(holdTick)
        } else if (!packet.buttons.home && lastHome) {
            handler.removeCallbacks(holdTick)
            val elapsed = SystemClock.elapsedRealtime() - homeDownAt
            if (!homeConsumed && elapsed < HOLD_TO_RECENTER_MS) {
                dockOnly = !dockOnly
                rebuildPanel()
            }
            holdProgress = null
            rebuildPanel()
        }
        lastHome = packet.buttons.home

        if (packet.buttons.menu && !lastApp) cycleLock()
        lastApp = packet.buttons.menu

        if (packet.buttons.volumeUp && !lastVolumeUp) scrollBy(-1)
        lastVolumeUp = packet.buttons.volumeUp

        if (packet.buttons.volumeDown && !lastVolumeDown) scrollBy(1)
        lastVolumeDown = packet.buttons.volumeDown
    }

    private fun handleClick() {
        val layout = layout ?: return
        val x = cursorX * PANEL_SIZE
        val y = cursorY * PANEL_SIZE

        val entry = layout.hitTest(x, y)
        if (entry != null) {
            apps.firstOrNull { it.packageName == entry.id }?.let { app ->
                try {
                    startActivity(app.launchIntent)
                    // The dock overlay follows the app into VR.
                    startService(
                        Intent(this, DaydreamInputService::class.java)
                            .setAction(DaydreamInputService.ACTION_OVERLAY_START),
                    )
                } catch (e: Exception) {
                    toast("Cannot launch ${app.packageName}: ${e.message}")
                }
            }
            return
        }

        when {
            layout.recenter.contains(x, y) -> recenter()
            layout.lock.contains(x, y) -> cycleLock()
            layout.exit.contains(x, y) -> stopEverything()
        }
    }

    /**
     * Closing the shell stops the whole stack: the runtime, the input
     * service and this process.
     */
    private fun stopEverything() {
        runCatching {
            stopService(Intent(this, DaydreamInputService::class.java))
            stopService(Intent(this, org.freedesktop.monado.ipc.MonadoService::class.java))
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onDestroy() {
        if (isFinishing) stopEverything()
        super.onDestroy()
    }

    private fun recenter() {
        yawOffset = Quat.fromYaw(-rawHead.yawRadians())
        renderer.headQuat = (yawOffset * rawHead).normalized()
    }

    private fun cycleLock() {
        lockState = when (lockState) {
            LockState.UNLOCKED -> LockState.POSITION
            LockState.POSITION -> LockState.POSITION_AND_ROTATION
            LockState.POSITION_AND_ROTATION -> LockState.UNLOCKED
        }
        settings = settings.copy(tracking = settings.tracking.copy(lockState = lockState))
        settingsRepository.save(settings)
        rebuildPanel()
    }

    private fun scrollBy(delta: Int) {
        scrollOffset = (scrollOffset + delta).coerceAtLeast(0)
        rebuildPanel()
    }

    private fun rebuildPanel() {
        val layout = buildPanelLayout(
            apps = if (dockOnly) emptyList() else apps.map { it.packageName to it.label },
            width = PANEL_SIZE.toFloat(),
            height = PANEL_SIZE.toFloat(),
            scrollOffset = scrollOffset,
        )
        scrollOffset = layout.scrollOffset
        this.layout = layout

        renderer.panelBitmap = panelPainter.draw(
            layout,
            lockState,
            if (dockOnly) emptyMap() else appIcons(),
            holdProgress,
            dockOnly,
        )
        renderer.panelVersion += 1
    }

    private fun appIcons(): Map<String, Bitmap?> = apps.associate { app ->
        app.packageName to app.icon?.let(::drawableToBitmap)
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val size = ICON_SIZE_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    private fun ensureInputService() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            if (!permissionsRequested) {
                permissionsRequested = true
                requestPermissions(missing.toTypedArray(), REQUEST_INPUT_PERMISSIONS)
            }
            return
        }
        runCatching { startForegroundService(Intent(this, DaydreamInputService::class.java)) }
            .onFailure { toast("Cannot start controller service: ${it.message}") }
    }

    private fun displayRotation(): Int {
        @Suppress("DEPRECATION")
        return windowManager.defaultDisplay.rotation
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        /** True while the shell activity is in front. */
        @Volatile var isForeground = false

        private const val PANEL_SIZE = 1024
        private const val ICON_SIZE_PX = 96
        private const val REQUEST_INPUT_PERMISSIONS = 2
        private const val POINTER_SENSITIVITY = 1.5f
        private const val HOLD_TO_RECENTER_MS = 1200L
        private const val HOLD_TICK_MS = 80L
    }
}
