# Implementation plan

Stack: Kotlin (app) + C++ (Monado-based runtime/compositor). No Rust.

Critical path: **WiVRn client launches and streams on a phone under our runtime.** Everything else comes after that works.

## Phase 0 - Repository and build skeleton

- Gradle project with Kotlin app module and NDK C++ module.
- Fork Monado as a pinned dependency/submodule.
- Build scripts for the app and the runtime.
- CI: build APK, runtime library, WiVRn client.

Exit: reproducible build on a clean machine.

## Phase 1 - Runtime bring-up on the phone

- Build Monado for Android with the Cardboard display driver and phone IMU driver.
- Provide static `STAGE` space and `VIEW` space.
- Implement recenter (yaw reset).
- Cardboard QR calibration.
- Run `hello_xr` or a minimal OpenXR test app.

Exit: stereo scene renders in the Daydream View with head orientation and recenter.

## Phase 2 - WiVRn client bring-up

- Install the stock WiVRn client APK from GitHub (adb installs ignore the headtracking feature requirement).
- Expose an Oculus Touch style interaction profile so the stock client binds real float trigger/squeeze actions.
- Connect to a WiVRn server and stream.
- Measure latency, decode load and heat.

Exit: WiVRn lobby and a streamed game run on the phone. This validates the project.

## Phase 3 - Input core

- Foreground service + BLE permissions.
- Daydream BLE host: scan, bond, connect, parse packets, expose as OpenXR controller.
- One controller first.
- Xbox/Android HID input.
- Mapping engine with one default profile per device.
- Settings persistence.

Exit: one Daydream controller and one Xbox pad drive the VR app with remapping.

## Phase 4 - Two Daydream controllers

- Two simultaneous GATT connections.
- Left/right assignment.
- Default two-controller profile.
- Reconnect and battery handling.

Exit: both controllers work together across app restarts.

## Phase 5 - Shell, dock and overlay

- VR environment: grey ground, black grid, sky gradient.
- Dock and launcher panel.
- App list from installed OpenXR-capable packages.
- Launch apps by Intent.
- Compositor overlay: dock above a running app, app blurred behind it.
- Depth layer and color scale bias support.

Exit: in WiVRn, menu button shows the dock overlay without breaking the stream.

Status: the overlay session exists (`XR_EXTX_overlay`, dock quad with
recenter/close/settings) but is not yet verified on hardware; see
`docs/overlay-and-nfc.md`. The dock/window redesign (Quest-like, launcher
and settings windows) is still open.

## Phase 6 - Display and tracking settings

- Panel usage % horizontal/vertical.
- IPD.
- Refresh rate list from the actual display modes (no hardcoded default).
- Fixed foveation when supported.
- Lock button: unlock, lock position, lock position+rotation.

Exit: every setting visibly applies to a running app.

## Phase 7 - Hardening

- Reconnect flows, permission flows, Runtime Broker setup.
- Thermal and battery limits.
- Test on at least two phones.
- Packaging, documentation, known issues.

Exit: acceptance criteria in `specs.md` pass.

## Phase 8 - Tracking source design (decision required soon)

- Menu and settings layout for tracking sources (head, left, right, body).
- Single-point SlimeVR-style source using the phone as the head source.
- Full 6DOF/body integration later.

Exit: settings design agreed before the dock UI is frozen.

## Later

- SlimeVR-style 6DOF for head, controllers and full body.
- Additional streaming clients.
- Any headset beyond Daydream View/Cardboard.
