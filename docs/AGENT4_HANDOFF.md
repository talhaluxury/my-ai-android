# Agent 4 handoff (offline AI engine)

**Honest status:** the engine was rewritten and hardened, and its native core logic passes 18 host tests (stubbed
`llama.h`, ASan/UBSan). Nothing Kotlin/Gradle/NDK-related has been compiled, and nothing has run against real llama.cpp
or on a phone: the authoring environment had no network, no Android SDK/NDK, no Kotlin compiler. The first CI run is still the
real test. See `docs/OFFLINE_ENGINE.md` ("What has and has not been verified").

## Modified files
* `inference/llama/src/main/cpp/jni_bridge.cpp` (rewritten: thin marshalling, exception-safe, new session API)
* `inference/llama/src/main/cpp/CMakeLists.txt` (adds `engine_core.cpp`)
* `inference/llama/src/main/kotlin/com/myai/inference/llama/LlamaBridge.kt` (new JNI surface)
* `.../LlamaEngine.kt` (rewritten), `.../LlamaModule.kt` (binds `LlamaNative`, `DeviceInfo`)
* `inference/llama/build.gradle.kts` (junit test dependency; `-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` for NDK r27)
* `.github/workflows/ci.yml` (runs `scripts/test-native.sh`)
* `docs/TESTING.md`, `README.md` (offline-engine items), `docs/ARCHITECTURE.md` (one note)

## Added files
* Native: `cpp/engine_core.h`, `cpp/engine_core.cpp`, `cpp/text_utils.h`
* Native tests: `src/test/cpp/engine_core_test.cpp`, `src/test/cpp/stub/{llama.h,llama_stub.h,llama_stub.cpp}`,
  `src/test/cpp/smoke/{native_smoke.cpp,CMakeLists.txt}`, `scripts/test-native.sh`, `.github/workflows/native-smoke.yml`
* Kotlin: `LlamaNative.kt`, `NativeErrors.kt`, `MemoryGuard.kt`, `StopSequenceFilter.kt`, `DeviceInfo.kt`
* Kotlin tests: `src/test/kotlin/.../PureLogicTest.kt` (23 tests), `LlamaEngineTest.kt` (19 tests, fake native layer)
* Docs: `docs/OFFLINE_ENGINE.md`, this file

Unchanged: `core/*` contracts (`InferenceApi.kt`, `Repositories.kt`, `Models.kt`), all UI, database, settings, online engine, voice, vision.

## What changed in behaviour
Real cancellation during prompt processing (previously impossible: the cancellable handle only existed after the prompt had
been processed); model switching cancels a running reply; stop sequences are honoured; low-RAM and allocation failures give
`OutOfMemory` messages instead of crashes; load failures are classified (unsupported architecture vs memory vs corrupt);
native exceptions can no longer cross JNI; idle model is unloaded under memory pressure; threads clamped to CPU cores;
decode failures mid-reply are reported (previously silently ended); only WARN/ERROR native logs reach logcat.

## Remaining issues
1. Never compiled: expect first CI errors in `engine_core.cpp` if llama.cpp renamed any API used (list at the top of
   `stub/llama.h` is exactly the surface used). Then pin the working tag (`LLAMA_CPP_REF` + workflow default).
2. Run the *Native smoke test* workflow with a small GGUF `model_url` of your choice; it is the first real-engine test.
3. No KV-cache reuse: each reply re-processes the full prompt (slow on long chats).
4. `MemoryGuard` thresholds are untuned guesses; verify on a 6 GB phone.
5. Image understanding still not implemented (needs a multimodal GGUF and llama.cpp's multimodal library).
6. Possible SIGILL from `armv8.2-a+dotprod` on older devices; 16 KB page-size flag untested.
7. No repetition penalty/min-p; no per-model prompt template override.
8. `EngineState` (Loading/Ready/Error) is produced but no screen displays "model loading…" yet.

## Notes for Agent 5
* Do not start new features before CI is green and the smoke test passes; fix `engine_core.cpp` only, against the real headers.
* Contract unchanged. `LlamaNative`/`DeviceInfo` are internal to `inference:llama`; do not depend on them from features.
* UI opportunities (not done, to preserve existing UI): show `EngineState.Loading` while the first reply loads a model;
  surface `OutOfMemory` advice (it already reaches the error banner via `userMessage()`); validate the context-size and
  threads settings against RAM; an explicit "unload model" action can call `InferenceEngine.unload()` through a use case.
* A reply cut off by model switch/unload arrives as `Failed(Unknown(...))`; the UI may want a friendlier label.
* Do not log message text. Add new native calls to `LlamaNative` and the fake in `LlamaEngineTest.kt` together.
* Record real-device results (device name, model, tokens/s, RAM) in `docs/TESTING.md`.
