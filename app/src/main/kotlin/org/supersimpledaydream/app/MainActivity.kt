package org.supersimpledaydream.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt
import org.supersimpledaydream.app.input.ControllerStatusRegistry
import org.supersimpledaydream.app.input.DaydreamControllerManager
import org.supersimpledaydream.app.input.DaydreamInputService
import org.supersimpledaydream.app.input.NativeDaydream
import org.supersimpledaydream.app.launcher.VrAppCatalog
import org.supersimpledaydream.app.runtime.NativeRuntime
import org.supersimpledaydream.app.settings.SettingsRepository
import org.supersimpledaydream.app.shell.VrShellActivity
import org.supersimpledaydream.core.input.ControllerProfile
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.settings.AppSettings

class MainActivity : Activity() {
    private lateinit var repository: SettingsRepository
    private lateinit var settings: AppSettings
    private lateinit var controllerList: LinearLayout
    private var controllerRowsKey: String? = null

    private var permissionsRequested = false
    private var serviceStarted = false

    private val controllerListener: (List<DaydreamControllerManager.ControllerState>) -> Unit = {
        runOnUiThread { renderControllers(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SettingsRepository(this)
        settings = repository.load()

        setContentView(buildContentView())
        applyToRuntime()

        // Launched by the Daydream viewer's NFC tag (backup dispatch
        // path; reader mode below is the primary one).
        if (intent?.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            startActivity(Intent(this, VrShellActivity::class.java))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            startActivity(Intent(this, VrShellActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        ControllerStatusRegistry.addListener(controllerListener)
        enableDaydreamTagInterception()

        when {
            hasBluetoothPermissions() -> startInputService()
            !permissionsRequested -> {
                permissionsRequested = true
                requestInputPermissions()
            }
        }
    }

    override fun onPause() {
        ControllerStatusRegistry.removeListener(controllerListener)
        disableDaydreamTagInterception()
        super.onPause()
    }

    /**
     * The Daydream View's NFC chip carries google.vr NDEF records plus a
     * dead AAR for Google VR Services. Reader mode in our foreground
     * activity intercepts the tag before the dispatch system, so sliding
     * the phone into the viewer drops straight into the shell.
     */
    private fun enableDaydreamTagInterception() {
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        runCatching {
            adapter.enableReaderMode(
                this,
                { tag -> onDaydreamTag(tag) },
                NfcAdapter.FLAG_READER_NFC_A,
                null,
            )
        }
    }

    private fun disableDaydreamTagInterception() {
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        runCatching { adapter.disableReaderMode(this) }
    }

    private fun onDaydreamTag(tag: Tag) {
        val records = runCatching { Ndef.get(tag)?.ndefMessage?.records.orEmpty() }.getOrDefault(emptyArray())
        val isDaydream = records.any { record ->
            String(record.type ?: ByteArray(0)).startsWith("google.vr/")
        }
        if (!isDaydream) return

        runOnUiThread { startActivity(Intent(this, VrShellActivity::class.java)) }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_INPUT_PERMISSIONS) return

        if (hasBluetoothPermissions()) {
            startInputService()
        } else {
            toast("Bluetooth permission is required for the controllers")
        }
    }

    private fun buildContentView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply { addView(root) }

        root.addView(TextView(this).apply { text = "Super Simple Daydream"; textSize = 22f })
        root.addView(button("Enter VR shell") { startActivity(Intent(this, VrShellActivity::class.java)) })
        root.addView(button("Enable screenshots") { requestScreenshotConsent() })

        root.addView(sectionTitle("Controllers"))
        controllerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(controllerList)
        root.addView(
            CheckBox(this).apply {
                text = "Recenter on start"
                isChecked = settings.tracking.recenterOnStart
                setOnCheckedChangeListener { _, checked ->
                    settings = settings.copy(tracking = settings.tracking.copy(recenterOnStart = checked))
                    persist()
                }
            },
        )
        addSlider(
            root = root,
            title = "User height",
            initial = settings.input.userHeightCm,
            min = 120f,
            max = 210f,
            onChange = { value ->
                settings = settings.copy(input = settings.input.copy(userHeightCm = value))
                persist()
            },
            format = { value -> "${value.roundToInt()} cm" },
        )
        addSlider(
            root = root,
            title = "Controller height offset",
            initial = settings.input.controllerHeightOffsetCm,
            min = -100f,
            max = 100f,
            onChange = { value ->
                settings = settings.copy(input = settings.input.copy(controllerHeightOffsetCm = value))
                persist()
            },
            format = { value -> "${value.roundToInt()} cm" },
        )
        addSlider(
            root = root,
            title = "Controller forward offset",
            initial = settings.input.controllerForwardOffsetCm,
            min = 0f,
            max = 60f,
            onChange = { value ->
                settings = settings.copy(input = settings.input.copy(controllerForwardOffsetCm = value))
                persist()
            },
            format = { value -> "${value.roundToInt()} cm in front" },
        )
        addSlider(
            root = root,
            title = "Controller side offset",
            initial = settings.input.controllerSideOffsetCm,
            min = 0f,
            max = 40f,
            onChange = { value ->
                settings = settings.copy(input = settings.input.copy(controllerSideOffsetCm = value))
                persist()
            },
            format = { value -> "${value.roundToInt()} cm aside" },
        )
        val profileButton = button("", {})
        fun refreshProfileButton() {
            profileButton.text = "Controller type: " +
                when (settings.input.controllerProfile) {
                    ControllerProfile.TOUCH -> "Touch (trigger/stick)"
                    ControllerProfile.SIMPLE -> "Simple (select)"
                }
        }
        profileButton.setOnClickListener {
            val next = if (settings.input.controllerProfile == ControllerProfile.TOUCH) {
                ControllerProfile.SIMPLE
            } else {
                ControllerProfile.TOUCH
            }
            settings = settings.copy(input = settings.input.copy(controllerProfile = next))
            persist()
            refreshProfileButton()
        }
        refreshProfileButton()
        root.addView(profileButton)
        root.addView(caption("Touch is the default for stock apps; applied on restart."))
        root.addView(caption("Recenter and lock live in the VR dock."))

        root.addView(sectionTitle("Display"))
        addSlider(
            root = root,
            title = "Horizontal panel usage",
            initial = settings.display.horizontalUsage,
            min = 0.1f,
            max = 1f,
            onChange = { value ->
                settings = settings.copy(display = settings.display.copy(horizontalUsage = value))
                persist()
            },
            format = { value -> "${(value * 100).roundToInt()}%" },
        )
        addSlider(
            root = root,
            title = "Vertical panel usage",
            initial = settings.display.verticalUsage,
            min = 0.1f,
            max = 1f,
            onChange = { value ->
                settings = settings.copy(display = settings.display.copy(verticalUsage = value))
                persist()
            },
            format = { value -> "${(value * 100).roundToInt()}%" },
        )
        addSlider(
            root = root,
            title = "IPD",
            initial = settings.display.ipdMeters,
            min = 0.05f,
            max = 0.08f,
            onChange = { value ->
                settings = settings.copy(display = settings.display.copy(ipdMeters = value))
                persist()
            },
            format = { value -> "${(value * 1000).roundToInt()} mm" },
        )
        addSlider(
            root = root,
            title = "Lens distortion k1",
            initial = settings.display.distortionK1,
            min = 0f,
            max = 0.5f,
            onChange = { value ->
                settings = settings.copy(display = settings.display.copy(distortionK1 = value))
                persist()
            },
            format = { value -> java.lang.String.format(java.util.Locale.ROOT, "%.2f", value) },
        )
        addSlider(
            root = root,
            title = "Lens distortion k2",
            initial = settings.display.distortionK2,
            min = 0f,
            max = 0.2f,
            onChange = { value ->
                settings = settings.copy(display = settings.display.copy(distortionK2 = value))
                persist()
            },
            format = { value -> java.lang.String.format(java.util.Locale.ROOT, "%.2f", value) },
        )

        addRefreshRateSpinner(root)

        root.addView(
            CheckBox(this).apply {
                text = "Fixed foveation (when the phone supports it)"
                isChecked = settings.display.foveationEnabled
                setOnCheckedChangeListener { _, checked ->
                    settings = settings.copy(display = settings.display.copy(foveationEnabled = checked))
                    persist()
                }
            },
        )

        root.addView(sectionTitle("VR apps"))
        val appsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refreshApps() {
            appsContainer.removeAllViews()
            val apps = runCatching { VrAppCatalog(this).list() }.getOrElse { emptyList() }
            if (apps.isEmpty()) {
                appsContainer.addView(caption("No OpenXR apps found"))
            }
            apps.forEach { app ->
                appsContainer.addView(
                    button(app.label) {
                        try {
                            startActivity(app.launchIntent)
                        } catch (e: Exception) {
                            toast("Cannot launch ${app.packageName}: ${e.message}")
                        }
                    },
                )
            }
        }
        refreshApps()
        root.addView(button("Refresh app list") { refreshApps() })
        root.addView(appsContainer)

        return scroll
    }

    private fun addRefreshRateSpinner(root: LinearLayout) {
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        val rates = display.supportedModes.map { it.refreshRate }.distinct().sorted()
        val current = display.refreshRate

        val entries = buildList {
            add("Auto (current ${current.roundToInt()} Hz)")
            rates.forEach { add("${it.roundToInt()} Hz") }
        }
        val selected = settings.display.requestedRefreshRateHz
            ?.let { requested -> rates.indexOfFirst { it == requested } + 1 }
            ?.takeIf { it > 0 }
            ?: 0

        root.addView(caption("Refresh rate"))
        root.addView(
            Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    entries,
                )
                setSelection(selected)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        val requested = if (position == 0) null else rates[position - 1]
                        settings = settings.copy(
                            display = settings.display.copy(requestedRefreshRateHz = requested),
                        )
                        persist()
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
            },
        )
    }

    private fun addSlider(
        root: LinearLayout,
        title: String,
        initial: Float,
        min: Float,
        max: Float,
        onChange: (Float) -> Unit,
        format: (Float) -> String,
    ) {
        val label = TextView(this).apply { text = "$title: ${format(initial)}" }
        val bar = SeekBar(this).apply {
            this.max = 1000
            progress = (((initial - min) / (max - min)) * 1000).roundToInt().coerceIn(0, 1000)
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val value = min + (max - min) * progress / 1000f
                        label.text = "$title: ${format(value)}"
                        if (fromUser) onChange(value)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                },
            )
        }
        root.addView(label)
        root.addView(bar)
    }

    private fun renderControllers(controllers: List<DaydreamControllerManager.ControllerState>) {
        if (!::controllerList.isInitialized) return

        // Packets arrive at frame rate. Rebuilding the row views that often
        // would cancel every button press, so only rebuild on real changes.
        val key = controllers.joinToString("|") {
            "${it.address}:${it.hand}:${it.connected}:${it.batteryMillivolts}"
        }
        if (key == controllerRowsKey) return
        controllerRowsKey = key

        controllerList.removeAllViews()

        if (controllers.isEmpty()) {
            controllerList.addView(caption("No Daydream controllers"))
            return
        }

        controllers.forEach { controller ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                TextView(this).apply {
                    val status = if (controller.connected) "connected" else "pairing"
                    text = "${controller.hand.name.lowercase()} ${controller.address} $status"
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            row.addView(
                button(if (controller.hand == DaydreamControllerManager.Hand.LEFT) "L" else "R") {
                    val next = if (controller.hand == DaydreamControllerManager.Hand.LEFT) "RIGHT" else "LEFT"
                    startService(
                        Intent(this, DaydreamInputService::class.java)
                            .setAction(DaydreamInputService.ACTION_ASSIGN_HAND)
                            .putExtra(DaydreamInputService.EXTRA_ADDRESS, controller.address)
                            .putExtra(DaydreamInputService.EXTRA_HAND, next),
                    )
                },
            )
            row.addView(
                button(if (controller.connected) "Disconnect" else "Connect") {
                    val action = if (controller.connected) {
                        DaydreamInputService.ACTION_DISCONNECT
                    } else {
                        DaydreamInputService.ACTION_RECONNECT
                    }
                    startService(
                        Intent(this, DaydreamInputService::class.java)
                            .setAction(action)
                            .putExtra(DaydreamInputService.EXTRA_ADDRESS, controller.address),
                    )
                },
            )
            controllerList.addView(row)
        }
    }

    private fun hasBluetoothPermissions(): Boolean =
        requiredBluetoothPermissions().all {
            checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    private fun requiredBluetoothPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun requestInputPermissions() {
        val needed = buildList {
            addAll(requiredBluetoothPermissions())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQUEST_INPUT_PERMISSIONS)
        }
    }

    private fun startInputService() {
        if (serviceStarted) return
        serviceStarted = true
        runCatching { startForegroundService(Intent(this, DaydreamInputService::class.java)) }
            .onFailure {
                serviceStarted = false
                toast("Cannot start controller service: ${it.message}")
            }
    }

    private fun persist() {
        repository.save(settings)
        applyToRuntime()
    }

    private fun applyToRuntime() {
        runCatching {
            NativeRuntime.applyDisplaySettings(
                horizontalUsage = settings.display.horizontalUsage,
                verticalUsage = settings.display.verticalUsage,
                ipdMeters = settings.display.ipdMeters,
                foveationEnabled = settings.display.foveationEnabled,
            )
            NativeRuntime.setRequestedRefreshRate(settings.display.requestedRefreshRateHz ?: 0f)
            NativeRuntime.setLockState(settings.tracking.lockState.ordinal)
            NativeDaydream.setIpd(settings.display.ipdMeters)
            NativeDaydream.setUserHeight(settings.input.userHeightCm)
            NativeDaydream.setControllerHeight(settings.input.controllerHeightOffsetCm)
            NativeDaydream.setControllerProfile(settings.input.controllerProfile)
            NativeDaydream.setControllerOffsets(
                settings.input.controllerForwardOffsetCm,
                settings.input.controllerSideOffsetCm,
            )
        }
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 18f
        setPadding(0, dp(20), 0, dp(6))
    }

    private fun caption(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setOnClickListener { onClick() }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /**
     * MediaProjection consent for the home + volume up screenshot combo.
     * The result is handed to the input service, which keeps the
     * projection alive; grant it once here with your finger.
     */
    private fun requestScreenshotConsent() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching { startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_SCREENSHOT) }
            .onFailure { toast("Cannot request screen capture: ${it.message}") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SCREENSHOT) return
        if (resultCode != RESULT_OK || data == null) {
            toast("Screenshots stay disabled")
            return
        }
        val intent = Intent(this, DaydreamInputService::class.java)
            .setAction(DaydreamInputService.ACTION_ENABLE_SCREENSHOTS)
            .putExtra(DaydreamInputService.EXTRA_CONSENT, data)
        runCatching { startForegroundService(intent) }
            .onFailure { toast("Cannot enable screenshots: ${it.message}") }
            .onSuccess { toast("Screenshots enabled: home + volume up") }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics,
    ).roundToInt()

    companion object {
        private const val REQUEST_INPUT_PERMISSIONS = 1
        private const val REQUEST_SCREENSHOT = 2
    }
}
