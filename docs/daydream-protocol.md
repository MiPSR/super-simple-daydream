# Daydream controller protocol

The Daydream controller ("Paprika") is a BLE peripheral. The phone is the
central. No root is involved.

## GATT

Service `0000fe55-0000-1000-8000-00805f9b34fb`

| Characteristic | UUID | Direction |
|---|---|---|
| Pose / buttons | `00000001-1000-1000-8000-00805f9b34fb` | notify |
| Control | `00000002-1000-1000-8000-00805f9b34fb` | write |
| Battery millivolts | `00000003-1000-1000-8000-00805f9b34fb` | read/notify |

Control writes: `0x00` recenter, `0x01` disconnect (lets the controller sleep).
Newer controller firmware requires the host to be bonded before pose
notifications are delivered.

Two controllers are two independent peripherals. Android's BLE stack can hold
both connections; identify each by its MAC address and assign left/right.

## 20-byte pose packet

Big-endian bit stream, most significant bit first.

| Field | Bits | Type | Conversion |
|---|---|---|---|
| Timestamp (ms, lower 9 bits) | 9 | u16 | wraps every 512 ms |
| Payload index | 5 | u8 | wraps at 32 |
| Orientation X | 13 | i16 | `raw / 4095 * 2π` rad |
| Orientation Y | 13 | i16 | same |
| Orientation Z | 13 | i16 | same |
| Acceleration X | 13 | i16 | `raw / 4095 * 8` g |
| Acceleration Y | 13 | i16 | same |
| Acceleration Z | 13 | i16 | same |
| Gyroscope X | 13 | i16 | `raw / 4095 * 2048` deg/s |
| Gyroscope Y | 13 | i16 | same |
| Gyroscope Z | 13 | i16 | same |
| Touch X | 8 | u8 | 0..255, left to right |
| Touch Y | 8 | u8 | 0..255, top to bottom |
| Buttons | 5 | bits | volume up, volume down, app/menu, home, touchpad click |
| XKF3 warnings | 7 | bits | inclination, heading, vertical field, MFM, distortion, clipping, invalid quat |
| Unused | 1 | bit | possibly uninitialized memory |

Total: 160 bits = 20 bytes.

Notes:

- Orientation is a **rotation vector** (scaled axis-angle), not quaternion
  components. Convert with `q = (axis * sin(angle/2), cos(angle/2))` where the
  vector length is the angle in radians.
- Touch `(0, 0)` means "no finger detected"; otherwise the coordinate is a
  position inside the circular touchpad (the exact corner is unreachable).
- The touchpad is a square coordinate space but physically circular.
- The controller is 3DOF: orientation only, no position.

## References

- Rust parser and writeup: https://github.com/nullstalgia/daydream-catcher
- SteamVR driver and protocol report: https://github.com/krnelpan1c/Daydream-Controller-SteamVR
- Protocol breakdown: https://hardfault.life/p/daydream-controller
- Original hacking writeup: https://medium.com/hackernoon/how-i-hacked-google-daydream-controller-c4619ef318e4
