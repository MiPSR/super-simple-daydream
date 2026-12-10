{
  pkgs ? import <nixpkgs> { },
}:

pkgs.mkShell {
  packages = with pkgs; [
    jdk17
    kotlin
    gradle
    cmake
    ninja
    git
    android-tools
  ];

  shellHook = ''
    echo "Super Simple Daydream dev shell"
    echo "  kotlinc: $(kotlinc -version 2>&1 | head -n1)"
    echo "  java:    $(java -version 2>&1 | head -n1)"
  '';
}
