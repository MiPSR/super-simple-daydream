# Android runtime architecture

How Monado's Android runtime is packaged, and how our app will host it.

## Components

| Piece | What it is |
|---|---|
| `libopenxr_monado.so` | The OpenXR runtime implementation. Loaded by OpenXR apps through the loader. |
| `monado-service` | The runtime server: device layer, compositor, IPC. Present in the out-of-process flavor. |
| `RuntimeService` | An exported Android bound service with intent filter `org.khronos.openxr.OpenXRRuntimeService`. It carries metadata pointing at `libopenxr_monado.so` and OpenXR major version 1. Its binder is null: it exists so the loader can discover the runtime. |
| `MonadoVrListener` | Optional service for Android's VR mode (`android.service.vr.VrListenerService`), guarded by `BIND_VR_LISTENER_SERVICE`. |
| OpenXR Runtime Broker | Khronos app that lets the user select the active runtime. Without it, the loader has no runtime to talk to. |

The runtime APK manifest declares all of this (see Monado
`src/xrt/targets/openxr_android/src/main/AndroidManifest.xml`).

## In-process vs out-of-process

Monado's Gradle project has two flavors:

- `inProcess`: `XRT_FEATURE_SERVICE=OFF`, the runtime runs inside the client app
  process (`openxr_monado` target).
- `outOfProcess`: `XRT_FEATURE_SERVICE=ON`, the runtime server runs separately
  (`openxr_monado` + `monado-service`).

For our app the out-of-process model is the one that allows a shell and a
client app to coexist while the runtime keeps running in the background.
The in-process build is the fastest way to validate that a client (WiVRn)
starts at all, so bring-up uses it first.

## Daydream controller: our BLE host stays

- Monado's Daydream controller driver is **not built by default**
  (`DRIVER_DAYDREAM: OFF`).
- On Android, Monado's Bluetooth layer compiles to stubs
  (`os_ble_stubs.c`): there is no native BLE backend.
- Therefore the Daydream controllers are read by our Kotlin BLE service and
  fed into the runtime, not by Monado's BLE driver.

The bridge: on Android, `aux_os_ble` is built from
`os_ble_virtual_android.c` (a tracked Monado patch). It implements the
`os_ble` API as a packet queue. Our BLE host pushes the raw 20-byte packets
through the JNI function `NativeDaydream.nativePushPacket`, and Monado's
existing Daydream driver turns them into a `khr/simple_controller` device
(select, menu, aim, grip).

## What our app has to do

1. Package `libopenxr_monado.so` (and `monado-service` for out-of-process).
2. Declare the `RuntimeService` (and optionally the VR listener) in our
   manifest, with the same metadata.
3. Be selected in the Runtime Broker.
4. Run the shell activity and the runtime service in the same APK, with the
   input service alongside.

We can reuse the tiny `RuntimeService.kt` (a null-binder metadata service) from
Monado's `android_common` module under its BSL-1.0 license; the VR listener is
optional on a normal phone.

## What our app hosts today

The app APK packages the runtime and the service-side Java classes:

- `libopenxr_monado.so` (in-process or IPC client, depending on the build)
- `libmonado-service.so` (out-of-process server)
- `org.freedesktop.monado.ipc.IMonado` AIDL interface
- `Client.java` (loaded into the OpenXR client app by the runtime)
- `MonadoImpl.java` (binder server delegating to the native service)
- `MonadoService.java` (foreground service hosting the runtime server)
- `RuntimeService` (metadata-only service for loader/broker discovery)
- Monado's Android JNI helpers under `org.freedesktop.monado.auxiliary`

AGP must have `buildFeatures { aidl = true }`, and Kotlin cannot reference the
AIDL-generated `IMonado` (Kotlin compiles before AIDL-generated Java), so the
service class is Java.

## Native build

Monado is built for Android with the NDK toolchain:

```
cmake -GNinja -B build-android -S . \
  -DCMAKE_TOOLCHAIN_FILE=$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=26 -DCMAKE_BUILD_TYPE=Release \
  -DEigen3_DIR=.../share/eigen3/cmake \
  -DVulkan_INCLUDE_DIR=$ANDROID_NDK_ROOT/.../sysroot/usr/include \
  -DEGL_INCLUDE_DIR=... -DEGL_LIBRARY=... \
  -DOpenGLES_V3_INCLUDE_DIR=... -DOpenGLES_V3_LIBRARY=...
ninja -C build-android
```

The NDK 30 build needs one upstream patch so far: a missing `<vector>` include
in the JNI wrapper header (`patches/monado/0001-aux-android-include-vector.patch`).
