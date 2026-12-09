# Agent 3 handoff (Android application foundation)

Nothing in this project has been compiled or run. Agent 3 worked without an Android SDK, Gradle or network,
so every change below is checked by reading only. The first GitHub Actions run is the real test.

## What Agent 3 changed
Additive changes only; no existing feature was removed.

- **Interrupted-reply recovery**: `MessageDao.markStaleStreamingInterrupted`, `MessageRepository.recoverInterrupted`
  (new interface member, implemented in `MessageRepositoryImpl`), called from `MyAiApplication.onCreate`.
- **Local crash report**: `app/.../CrashLog.kt` + a dialog in `MainActivity`. `core/common/.../Diagnostics.kt`
  (`Throwable.safeSummary`) omits exception messages so chat text cannot leak. Nothing is sent anywhere.
- **Build reproducibility**: `scripts/setup-llama.sh` no longer defaults to the non-existent tag `v1.0.0`; it prints the
  exact llama.cpp version and writes it to the job summary. Workflows upload build reports on failure and
  cancel superseded runs.
- **Tests**: `core/domain/src/test/.../CommonUtilsTest.kt`.
- **Docs**: README, `docs/TESTING.md` (steps 14 and 15), this file.

## Instructions for the next agent
1. Do not start new features before the first CI run. Push, run **Build APK**, and read the job summary for the
   llama.cpp version used. If the build fails, download the `MyAI-build-reports` artifact.
2. Expect the first failures in `inference/llama/src/main/cpp/jni_bridge.cpp` (written against the current llama.cpp
   C API, never compiled). Fix only that file to match the headers of the fetched version, then pin the working tag
   (`bNNNN`) in `LLAMA_CPP_REF` and the workflow input default.
3. Contracts live in `core/domain/.../Repositories.kt`, `core/inference-api/.../InferenceApi.kt` and
   `core/model/.../Models.kt`. Change them only with a matching update to `docs/INTERFACES.md`. `MessageRepository`
   gained `recoverInterrupted()`; any new implementation or fake must add it.
4. Feature modules must not depend on each other; `app` owns navigation (`AppNavGraph.kt`).
5. Do not log message content or secrets. Mark a feature "working" only after `docs/TESTING.md` passes on a real
   ARM64 phone, and record the device name there.
6. Image understanding is still not implemented in `LlamaEngine`; it needs a multimodal GGUF plus llama.cpp's multimodal library.
