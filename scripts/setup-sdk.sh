#!/usr/bin/env bash
# Installs the Android SDK pieces this project needs on a GitHub-hosted runner.
# The runner already ships the SDK and command-line tools, so no extra setup action is required.
set -eu
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
SDKM="$SDK/cmdline-tools/latest/bin/sdkmanager"
if [ ! -x "$SDKM" ]; then
  SDKM="$(command -v sdkmanager || true)"
fi
[ -n "$SDKM" ] || { echo "sdkmanager not found"; exit 1; }
yes | "$SDKM" --licenses > /dev/null || true
"$SDKM" "ndk;27.2.12479018" "cmake;3.22.1" "platforms;android-35" "build-tools;35.0.0"
