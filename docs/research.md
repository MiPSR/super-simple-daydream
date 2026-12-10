# Daydream + WiVRn: sources and information

## Existing software

- **Monado** is an open-source OpenXR runtime for Linux, Windows and Android.
  https://monado.dev/ · https://monado.freedesktop.org/
- **Monado on Android** supports the built-in IMU of most smartphones, has an out-of-process compositor, and as of October 2025 supports Google Cardboard viewers, including QR-code optical calibration.
  https://monado.pages.freedesktop.org/monado/group__drv__android.html
  https://www.collabora.com/news-and-blog/blog/2025/10/31/expanding-access-to-xr-bringing-google-cardboard-support-to-monado/
- **OpenXR Runtime Broker** (Khronos) lets an Android app be selected as the active OpenXR runtime.
  https://gitlab.freedesktop.org/monado/utilities/openxr-android-broker
- **Monado Daydream driver** is a driver for the Google Daydream Controller over BLE, using Monado's Bluetooth LE support.
  https://monado.pages.freedesktop.org/monado/group__drv__daydream.html
- **WiVRn** is a FOSS Linux OpenXR streaming application for standalone Android headsets, built on Monado. The client decodes video with MediaCodec and can forward keyboard, mouse and gamepad from the headset to the PC.
  https://github.com/WiVRn/WiVRn · https://github.com/WiVRn/WiVRn-APK · https://wivrn.org/
- **WiVRn client manifest** requires `android.hardware.vr.headtracking` (required=true, version 1) and the OpenXR permissions.
  https://github.com/WiVRn/WiVRn/blob/master/AndroidManifest.xml
- **monado-phone** is an experimental Monado fork and Android app that streams PC VR to a phone over UDP/HEVC, decodes with MediaCodec, and uses ARCore for 6DOF plus MediaPipe for hand tracking and controller emulation.
  https://github.com/ttomf/monado-phone
- **PhoneVR** uses a phone as an HMD for SteamVR, built on ALVR. It supports some smartphones on Android 8.
  https://github.com/PhoneVR-Developers/PhoneVR · https://github.com/PhoneVR-Developers/ALVR-phonevr
- **ALVR** is an open-source PC VR streaming project.
  https://github.com/alvr-org/ALVR

## Daydream controller

- Daydream controller BLE service: `0000fe55-0000-1000-8000-00805f9b34fb`
  - Pose notification characteristic: `00000001-1000-1000-8000-00805f9b34fb`
  - Control characteristic: `00000002-1000-1000-8000-00805f9b34fb` (write `0x0` to recenter, `0x1` to disconnect)
- On controller firmware 1.2.11+, the host must be bonded/paired to receive notifications.
- The controller reports orientation (quaternion), accelerometer, gyroscope, touchpad, buttons and battery. It is 3DOF.
- **daydream-catcher** is a Rust crate for parsing Daydream and GearVR packets, with a protocol writeup.
  https://github.com/nullstalgia/daydream-catcher
- **Daydream-Controller-SteamVR** is a native SteamVR driver and protocol report.
  https://github.com/krnelpan1c/Daydream-Controller-SteamVR
- **Daydream2HID** protocol breakdown.
  https://hardfault.life/p/daydream-controller
- Original reverse-engineering writeup.
  https://medium.com/hackernoon/how-i-hacked-google-daydream-controller-c4619ef318e4

## Android input and BLE

- Android `BluetoothHidDevice` lets an app act as a Bluetooth HID device (gamepad, keyboard, mouse) on Android 9+.
  https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice
- **JoyCon Droid** is an existing app that uses Android's HID device profile.
  https://joycondroid.gitbook.io/joycondroid/faq
- Rust BLE crates with Android support: `rblue`, `bluest`, `android-ble`.
  https://docs.rs/rblue/latest/rblue/ · https://github.com/alexmoon/bluest

## Multiple Daydream controllers

- Google's VR SDK added multi-controller support in 2018 for devices that support two controllers.
  https://9to5google.com/2018/07/13/google-daydream-vr-multiple-controller-support/
- Earlier Google statements said only one Daydream controller was supported by design; users have reported connecting two anyway.
  https://www.reddit.com/r/daydream/comments/5q42vp/how_i_managed_to_use_two_google_daydream/

## Old Google VR stack

- Daydream VR support was dropped from Android 11.
  https://www.theverge.com/2020/10/2/21499133/google-daydream-vr-android-11-drops-support
- The Google VR SDK is deprecated; the open-source Cardboard SDK remains.
  https://github.com/googlevr/cardboard
