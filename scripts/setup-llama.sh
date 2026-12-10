#!/usr/bin/env bash
# Fetches llama.cpp into the llama module's cpp directory.
#
#   ./scripts/setup-llama.sh                                    use the pinned default below
#   LLAMA_CPP_REF=<tag-or-branch> ./scripts/setup-llama.sh    use another version
#
# Default: tag b13120. engine_core.cpp (text + image path, libmtmd) and jni_bridge.cpp were compiled against the
# real headers of exactly this tag in a host check (-fsyntax-only for the JNI file, full compile + link for the
# engine core). Newer tags may change the llama.cpp / libmtmd API; if a newer one breaks the build, go back to
# this tag or build with -DMYAI_ENABLE_VISION=OFF.
set -uo pipefail

REF="${LLAMA_CPP_REF:-b13120}"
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
    echo "::warning title=llama.cpp tag not found::ref '$REF' could not be fetched. Falling back to the default branch, so this build is NOT reproducible and the JNI code may not match its API."
    if [ "${LLAMA_CPP_STRICT:-0}" = "1" ]; then
      echo "LLAMA_CPP_STRICT=1: refusing to fall back to the default branch."
      exit 1
    fi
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
