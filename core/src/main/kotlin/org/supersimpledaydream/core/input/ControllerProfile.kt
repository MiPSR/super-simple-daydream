package org.supersimpledaydream.core.input

/**
 * Which OpenXR interaction profile the runtime exposes first for the
 * Daydream controller. Apps bind the first profile they support, so this
 * decides what stock clients such as WiVRn see.
 */
enum class ControllerProfile {
    /** Quest-style controller with a trigger, squeeze and thumbstick. */
    TOUCH,

    /** Bare-bones controller with select and menu clicks only. */
    SIMPLE,
}
