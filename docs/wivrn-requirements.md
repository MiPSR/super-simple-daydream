# WiVRn client requirements

Extracted from the WiVRn client source (`WiVRn/WiVRn`, `client/`). This is the
OpenXR subset our runtime must provide for the WiVRn APK to run.

## Architecture

- PC: `wivrn-server` is a Monado-based OpenXR runtime plus video encoder and networking.
- Phone: the WiVRn client is an OpenXR application. It renders with Vulkan, decodes the video with MediaCodec, reads poses/actions from the runtime, and sends tracking/input back.
- Transport: mDNS discovery, PIN/key handshake, matching client and server protocol versions.

## Required OpenXR API

| Requirement | Where |
|---|---|
| OpenXR 1.0 (client tries 1.1 first, falls back to 1.0) | `client/xr/instance.cpp` |
| `XR_KHR_vulkan_enable2` | `client/xr/instance.cpp` |
| `XR_KHR_android_create_instance` | `client/xr/instance.cpp` |
| `XR_KHR_loader_init_android` (used when the loader exposes it) | `client/xr/instance.cpp` |
| `XR_KHR_convert_timespec_time` | `client/xr/instance.cpp`, `client::now()` |
| HMD form factor | `client/xr/system.cpp` |
| `PRIMARY_STEREO` view configuration | `client/xr/system.cpp` |
| `VIEW` and `STAGE` reference spaces | `client/application.cpp` |
| Projection and quad composition layers | `client/scene.cpp`, `client/scenes/lobby.cpp` |
| Swapchain formats `R8G8B8A8_SRGB`, `B8G8R8A8_SRGB`, `D32_SFLOAT` | `client/scenes/stream.cpp` |
| A controller interaction profile with aim/grip poses | `client/application.cpp` |

`STAGE` is mandatory. A 3DOF runtime can provide a static STAGE at the floor
origin; there is no requirement for positional tracking.

## Optional extensions

The client requests these only if the runtime advertises them, and skips them
otherwise:

- `XR_KHR_composition_layer_depth`
- `XR_KHR_composition_layer_color_scale_bias`
- `XR_KHR_locate_spaces`
- `XR_KHR_maintenance1`
- `XR_KHR_visibility_mask`
- `XR_FB_display_refresh_rate`
- `XR_FB_foveation`, `XR_FB_foveation_configuration`, `XR_FB_foveation_vulkan`
- `XR_FB_composition_layer_settings`, `XR_FB_composition_layer_depth_test`
- `XR_FB_passthrough`, `XR_HTC_passthrough`
- `XR_FB_swapchain_update_state`
- hand, eye, face and body tracking extensions
- vendor interaction profiles (Meta, ByteDance, HTC, Magic Leap, Varjo, Samsung)

## Controller model

- WiVRn suggests bindings for every interaction profile the runtime advertises.
- The runtime exposes the Daydream controller as an Oculus Touch style
  controller (`/interaction_profiles/oculus/touch_controller`) first, so the
  stock client binds real float `trigger/value` and `squeeze/value` actions.
  `khr/simple_controller` stays available as the fallback profile.
- The driver must follow the Monado input contract: `update_inputs` marks
  every produced input `active`; the action layer refuses values from
  inactive inputs.
- The device claims its own tracking origin: Monado's generic builder
  otherwise parks 3DOF controllers at a nominal spot (0.2, 1.3, -0.5) that
  stacks on the driver's own pose. The 3DOF fallback hand position (forward,
  side, height) is adjustable live from the app settings; a future 6DOF
  source replaces it.
- The client turns OpenXR actions into `wivrn::device_id` values and sends them
  to the server (`client/scenes/stream_actions.cpp`).
- Gamepads use `/user/gamepad/...` paths and are forwarded to the PC.
- Default button remap (mirrored per hand):

  | Daydream button | OpenXR mapping |
  |---|---|
  | Touchpad click | `trigger/value` |
  | Touchpad x/y | `thumbstick/x`, `thumbstick/y` |
  | Volume down | `squeeze/value` (grab) |
  | Volume up | `a/click` (right) / `x/click` (left) |
  | Circle/app | `b/click` (right) / `y/click` (left), plus `menu/click` on the left |
  | Bar/home | `system/click` |

## Android manifest

The stock client declares:

```xml
<uses-feature android:name="android.hardware.vr.headtracking"
              android:required="true" android:version="1" />
```

A phone does not provide that feature. Adb installs ignore `uses-feature`
requirements, so the stock APK installs and runs unchanged; only Play Store
filtering would care.

## What our runtime can skip

- Quest/Meta, ByteDance, HTC and other vendor extensions.
- Passthrough.
- Hand/eye/face/body tracking.
- Positional tracking (3DOF is enough for version 1).
- Eye-tracked foveation (no eye tracking hardware).
