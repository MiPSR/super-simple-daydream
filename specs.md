# Super Simple Daydream - Specifications

Status: v0.1, validated decisions from project discussion.
Target: Android phone + Daydream View / Cardboard, OpenXR runtime hosting separate VR apps (WiVRn first).

## 1. Goal

A single Android APK that turns a phone inside a Daydream View (or Cardboard-style viewer) into a minimal VR platform:

- Provides an OpenXR runtime, stereo display, head tracking and input.
- Hosts Daydream controllers (BLE), gamepads (Xbox and other HID pads) and remaps them.
- Shows a simple VR shell with a dock and an app launcher.
- Launches separate VR apps (WiVRn client, other streaming clients) and overlays its dock on top of them.
- Applies its display/tracking settings to everything it hosts.

No root. No PC-side changes. Launched apps are not integrated into our APK.

## 2. Decisions

| Topic | Decision |
|---|---|
| Language | Kotlin for the Android app. C++ for the Monado-based runtime/compositor. No Rust. |
| Runtime base | Monado (OpenXR runtime, Android support, Cardboard optics, phone IMU). |
| Architecture | Single APK for our app: shell + launcher + settings + input service + OpenXR runtime + compositor. |
| Other apps | Separate APKs launched by Intent (WiVRn client is one of them). |
| Overlay | Implemented by our compositor, because we own the runtime. Not a 2D Android overlay. |
| Root | Not required. Avoid unless a feature is impossible otherwise. |
| Phone support | Any reasonably modern phone: Android 10+ (API 29), arm64, Vulkan 1.0+, BLE, hardware video decode. No device-specific assumptions. |
| Headsets | Daydream View primary; Cardboard viewers through calibration. Standalone Google headsets not targeted. |
| SlimeVR-style tracking | Not implemented now. Settings/menu must reserve space for it; design discussion required soon. |

## 3. Non-goals

- Integrating launched apps inside our APK.
- Modifying the WiVRn server or PC side.
- Hand tracking, finger tracking, eye tracking, face tracking, body tracking.
- Passthrough.
- Vendor-specific OpenXR extensions (Meta, ByteDance, HTC, etc.).
- SlimeVR integration in this version.

## 4. Architecture

One APK containing:

- **Kotlin app layer**: VR shell activity, launcher, settings, permissions, BLE manager, HID input, remapping engine, foreground service.
- **C++ runtime layer**: Monado-based OpenXR runtime, Vulkan compositor, dock overlay rendering, display/view configuration.
- **Input layer**: Daydream BLE host, Android InputDevice gamepads, mapping profiles.
- **Storage**: settings and mapping profiles persisted locally.

Runtime selection: our runtime is selected as the active OpenXR runtime through the Khronos OpenXR Runtime Broker.

External apps: WiVRn client APK (patched build), any other OpenXR client.

Overlay model: our compositor draws the dock above the client's projection layer. The client app is not modified to draw the dock.

## 5. OpenXR surface

### Required

- OpenXR 1.0.
- `XR_KHR_android_create_instance`.
- `XR_KHR_loader_init_android`.
- `XR_KHR_vulkan_enable2` (Vulkan 1.0+).
- `XR_KHR_convert_timespec_time`.
- `XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY`.
- `XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO`.
- Reference spaces: `VIEW` and `STAGE` (STAGE is static, see section 6).
- Composition layers: projection and quad.
- Swapchain formats: `R8G8B8A8_SRGB`, `B8G8R8A8_SRGB`, `D32_SFLOAT`.
- Interaction profile(s) for two controllers with aim/grip poses and button/axis actions.

### Compositor features

- `XR_KHR_composition_layer_depth`: MUST be handled (depth-aware compositing/reprojection).
- `XR_KHR_composition_layer_color_scale_bias`: MUST be handled.
- `XR_FB_foveation`, `XR_FB_foveation_configuration`, `XR_FB_foveation_vulkan`: fixed foveation when the phone GPU supports it.
- `XR_FB_display_refresh_rate`: when available, to list and select real display modes.

### Explicitly not implemented

- Meta/ByteDance/HTC/vendor interaction profiles.
- Hand, eye, face and body tracking extensions.
- Passthrough extensions.

