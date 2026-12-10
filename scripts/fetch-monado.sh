#!/usr/bin/env bash
# Fetch the pinned Monado checkout used by the runtime build.
#
# Submodules are not possible here: this repository is SHA-256 and Monado's
# history is SHA-1. The pin lives in third_party/monado.rev.
set -euo pipefail
cd "$(dirname "$0")/.."

pin=third_party/monado.rev
url=$(sed -n 's/^url=//p' "$pin")
commit=$(sed -n 's/^commit=//p' "$pin")
dir=third_party/monado

if [ -z "$url" ] || [ -z "$commit" ]; then
    echo "invalid $pin" >&2
    exit 1
fi

if [ ! -d "$dir/.git" ]; then
    mkdir -p "$dir"
    git -C "$dir" init -q
    git -C "$dir" remote add origin "$url"
fi

git -C "$dir" remote set-url origin "$url"
git -C "$dir" fetch --depth 1 origin "$commit"
git -C "$dir" checkout -q -f "$commit"

for patch in patches/monado/*.patch; do
    [ -e "$patch" ] || continue
    if git -C "$dir" apply --check "$patch" 2>/dev/null; then
        git -C "$dir" apply "$patch"
        echo "applied $(basename "$patch")"
    fi
done

echo "Monado at $(git -C "$dir" describe --tags --always 2>/dev/null || git -C "$dir" rev-parse --short HEAD)"
