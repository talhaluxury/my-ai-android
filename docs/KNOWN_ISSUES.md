# Known issues and limits (honest list)

## Not verified
- **Nothing has been compiled with Gradle.** No Kotlin code (all modules) and no APK has been built or run by any agent.
- Native C++ engine logic passes host tests against a **stub** of `llama.h` / libmtmd; it has not been compiled against
  real llama.cpp in any environment available to Agent 8. The pinned tag `b13120` could not be checked (no network).
- JNI bridge, model loading, generation speed and memory behaviour on real phones are untested.
- Release (R8) build is untested.
- The Gradle wrapper JAR is missing (use the **Generate Gradle wrapper** workflow once).

## Known functional gaps (from earlier agents)
- Regenerate can lose the previous answer (Agent 7 item 3).
- `ReplyGenerator` has no unit tests for persistence, cancel, offline-only and image refusal.
- Compose screens, voice code and the Keystore secret store were not reviewed line by line.
- No KV-cache reuse: long chats get slower.
- Model downloads run only while the app is open (no WorkManager service).
- Search is plain text match, not full-text.
- Urdu/Roman Urdu quality depends on the model; voice needs device language packs.
- Image understanding needs a vision GGUF plus mmproj.

## Configuration notes
- `usesCleartextTraffic=true` is set so the optional online mode can reach a server on the local network; `ServerUrlPolicy`
  refuses `http://` for non-local addresses. Offline-only is the default.
- ARM64 only (`arm64-v8a`); built with `armv8.2-a+dotprod`. Devices without dot-product may crash (SIGILL): change `GGML_CPU_ARM_ARCH`.
- Every CI run installs SDK/NDK and compiles llama.cpp from scratch: expect long first runs (no ccache yet).
- Pushes to `main` run both CI and Build APK (two debug builds).
