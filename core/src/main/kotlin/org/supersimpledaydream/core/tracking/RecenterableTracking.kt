package org.supersimpledaydream.core.tracking

import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3

data class Pose(
    val position: Vec3 = Vec3.ZERO,
    val orientation: Quat = Quat.IDENTITY,
)

/**
 * Lock steps, cycled by the dock button:
 *
 * 1. UNLOCKED: everything tracks.
 * 2. POSITION: position stays where it was, rotation keeps tracking.
 * 3. POSITION_AND_ROTATION: both stay where they were.
 */
enum class LockState { UNLOCKED, POSITION, POSITION_AND_ROTATION }

/**
 * Applies a recenter yaw offset and the lock state to incoming head poses.
 */
class RecenterableTracking {
    var lockState: LockState = LockState.UNLOCKED
        private set

    private var yawOffset = Quat.IDENTITY
    private var anchored = Pose()

    fun recenter(pose: Pose) {
        yawOffset = Quat.fromYaw(-pose.orientation.yawRadians())
    }

    fun cycleLock(): LockState {
        lockState = when (lockState) {
            LockState.UNLOCKED -> LockState.POSITION
            LockState.POSITION -> LockState.POSITION_AND_ROTATION
            LockState.POSITION_AND_ROTATION -> LockState.UNLOCKED
        }
        return lockState
    }

    fun process(pose: Pose): Pose {
        val recentered = Pose(
            position = pose.position,
            orientation = (yawOffset * pose.orientation).normalized(),
        )

        return when (lockState) {
            LockState.UNLOCKED -> {
                anchored = recentered
                recentered
            }

            LockState.POSITION -> {
                anchored = anchored.copy(orientation = recentered.orientation)
                anchored
            }

            LockState.POSITION_AND_ROTATION -> anchored
        }
    }
}
