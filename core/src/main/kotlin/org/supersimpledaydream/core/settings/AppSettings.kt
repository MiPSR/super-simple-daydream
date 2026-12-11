package org.supersimpledaydream.core.settings

import org.supersimpledaydream.core.input.ControllerProfile
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.tracking.LockState

data class DisplayPreferences(
    val horizontalUsage: Float = 1f,
    val verticalUsage: Float = 1f,
    val ipdMeters: Float = 0.064f,
    /** null means "use the display's current rate". */
    val requestedRefreshRateHz: Float? = null,
    val foveationEnabled: Boolean = true,
    /** Lens distortion compensation, 0 disables the distortion pass. */
    val distortionK1: Float = 0f,
    val distortionK2: Float = 0f,
)

data class TrackingPreferences(
    val lockState: LockState = LockState.UNLOCKED,
    val recenterOnStart: Boolean = true,
)

data class InputPreferences(
    /** Used by the 3DOF fallback hand position. */
    val userHeightCm: Float = 177f,
    /** Extra vertical offset for the controller, in cm. */
    val controllerHeightOffsetCm: Float = 0f,
    /** 3DOF fallback: distance in front of the eyes, in cm. */
    val controllerForwardOffsetCm: Float = 25f,
    /** 3DOF fallback: distance to the assigned side, in cm. */
    val controllerSideOffsetCm: Float = 20f,
    /** Interaction profile apps bind first; see [ControllerProfile]. */
    val controllerProfile: ControllerProfile = ControllerProfile.TOUCH,
)

/**
 * Everything the app persists. Stored as a flat string map so the same codec
 * works with SharedPreferences, files or tests.
 */