## 6. Display and tracking

### Display

- **Horizontal and vertical panel usage (%)**: crop/scale the presented viewport. Applied by the compositor.
- **IPD**: adjustable camera separation and projection.
- **Refresh rate**: enumerate the actual modes reported by the display. No hardcoded default. A 60 Hz-capped phone shows 60. If no rate extension exists, show the current fixed rate.
- **Fixed foveation**: toggle, enabled only when supported by the GPU/runtime path.
- **Stereo rendering** through `PRIMARY_STEREO` with Cardboard/Daydream lens calibration.

### Tracking

- 3DOF head orientation from the phone IMU.
- Static `STAGE`: floor origin, fixed standing height, orientation only. No XYZ head movement in this version.
- **Recenter**: resets the yaw offset.
- **Lock button**: multi-step.
  - Step 1: unlock.
  - Step 2: lock position.
  - Step 3: lock position + rotation.
- Lock and recenter are in the dock settings.
- Future 6DOF sources (SlimeVR-style) will plug into the same tracking settings. Menu design must accommodate a source list for head, controllers and body.

## 7. Controllers and input

### Daydream controller

- BLE GATT host in our app.
- Service `0000fe55-0000-1000-8000-00805f9b34fb`.
- Pose notifications: `00000001-1000-1000-8000-00805f9b34fb`.
- Control: `00000002-1000-1000-8000-00805f9b34fb` (recenter, disconnect).
- Bonding required on newer firmware.
- Data: 3DOF orientation, accelerometer, gyroscope, touchpad, click, app, home, battery.
- Two controllers supported: both connected, user assigns left/right.

### Other controllers

- Xbox and other gamepads through Android `InputDevice`.
- All exposed buttons/axes can be remapped.

### Remapping

- Per-device profiles mapping physical inputs to virtual controller actions.
- Default profiles: one Daydream controller, two Daydream controllers, Xbox pad.
- Profiles are saved and editable in settings.

## 8. VR shell and dock

### Environment

- Grey ground with a black grid.
- Darker grey sky gradient.
- Floating rounded rectangle panel in front of the user.

### Dock and launcher

- Very dark grey dock with a rounded border.
- Dock shows the running app and the launcher button.
- Launcher is a rounded rectangle above the dock, same color, containing the list of compatible VR apps.

### In-app menu

- Pressing the menu button inside a VR app shows the dock overlay in front of the current app.
- The running app stays visible in the background, blurred.
- No grey environment in this mode.

### Settings

Priority settings, in order:

1. Horizontal and vertical panel usage (%).
2. IPD.
3. Control mappings.
4. Recenter, lock position/rotation.
5. Refresh rate.
6. Fixed foveation.
7. Tracking sources (reserved for SlimeVR-style hardware).

## 9. Compatibility

- Android 10+ (API 29), arm64-v8a.
- Vulkan 1.0+ and hardware video decode.
- BLE central role; multiple simultaneous connections for two Daydream controllers.
- No root.
- Daydream View and Cardboard-style viewers.
- WiVRn client must launch from our launcher and stream; server stays unmodified.
- WiVRn client needs a patched build: headtracking feature optional and bindings for our controller profile.

## 10. Performance targets

- 60 FPS minimum, 72 FPS target when the panel and decoder allow it.
- Thermally sustainable session of at least 30 minutes on a mid-range phone.
- Controller input latency under one frame.

## 11. Acceptance criteria

- App installs and runs on at least two different non-rooted phones.
- WiVRn client launches from our launcher, connects to a WiVRn server and streams video.
- Head tracking works and recenter/lock behave as specified.
- One and then two Daydream controllers appear as tracked controllers with working buttons, touchpad and remapping.
- Xbox pad works and can be remapped.
- Panel usage %, IPD, refresh rate and foveation settings visibly apply.
- Dock overlay renders above a running VR app with the app blurred behind it.
- Depth layer and color scale bias paths are exercised without breaking compositing.

## 12. Open questions

- Exact dock/launcher geometry and interaction.
- Single-point SlimeVR-style head source: menu and settings shape (must be decided soon).
- Which phones are the reference test devices.
- WiVRn client patch maintenance strategy.
