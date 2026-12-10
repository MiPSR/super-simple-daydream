# Super Simple Daydream

A minimal VR platform for Android phones in Daydream View / Cardboard-style
viewers. It provides an OpenXR runtime (Monado-based), a simple VR shell with a
dock and launcher, Daydream controller input over BLE, gamepad support and
remapping.

The goal is to run ordinary VR clients (WiVRn first) on a phone without root,
with the Daydream controllers acting as 3DOF VR controllers.

## Status

Early bring-up. The runtime builds for Android and is packaged in the app; the
input, settings and launcher layers exist; nothing has been validated on
hardware yet.

## Layout

| Path | Contents |
|---|---|
| `app/` | Android app: shell, launcher, settings, BLE input, runtime host |
| `core/` | Pure Kotlin logic: Daydream protocol, remapping, tracking, settings |
| `docs/` | Research, protocol and architecture notes |
| `patches/monado/` | Patches applied to the pinned Monado checkout |
| `scripts/` | Build and test helpers |
| `third_party/monado.rev` | Monado URL, tag and commit pin |
| `specs.md`, `plan.md` | Product specification and implementation plan |

## Requirements

Nix (flakes not required). The shells use `nixpkgs` from `NIX_PATH`.

## Build and test

Core logic and tests:

```sh
nix-shell --run ./scripts/check-core.sh
```

Android app (downloads the SDK/NDK through Nix):

```sh
nix-shell android-sdk.nix --run 'gradle :app:assembleDebug'
```

The Monado runtime is built separately and staged into
`app/src/main/jniLibs/` (gitignored):

```sh
./scripts/fetch-monado.sh
./scripts/build-monado-android.sh inprocess     # runtime inside the client app
./scripts/build-monado-android.sh outofprocess  # runtime server for the shell
```

## Constraints

- No root.
- No forking or patching WiVRn: stock APKs only.
- Android 10+ (API 29), arm64.
- Daydream View primary; Cardboard viewers through calibration.

## License

See `LICENSE`. Code copied from Monado keeps its BSL-1.0 headers.
