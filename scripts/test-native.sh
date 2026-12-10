#!/usr/bin/env bash
# Host-side tests for the native engine core (engine_core.cpp) against a stub of llama.h.
# Needs only g++ (no Android SDK, no llama.cpp, no network). Runs under AddressSanitizer + UBSan.
# This verifies MY logic (cancellation, UTF-8 streaming, error codes, cleanup). It does NOT verify that
# the llama.cpp function signatures match the version you build against; the real build does that.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CPP="$ROOT/inference/llama/src/main/cpp"
T="$ROOT/inference/llama/src/test/cpp"
OUT="${TMPDIR:-/tmp}/myai_native_test"
g++ -std=c++17 -g -O1 -Wall -Wextra -fsanitize=address,undefined -fno-omit-frame-pointer -pthread \
  -I"$T/stub" -I"$CPP" \
  "$CPP/engine_core.cpp" "$T/stub/llama_stub.cpp" "$T/engine_core_test.cpp" -o "$OUT"
"$OUT"

# Image path (engine_core.cpp compiled with -DMYAI_VISION) against stubs of llama.h and libmtmd.
OUTV="${TMPDIR:-/tmp}/myai_native_vision_test"
g++ -std=c++17 -g -O1 -Wall -Wextra -DMYAI_VISION -fsanitize=address,undefined -fno-omit-frame-pointer -pthread \
  -I"$T/stub" -I"$CPP" \
  "$CPP/engine_core.cpp" "$T/stub/llama_stub.cpp" "$T/stub/mtmd_stub.cpp" "$T/vision_core_test.cpp" -o "$OUTV"
"$OUTV"
