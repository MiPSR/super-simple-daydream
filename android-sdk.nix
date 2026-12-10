{
  pkgs ? import <nixpkgs> {
    config = {
      allowUnfree = true;
      android_sdk.accept_license = true;
    };
  },
}:

let
  # The NDK is only needed once the native runtime module lands; add
  # `includeNDK = true` (and ANDROID_NDK_ROOT) at that point.
  android = pkgs.androidenv.composeAndroidPackages {
    includeNDK = false;
    includeEmulator = false;
  };
  sdk = "${android.androidsdk}/libexec/android-sdk";
in
pkgs.mkShell {
  packages = with pkgs; [
    jdk17
    gradle
    cmake
    ninja
    git
    android-tools
  ];

  GRADLE_USER_HOME = "./.gradle";

  shellHook = ''
    # The Nix store is read-only and Gradle/AGP wants to install SDK
    # components into it. Build a writable overlay: everything is symlinked
    # except platforms/ and build-tools/, which stay real writable directories.
    overlay="$PWD/.android-sdk"
    rm -rf "$overlay"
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

    export ANDROID_HOME="$overlay"
    export ANDROID_SDK_ROOT="$overlay"
    echo "Android SDK overlay: $ANDROID_HOME"
  '';
}
