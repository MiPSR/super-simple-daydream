#!/usr/bin/env bash
# Build Monado's OpenXR runtime for Android (arm64-v8a).
#
# Artifacts:
#   third_party/monado/build-android/src/xrt/targets/openxr/libopenxr_monado.so
#   third_party/monado/build-android/src/xrt/targets/service-lib/libmonado-service.so
set -euo pipefail
cd "$(dirname "$0")/.."

if [ ! -d third_party/monado ]; then
    ./scripts/fetch-monado.sh
fi

nix-shell android-sdk.nix --run '
set -euo pipefail
cd third_party/monado

if [ ! -f build-android/CMakeCache.txt ]; then
    cmake -GNinja -B build-android -S . \
        -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI=arm64-v8a \
        -DANDROID_PLATFORM=26 \
        -DCMAKE_BUILD_TYPE=Release \
        -DEigen3_DIR="$EIGEN3_DIR" \
        -DVulkan_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
        -DEGL_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
        -DEGL_LIBRARY="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/26/libEGL.so" \
        -DOpenGLES_V3_INCLUDE_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
        -DOpenGLES_V3_LIBRARY="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/26/libGLESv3.so"
fi

ninja -C build-android
'
