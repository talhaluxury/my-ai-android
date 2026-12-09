# Interface contracts
The binding contracts are code:
- `core/inference-api/src/main/kotlin/com/myai/core/inference/InferenceApi.kt` (engines, requests, events, errors)
- `core/domain/src/main/kotlin/com/myai/core/domain/Repositories.kt` (repositories, voice, downloader, secret store)
- `core/model/src/main/kotlin/com/myai/core/model/Models.kt` (shared data classes)

Rules: only Flow, suspend functions and immutable data classes cross module boundaries; do not log
message content or secrets; change a contract only with a PR that updates these files.
