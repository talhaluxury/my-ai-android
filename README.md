# MY AI

A private AI assistant for Android. It runs open-source GGUF models on the phone with llama.cpp.
No account, no API key, no subscription and no external AI service is needed.

**Status: not yet built. Release prep by Agent 8; earlier: first skeleton (Agent 2), with Agent 3 hardening (`docs/AGENT3_HANDOFF.md`) and a reworked offline engine by Agent 4 (`docs/AGENT4_HANDOFF.md`, `docs/OFFLINE_ENGINE.md`).** The code was written but **has not been compiled or run yet**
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

1. Create a GitHub repository and push this project (see "Upload to GitHub").
2. Open the **Actions** tab, run **Build APK** (it also runs on every push to `main`).
3. Download the artifact `MyAI-debug-apk`, unzip it, and install `app-debug.apk` (docs/INSTALLATION.md).

Details, versions and local builds: [docs/BUILD.md](docs/BUILD.md). Signed releases: [docs/RELEASE.md](docs/RELEASE.md).
If the build fails, download `MyAI-build-reports`. llama.cpp is pinned to tag `b13120` in `scripts/setup-llama.sh`.

## Upload to GitHub

```bash
cd MyAI
git init -b main
git add .
git status            # check: no *.keystore, *.jks, *.gguf, local.properties
git commit -m "Initial import of MY AI"
git remote add origin https://github.com/<your-user>/<your-repo>.git
git push -u origin main
```

Then open the **Actions** tab. Optionally run **Generate Gradle wrapper** once and commit the files it produces.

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
- The llama.cpp tag `b13120` (pinned in `scripts/setup-llama.sh`) could not be checked or compiled against by Agent 8 (no network). If the tag cannot be fetched the script warns and falls back to the default branch (tag builds fail instead). If the build breaks in `jni_bridge.cpp`/`engine_core.cpp`, adapt them to the headers of the tag you use, or build with `-DMYAI_ENABLE_VISION=OFF`.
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
- The Gradle wrapper jar is not included; run the **Generate Gradle wrapper** workflow once (CI does not need it).


## Memory and context
Local chat memory, personal notes, budgeted context with digest of old messages, message search and "Clear conversation" are described in `docs/MEMORY_SYSTEM.md` (status and limits in `docs/AGENT5_HANDOFF.md`).

Voice input/output and image understanding (optional, on-device) are described in `docs/VOICE_VISION.md`; status and untested parts are in `docs/AGENT6_HANDOFF.md`.

## Current status (Agent 8)
No verified APK yet: the Gradle build has not been run by any agent (see docs/KNOWN_ISSUES.md). Build with GitHub Actions and follow
[docs/TESTING.md](docs/TESTING.md) for ARM64 phone tests and known limitations.
