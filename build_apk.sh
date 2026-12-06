#!/usr/bin/env bash
# Build the debug APK inside the android-toolchain image (Unraid host).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
IMAGE="android-toolchain:17"
CACHE="$ROOT/gradle-cache"
mkdir -p "$CACHE"

if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
  docker build -t "$IMAGE" "$ROOT/toolchain"
fi

docker run --rm \
  -v "$ROOT/app:/workspace/app" \
  -v "$CACHE:/root/.gradle" \
  -w /workspace/app "$IMAGE" \
  gradle :app:assembleDebug --no-daemon --console=plain

cp "app/app/build/outputs/apk/debug/app-debug.apk" "$ROOT/AdDnsFilter-debug.apk"
echo "APK: $ROOT/AdDnsFilter-debug.apk"
