# MY AI

A private AI assistant for Android. It runs open-source GGUF models on the phone with llama.cpp.
No account, no API key, no subscription and no external AI service is needed.

**Status: first skeleton (Agent 2), with Agent 3 hardening (`docs/AGENT3_HANDOFF.md`) and a reworked offline engine by Agent 4 (`docs/AGENT4_HANDOFF.md`, `docs/OFFLINE_ENGINE.md`).** The code was written but **has not been compiled or run yet**
(no Android SDK in the environment where it was produced). The first GitHub Actions run is the real
test; expect to fix a few compile errors, most likely at the llama.cpp JNI boundary. See "Known limits".

## What is in this project

| Area | Where |
|---|---|
| Chat UI, history, rename/delete/pin, search | `feature/chat`, `feature/conversations` |
| Model import (.gguf), download by link, selector | `feature/models` |
| Settings, memory facts, privacy controls | `feature/settings` |
| Offline AI (llama.cpp via JNI) | `inference/llama` |
| Optional online mode (your own server only) | `inference/online` |
| Voice input/output (Android platform APIs) | `feature/voice` |
| Image picker/downscaler (not yet used by any engine) | `feature/vision` |
| Room database, DataStore, Keystore secret store | `core/database`, `core/datastore` |
| Interfaces, prompt building, use cases, tests | `core/domain` |
| Architecture documents | `docs/` |

## Requirements

- A device with **ARM64 and 6 GB RAM or more** (minimum supported).
- To build: JDK 17, Android SDK 35, NDK `27.2.12479018`, CMake `3.22.1`, Git.

## Build with GitHub Actions (recommended)

1. Create a GitHub repository and push this project.
2. Open the **Actions** tab, run **Build APK** (it also runs on every push to `main`).
3. Download the artifact `MyAI-debug-apk` and install `app-debug.apk` on your phone
   (allow "install unknown apps" for your browser or file manager).

The workflow installs the SDK pieces with `scripts/setup-sdk.sh`, runs `scripts/setup-llama.sh` (clones llama.cpp; see below),
and builds with Gradle 8.10.2. By default it uses the llama.cpp default branch and prints the exact version in the job summary; pin a release tag (`bNNNN`) in the workflow input or `LLAMA_CPP_REF` once a build passes. If the build fails, the job uploads a `MyAI-build-reports` artifact.

Signed release APK: add the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`,
then push a tag such as `v0.1.0`.

## Build on your computer

```bash
./scripts/setup-llama.sh          # fetches llama.cpp into inference/llama/src/main/cpp/llama.cpp
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle wrapper --gradle-version 8.10.2   # one time; the wrapper jar is not shipped in this zip
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest :core:domain:test
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## First run

1. Get a GGUF model file (small instruct models of about 1 to 3 billion parameters in Q4 quantisation
   suit a 6 GB phone). Check its licence.
2. Open **Models** > **Import .gguf file** (or **Download from link** with a direct https link).
3. Start a new chat and write a message. Replies stream in from the model on your phone.

MY AI does not bundle or auto-download any model.

## Known limits (honest list)

- **Offline engine (Agent 4)**: the native core logic is covered by host tests (`scripts/test-native.sh`, stubbed `llama.h`), but nothing has been compiled against real llama.cpp or run on a phone. See `docs/OFFLINE_ENGINE.md` for what is and is not verified, model compatibility, and performance notes (no KV-cache reuse yet).

- **Not compiled or tested yet.** Nothing here may be called "working" until CI is green and a real
  device test passes (`docs/TESTING.md`).
- The llama.cpp version is not pinned to a verified API: the JNI code was written for the 2025 C API and was never compiled. `scripts/setup-llama.sh` uses the default branch unless `LLAMA_CPP_REF` is set (the earlier default tag `v1.0.0` is, as far as I know, not a llama.cpp release tag, so it always fell back to the default branch). The JNI file
  `inference/llama/src/main/cpp/jni_bridge.cpp` is written against the current C API names
  (`llama_model_load_from_file`, `llama_init_from_model`, `llama_vocab_*`, sampler chain). If the build
  fails there, adapt that one file to the headers of the tag you use.
- Speed depends on the phone. Expect a few tokens per second for small models. Default native build
  targets `armv8.2-a+dotprod`; change `GGML_CPU_ARM_ARCH` in the llama CMakeLists if a device crashes with SIGILL.
- **Image understanding is not available.** The picker and preprocessor exist, but `LlamaEngine`
  reports no image support, so the button stays hidden. It needs a multimodal GGUF plus llama.cpp's
  multimodal library (planned milestone M8).
- Voice uses Android's recognizer and text-to-speech. Urdu works only if the device has those
  language packs/voices. Roman Urdu is read by an English voice.
- Small offline models are weak at Urdu and Roman Urdu.
- Model downloads run while the app is open (resumable if paused or interrupted). The architecture's
  WorkManager/foreground-service version is not built yet.
- Chat search uses a simple text match, not the full-text index from the architecture.
- No bundled Urdu font (system fonts are used).
- Context is rebuilt for every message (no KV-cache reuse), so long chats get slower.
- The Gradle wrapper jar is not included; use `gradle wrapper` once (CI does not need it).