data class AppSettings(
    val display: DisplayPreferences = DisplayPreferences(),
    val tracking: TrackingPreferences = TrackingPreferences(),
    val input: InputPreferences = InputPreferences(),
    val mappings: Map<DeviceSlot, String> = DEFAULT_MAPPINGS,
    /** Bluetooth address to hand assignment. */
    val hands: Map<String, DeviceSlot> = emptyMap(),
) {
    fun toMap(): Map<String, String> = buildMap {
        put(KEY_HORIZONTAL_USAGE, display.horizontalUsage.toString())
        put(KEY_VERTICAL_USAGE, display.verticalUsage.toString())
        put(KEY_IPD, display.ipdMeters.toString())
        display.requestedRefreshRateHz?.let { put(KEY_REFRESH_RATE, it.toString()) }
        put(KEY_FOVEATION, display.foveationEnabled.toString())
        put(KEY_DISTORTION_K1, display.distortionK1.toString())
        put(KEY_DISTORTION_K2, display.distortionK2.toString())
        put(KEY_LOCK_STATE, tracking.lockState.name)
        put(KEY_RECENTER_ON_START, tracking.recenterOnStart.toString())
        put(KEY_USER_HEIGHT, input.userHeightCm.toString())
        put(KEY_CONTROLLER_HEIGHT, input.controllerHeightOffsetCm.toString())
        put(KEY_CONTROLLER_FORWARD, input.controllerForwardOffsetCm.toString())
        put(KEY_CONTROLLER_SIDE, input.controllerSideOffsetCm.toString())
        put(KEY_CONTROLLER_PROFILE, input.controllerProfile.name)
        mappings.forEach { (slot, name) -> put("$KEY_MAPPING_PREFIX${slot.name}", name) }
        hands.forEach { (address, slot) -> put("$KEY_HAND_PREFIX$address", slot.name) }
    }

    companion object {
        val DEFAULT_MAPPINGS = mapOf(
            DeviceSlot.LEFT to "dualDaydream",
            DeviceSlot.RIGHT to "dualDaydream",
            DeviceSlot.GAMEPAD to "xbox",
        )

        const val KEY_HORIZONTAL_USAGE = "display.horizontalUsage"
        const val KEY_VERTICAL_USAGE = "display.verticalUsage"
        const val KEY_IPD = "display.ipdMeters"
        const val KEY_REFRESH_RATE = "display.refreshRateHz"
        const val KEY_FOVEATION = "display.foveationEnabled"
        const val KEY_DISTORTION_K1 = "display.distortionK1"
        const val KEY_DISTORTION_K2 = "display.distortionK2"
        const val KEY_LOCK_STATE = "tracking.lockState"
        const val KEY_RECENTER_ON_START = "tracking.recenterOnStart"
        const val KEY_USER_HEIGHT = "input.userHeightCm"
        const val KEY_CONTROLLER_HEIGHT = "input.controllerHeightOffsetCm"
        const val KEY_CONTROLLER_FORWARD = "input.controllerForwardOffsetCm"
        const val KEY_CONTROLLER_SIDE = "input.controllerSideOffsetCm"
        const val KEY_CONTROLLER_PROFILE = "input.controllerProfile"
        const val KEY_MAPPING_PREFIX = "mapping."
        const val KEY_HAND_PREFIX = "hand."

        fun fromMap(values: Map<String, String>): AppSettings {
            val mappings = DEFAULT_MAPPINGS.toMutableMap()
            DeviceSlot.entries.forEach { slot ->
                values["$KEY_MAPPING_PREFIX${slot.name}"]?.let { mappings[slot] = it }
            }

            val hands = buildMap {
                values.forEach { (key, value) ->
                    if (!key.startsWith(KEY_HAND_PREFIX)) return@forEach
                    val slot = DeviceSlot.entries.firstOrNull { it.name == value } ?: return@forEach
                    put(key.removePrefix(KEY_HAND_PREFIX), slot)
                }
            }

            return AppSettings(
                display = DisplayPreferences(
                    horizontalUsage = values.float(KEY_HORIZONTAL_USAGE, 1f).coerceIn(0.1f, 1f),
                    verticalUsage = values.float(KEY_VERTICAL_USAGE, 1f).coerceIn(0.1f, 1f),
                    ipdMeters = values.float(KEY_IPD, 0.064f).coerceIn(0f, 0.1f),
                    requestedRefreshRateHz = values[KEY_REFRESH_RATE]?.toFloatOrNull()
                        ?.takeIf { it > 0f },
                    foveationEnabled = values.bool(KEY_FOVEATION, true),
                    distortionK1 = values.float(KEY_DISTORTION_K1, 0f).coerceIn(0f, 0.6f),
                    distortionK2 = values.float(KEY_DISTORTION_K2, 0f).coerceIn(0f, 0.3f),
                ),
                tracking = TrackingPreferences(
                    lockState = LockState.entries.firstOrNull { it.name == values[KEY_LOCK_STATE] }
                        ?: LockState.UNLOCKED,
                    recenterOnStart = values.bool(KEY_RECENTER_ON_START, true),
                ),
                input = InputPreferences(
                    userHeightCm = values.float(KEY_USER_HEIGHT, 177f).coerceIn(100f, 220f),
                    controllerHeightOffsetCm = values.float(KEY_CONTROLLER_HEIGHT, 0f)
                        .coerceIn(-100f, 100f),
                    controllerForwardOffsetCm = values.float(KEY_CONTROLLER_FORWARD, 25f)
                        .coerceIn(0f, 100f),
                    controllerSideOffsetCm = values.float(KEY_CONTROLLER_SIDE, 20f)
                        .coerceIn(0f, 60f),
                    controllerProfile = ControllerProfile.entries
                        .firstOrNull { it.name == values[KEY_CONTROLLER_PROFILE] }
                        ?: ControllerProfile.TOUCH,
                ),
                mappings = mappings,
                hands = hands,
            )
        }

        private fun Map<String, String>.float(key: String, default: Float): Float =
            this[key]?.toFloatOrNull() ?: default

        private fun Map<String, String>.bool(key: String, default: Boolean): Boolean =
            this[key]?.toBooleanStrictOrNull() ?: default
    }
}
