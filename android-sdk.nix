{
  pkgs ? import <nixpkgs> {
    config = {
      allowUnfree = true;
      android_sdk.accept_license = true;
    };
  },
}:

let
  android = pkgs.androidenv.composeAndroidPackages {
    includeNDK = false;
    includeEmulator = false;
  };
  sdk = "${android.androidsdk}/libexec/android-sdk";

  # `ndk-bundle` itself stack-overflows in this nixpkgs snapshot, the list works.
  ndk = builtins.head (
    pkgs.androidenv.composeAndroidPackages {
      includeNDK = true;
      includeEmulator = false;
    }
  ).ndk-bundles;
  ndkVersion = "30.0.16248370";
in
pkgs.mkShell {
  packages = with pkgs; [
    jdk17
    gradle
    cmake
    ninja
    git
    android-tools
    eigen
    glslang
    pkg-config
    python3
  ];

  GRADLE_USER_HOME = "./.gradle";

  shellHook = ''
    export EIGEN3_DIR="${pkgs.eigen}/share/eigen3/cmake"
    # The Nix store is read-only and Gradle/AGP wants to install SDK
    # components into it. Build a writable overlay once: everything is
    # symlinked except platforms/ and build-tools/, which stay real writable
    # directories. Never delete it while another shell may be using it.
    overlay="$PWD/.android-sdk"
    if [ ! -d "$overlay" ]; then
      mkdir -p "$overlay/platforms" "$overlay/build-tools"
      for entry in ${sdk}/*; do
        name="$(basename "$entry")"
        case "$name" in
          platforms|build-tools) continue ;;
        esac
        ln -s "$entry" "$overlay/$name"
      done
      ln -s ${sdk}/platforms/* "$overlay/platforms/" 2>/dev/null || true
      ln -s ${sdk}/build-tools/* "$overlay/build-tools/" 2>/dev/null || true
    fi

    mkdir -p "$overlay/ndk"
    [ -e "$overlay/ndk/${ndkVersion}" ] || ln -s ${ndk}/libexec/android-sdk/ndk-bundle "$overlay/ndk/${ndkVersion}"
    [ -e "$overlay/ndk-bundle" ] || ln -s ${ndk}/libexec/android-sdk/ndk-bundle "$overlay/ndk-bundle"

    export ANDROID_HOME="$overlay"
    export ANDROID_SDK_ROOT="$overlay"
    export ANDROID_NDK_ROOT="$overlay/ndk/${ndkVersion}"
    export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"

    # AGP otherwise tries to install its pinned CMake into the SDK.
    cat > local.properties <<EOF
sdk.dir=$ANDROID_HOME
cmake.dir=$(dirname "$(dirname "$(command -v cmake)")")
EOF

    echo "Android SDK overlay: $ANDROID_HOME"
    echo "Android NDK: $ANDROID_NDK_ROOT"
  '';
}
