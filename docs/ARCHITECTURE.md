# MY AI architecture (summary of Architecture Document v1.1)

The full document is the shared "MY AI — Architecture Document v1.1" doc. This file records how the
code follows it.

## Principles (v1.1)
- Offline llama.cpp + GGUF is the primary, fully functional engine. No API key, account or AI company service.
- Online mode is optional, off by default (`offline_only = true`) and talks only to a server the user runs.
- Minimum device: ARM64, 6 GB RAM.
- No silent fallback from offline to online.

## Modules
`app` > `feature:*` > `core:domain` (interfaces, use cases) < `core:data` (implementations) >
`core:database`, `core:datastore`. Engines: `inference:llama`, `inference:online`, both implementing
`core:inference-api.InferenceEngine` and bound into a Hilt map keyed by `EngineKeys`.
Feature modules do not depend on each other; `app` wires navigation.

## Data flow
`ChatViewModel` > `SendMessageUseCase` > saves user message > `ReplyGenerator` builds the prompt
(`PromptBuilder`), creates a STREAMING assistant message, collects `InferenceEngine.generate()`, and
writes tokens to Room in batches. The UI observes Room. Cancelling marks the reply INTERRUPTED.

## Differences from v1.0/v1.1 text (deliberate, documented)
| Architecture item | Skeleton |
|---|---|
| `CancelGenerationUseCase` | Cancelling the collecting job does it (ViewModel `stopGeneration`) |
| FTS table for search | `LIKE` search in `ConversationDao.search` |
| WorkManager + foreground service downloads | Download runs in the ViewModel scope, resumable |
| Markdown library | Small built-in renderer in `core:ui` |
| llama.cpp git submodule | `scripts/setup-llama.sh` clone of a pinned tag |
| `ModelRepository.get`, `ConversationRepository.observe/get/setModel`, `MessageRepository.getAll`, `ProviderRepository` | Additive interface members needed by the implementation |

## Interfaces
All contracts are in `core/domain/.../Repositories.kt` and `core/inference-api/.../InferenceApi.kt`.

## Offline engine internals (Agent 4)
`inference:llama` is split into `LlamaEngine` (Kotlin policy) > `LlamaNative` (interface) > JNI > `engine_core.cpp` (JNI-free core). Contracts in `core:*` are unchanged. Details: `docs/OFFLINE_ENGINE.md`.
