#!/usr/bin/env bash
# Build Monado's OpenXR runtime for Android (arm64-v8a) and stage the
# libraries into the app.
#
# Usage: build-monado-android.sh [inprocess|outofprocess]
#
# Staged in app/src/main/jniLibs/arm64-v8a/ (gitignored):
#   inprocess:    libopenxr_monado.so (runtime runs in the client process)
#   outofprocess: libopenxr_monado.so + libmonado-service.so (runtime server)
set -euo pipefail
cd "$(dirname "$0")/.."

mode="${1:-inprocess}"
case "$mode" in
    inprocess) service=OFF ;;
    outofprocess) service=ON ;;
    *)
        echo "unknown mode: $mode (expected inprocess or outofprocess)" >&2
        exit 2
        ;;
esac

if [ ! -d third_party/monado ]; then
    ./scripts/fetch-monado.sh
fi

export SSD_MODE="$mode"
export SSD_SERVICE="$service"
export SSD_BUILD_DIR="build-android-$mode"

nix-shell android-sdk.nix --run '
set -euo pipefail
cd third_party/monado

cmake -GNinja -B "$SSD_BUILD_DIR" -S . \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=26 \
    -DCMAKE_BUILD_TYPE=Release \
    -DXRT_FEATURE_SERVICE="$SSD_SERVICE" \
    -DXRT_ANDROID_PACKAGE=org.supersimpledaydream.app \
    -DXRT_BUILD_DRIVER_DAYDREAM=ON \
    -DEigen3_DIR="$EIGEN3_DIR" \
    -DVulkan_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
    -DEGL_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
    -DEGL_LIBRARY="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/26/libEGL.so" \
    -DOpenGLES_V3_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
    -DOpenGLES_V3_LIBRARY="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/26/libGLESv3.so"

ninja -C "$SSD_BUILD_DIR"

dest=../../app/src/main/jniLibs/arm64-v8a
mkdir -p "$dest"
cp "$SSD_BUILD_DIR/src/xrt/targets/openxr/libopenxr_monado.so" "$dest/"
if [ "$SSD_SERVICE" = ON ]; then
    cp "$SSD_BUILD_DIR/src/xrt/targets/service-lib/libmonado-service.so" "$dest/"
else
    rm -f "$dest/libmonado-service.so"
fi
echo "Staged $SSD_MODE runtime libraries in $dest"
'
