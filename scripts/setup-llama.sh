#!/usr/bin/env bash
# Fetches llama.cpp into the llama module's cpp directory.
#
#   LLAMA_CPP_REF=<tag-or-branch> ./scripts/setup-llama.sh    pin a specific version (recommended)
#   ./scripts/setup-llama.sh                                    use the default branch (NOT reproducible)
#
# llama.cpp release tags look like "b1234". The JNI bridge (jni_bridge.cpp) was written against the current
# C API and has not been compiled yet, so after the first green build, copy the "llama.cpp ready:" line from
# the log and pin that tag in LLAMA_CPP_REF (and in the workflow input default) so builds stay reproducible.
set -uo pipefail

REF="${LLAMA_CPP_REF:-}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/inference/llama/src/main/cpp/llama.cpp"
URL="https://github.com/ggml-org/llama.cpp"

if [ -f "$DEST/CMakeLists.txt" ]; then
  echo "llama.cpp already present at $DEST"
  exit 0
fi

fetched=0
if [ -n "$REF" ]; then
  echo "Trying llama.cpp ref '$REF' ..."
  rm -rf "$DEST"
  if git clone --depth 1 --branch "$REF" "$URL" "$DEST"; then
    fetched=1
  else
    echo "WARNING: ref '$REF' could not be fetched; falling back to the default branch."
  fi
fi

if [ "$fetched" -eq 0 ]; then
  echo "Cloning the llama.cpp default branch (not reproducible; pin a tag once the build passes) ..."
  rm -rf "$DEST"
  git clone --depth 1 "$URL" "$DEST" || true
fi

if [ ! -f "$DEST/CMakeLists.txt" ]; then
  echo "Could not fetch llama.cpp"
  exit 1
fi

DESC="$(git -C "$DEST" describe --tags --always 2>/dev/null || git -C "$DEST" rev-parse --short HEAD)"
COMMIT="$(git -C "$DEST" rev-parse HEAD 2>/dev/null || echo unknown)"
echo "llama.cpp ready: $DESC (commit $COMMIT)"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### llama.cpp used for this build"
    echo "- version: \`$DESC\`"
    echo "- commit: \`$COMMIT\`"
    echo "- To make builds reproducible, set the workflow input default / \`LLAMA_CPP_REF\` to a release tag (\`bNNNN\`) that builds."
  } >> "$GITHUB_STEP_SUMMARY"
fi
