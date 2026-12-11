# Dock overlay and NFC autostart

## Dock overlay (XR_EXTX_overlay)

The app is a second OpenXR client of its own out-of-process runtime
(`ssd_overlay.c`). It negotiates the loader-runtime protocol directly with
`libopenxr_monado.so`, so no Khronos loader is packaged.

Server-side facts that make this work (verified in the Monado source):

- `ipc_server_process.c` keeps overlay sessions **always visible and
  focused**, so the dock reads controller actions while the streamed app
  keeps focus for its own input.
- The multi compositor sorts clients by `z_order`; the primary app is forced
  to the bottom, the overlay keeps its requested positive z.
- GLES client sessions are supported (`XR_KHR_opengl_es_enable`); the
  swapchain format is chosen from the runtime's advertised list
  (sRGB RGBA8 preferred, RGBA8 fallback).

Lifecycle: the shell starts the overlay when a VR app is launched and stops
it when the launcher comes back (`DaydreamInputService.ACTION_OVERLAY_*`).
Home long-press toggles the dock while an app runs.

### Untested on hardware

1. The compositor actually blending two simultaneous sessions (look for
   `SsdOverlay` "session state -> 3" (FOCUSED) in logcat, then the dock over
   the stream).
2. The GLES swapchain path on the phone (format list, framebuffers).
3. Click regions and the aim cursor against the real tag geometry.

Debug switch for tracing the input chain:

```sh
adb shell am broadcast -a org.supersimpledaydream.app.DEBUG_LOGS \
  -n org.supersimpledaydream.app/.debug.DebugReceiver --ez enabled true
```

## NFC autostart (Daydream View)

The viewer's NFC tag is a read-only NDEF message (dumped from hardware):

| Record | Type | Payload |
|---|---|---|
| 1 | MIME `google.vr/rsvd` | `00 00 00 00` |
| 2 | MIME `google.vr/ver` | `00 00 00 03` |
| 3 | MIME `google.vr/data` | `08 03` |
| 4 | AAR | `com.google.vr.vrcore` |

The AAR points at Google VR Services, which no longer installs; letting the
normal tag dispatch run would bounce to the Play Store. Two paths are
implemented instead, no root involved:

1. **Reader mode (primary).** While the app is in the foreground it enables
   NFC reader mode; inserting the phone into the viewer is intercepted
   before the dispatch system, the tag is checked for `google.vr/*`
   records, and the VR shell starts directly.
2. **NDEF intent filter (backup).** `ACTION_NDEF_DISCOVERED` with MIME
   `google.vr/rsvd` is declared on the launcher; on some builds it wins
   before the AAR, on others the AAR still wins, so the reader mode path is
   the reliable one.

Caveats: NFC needs the screen on and the device unlocked; the tag itself is
read-only so it cannot be rewritten to carry our own AAR. Cardboard-style
viewers could get a freshly written tag with our AAR if we ever want
insertion-from-anywhere.
