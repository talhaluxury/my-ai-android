# Interface contracts
The binding contracts are code:
- `core/inference-api/src/main/kotlin/com/myai/core/inference/InferenceApi.kt` (engines, requests, events, errors)
- `core/domain/src/main/kotlin/com/myai/core/domain/Repositories.kt` (repositories, voice, downloader, secret store)
- `core/model/src/main/kotlin/com/myai/core/model/Models.kt` (shared data classes)

Rules: only Flow, suspend functions and immutable data classes cross module boundaries; do not log
message content or secrets; change a contract only with a PR that updates these files.

## Voice and vision (Agent 6)
- `VoiceInput.listen(locale, onDeviceOnly): Flow<SpeechEvent>` (Ready, Processing, Partial, Final, Error(code)), `stop()`, `cancel()`.
- `VoiceOutput.speak(text, lang, options): Flow<TtsEvent>`, `stop()`, `canPause`, `pause()`, `resume()`, `voices()`.
- `ImagePreprocessor.prepare(uri, maxSidePx)` returns an `Attachment`; `discard(attachment)` deletes its file.
- `ModelRepository.attachMmproj(modelId, uri)` / `removeMmproj(modelId)`; `ModelInfo.mmprojPath`, `supportsImages`.
- `ChatTurn.imagePaths` is honoured only by engines whose `capabilities().supportsImages` is true.
- Native: `LlamaNative.loadMmproj/supportsVision/mediaMarker/setImages`; error codes NO_VISION=6, IMAGE_FAILED=7.
