# Agent 6 handoff (voice and vision)

See `docs/VOICE_VISION.md` for behaviour. This file is status and instructions.

## Added files
core/domain: `SpeechText.kt`, `SpeechErrors.kt`, `ImageSupport.kt`; core/ui: `AttachmentThumbnail.kt`;
inference/llama: `ImagePrompt.kt`; tests: `VoiceVisionLogicTest.kt`, `ImagePromptTest.kt`, `vision_core_test.cpp`,
`stub/mtmd.h`, `stub/mtmd-helper.h`, `stub/mtmd_stub.cpp`; docs `VOICE_VISION.md`, `AGENT6_HANDOFF.md`.

## Modified files
Native: `engine_core.{h,cpp}`, `jni_bridge.cpp`, `CMakeLists.txt`. Kotlin engine: `LlamaBridge`, `LlamaNative`,
`LlamaEngine`, `MemoryGuard`, `NativeErrors`. Core: `Models.kt` (6 new settings fields), `SettingsStore.kt`,
`Repositories.kt` (SpeechEvent, TtsEvent, VoiceInput/VoiceOutput extended, ModelRepository.attachMmproj/removeMmproj),
`PromptBuilder`, `ReplyGenerator`, `ModelRepositoryImpl`, `ChatComponents.kt`. Features: voice (input, output),
vision preprocessor, chat (ViewModel, Screen), models (ViewModel, Screen), settings (ViewModel, Screen).
Tooling: `setup-llama.sh` (pin b13120), `test-native.sh`, smoke CMake/test, `build-apk.yml`, `native-smoke.yml`.

## NOT verified (be honest in your report)
- The Gradle/Android build was never run. Compose screens (`ChatScreen`, `ModelsScreen`, `SettingsScreen`,
  `ChatComponents`, `AttachmentThumbnail`) were never compiled: no Compose/Hilt/Room artifacts were reachable.
  Expect small compile errors there; fix them first (`gradle assembleDebug`).
- Nothing ran on a device or emulator: no microphone, recogniser, TTS voice, photo picker or permission flow tested.
- No real vision model was run. The image pipeline was only tested against stubs; against the real headers it was
  compiled and linked, not executed. Run `native-smoke.yml` with model_url, mmproj_url and image_url first.
- mmproj/model compatibility is checked only at first image use.

## Instructions for Agent 7
1. Run CI; fix compile errors in the Compose files and any Hilt wiring (`VoiceModule`, `VisionModule` if any).
2. Run the smoke workflow with a small vision model (e.g. a Gemma/SmolVLM/Qwen-VL GGUF + mmproj, check licences).
3. Manual device checklist: see `docs/TESTING.md` section "Voice and vision (Agent 6)".
4. Possible next steps: real offline STT (whisper.cpp/Vosk) for guaranteed Urdu/Roman Urdu; true pause via a custom
   audio pipeline; caching image embeddings between turns; sending images to online multimodal servers (opt-in).
