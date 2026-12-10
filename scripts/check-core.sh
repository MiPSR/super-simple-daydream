#!/usr/bin/env bash
# Compile and run the pure-Kotlin core tests inside the project Nix shell.
set -euo pipefail
cd "$(dirname "$0")/.."

nix-shell --run '
set -euo pipefail
rm -rf build/core
mkdir -p build/core/classes
kotlinc core/src/main/kotlin core/src/test/kotlin -d build/core/classes
kotlinr -cp build/core/classes org.supersimpledaydream.core.TestMainKt
'
