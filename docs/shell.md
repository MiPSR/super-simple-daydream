# VR shell

The first shell is a standalone GLES stereo activity (`VrShellActivity`), not
yet an OpenXR overlay. It is the launcher and the place where in-VR controls
live.

## Rendering

- Two eye viewports computed from the panel usage settings and IPD
  (`DisplaySettings`).
- Per eye: a fullscreen ray shader draws the sky gradient and the infinite grid
  floor, then a textured quad draws the launcher panel and the cursor.
- Head orientation comes from Android's rotation vector, converted from ENU to
  the Y-up VR world and recentered on demand.
- Optional lens distortion: the scene renders into an offscreen framebuffer,
  then a radial `r * (1 + k1 r² + k2 r⁴)` pass samples it per eye. `k1`/`k2`
  are in the pre-VR settings; 0 disables the pass.

## Controls

| Input | Action |
|---|---|
| Touchpad | Move the cursor |
| Touchpad click | Activate the hovered app or dock button |
| Home | Recenter |
| App button | Cycle lock: off, position, position + rotation |
| Volume up/down | Scroll the app list |

## Panel

The panel layout is pure Kotlin in `core` (`PanelLayout`) and is shared by
drawing and hit testing: rows are paged above the dock, and the dock holds
Recenter, Lock and Exit.

## Known limits

- No lens calibration: distortion coefficients are manual.
- The shell is not composited over other apps yet. That needs the
  out-of-process runtime's compositor overlay.
- One controller drives the pointer; two-controller assignment exists in the
  BLE layer but not yet in the shell.
