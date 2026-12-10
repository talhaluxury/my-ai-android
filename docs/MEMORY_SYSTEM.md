# Memory and context system (Agent 5)

## What is sent to the model on every reply
`ReplyGenerator` -> `PromptBuilder.plan(...)` builds, inside the model's context budget:

```
system turn =  system prompt                      (<= 35 % of budget, cut in the middle if larger)
             + personal memory notes              (<= 20 %, only enabled notes, relevant ones first if too many; max 20)
             + digest of older messages           (<= 12 %, only when older messages had to be left out)
             + up to 3 relevant older messages    (<=  8 %, keyword match against the newest question)
recent turns = newest user message (always, cut in the middle if it alone is too big)
             + as many older messages as still fit (newest first, limited by "history message limit")
```
`budget = min(user context window, model max context) - max reply tokens - 64`, never below 256. Token counts are
conservative estimates (`TokenEstimator`; Urdu script counted ~1 token/char). The estimate is a safety margin, not
the real tokenizer, so the engine's own overflow handling (Agent 4) remains the final guard.

## Pieces
| Piece | File | Notes |
|---|---|---|
| Budgeted planner | `core/domain/.../PromptBuilder.kt` (`plan`, `ContextPlan`) | pure function, no I/O; `build()` kept for old callers |
| Digest of old messages | `ExtractiveSummarizer.kt` | **rule-based, not written by the LLM**: one short line per old message, oldest lines dropped when over budget |
| Relevance | `TextRelevance.kt` | keyword overlap (English / Roman Urdu / Urdu); no embeddings, no extra RAM |
| Token maths | `TokenEstimator.kt` | estimate, middle-truncate (surrogate-safe), one-line excerpts |
| Secret guard | `SensitiveInfoDetector.kt` | heuristic; used by the memory use cases |
| Memory use cases | `MemoryUseCases.kt` | `SaveMemoryUseCase`, `UpdateMemoryUseCase`, `ClearConversationUseCase` |
| Persistence | `core/database`, `core/data` | Room v2; see below |

## Flow of a reply
1. History of this conversation only is read (`messages.getAll(conversationId)`).
2. `plan()` picks the window. If older messages do not fit, their digest is merged into `conversations.summary`
   (incrementally: only messages newer than `summarizedUpTo` are added) and `ReplyGenerator` stores it.
3. If a stored digest overlaps the window (e.g. after regenerate) it is discarded and rebuilt.
4. The engine gets `GenerationParams.contextWindow = plan.windowTokens` (the smaller of setting and model limit).
Failures reading memory or storing the digest are swallowed (the reply still happens); nothing here can crash a reply.

## Database v2 (migration 1 -> 2, no data loss, no destructive fallback)
- `conversations.summary TEXT` (null), `conversations.summarizedUpTo INTEGER NOT NULL DEFAULT 0`
- `memory_facts.updatedAt INTEGER NOT NULL DEFAULT 0` (0 = never edited; UI falls back to `createdAt`)
- New queries: `searchMessages` (excerpt cut in SQL), `setSummary`, `MessageDao.clear`, `MemoryFactDao.updateContent/count/countSame`.
- Existing search now escapes `%`, `_`, `\` (they used to act as wildcards).
- Search is `LIKE '%q%'` (no index can serve it). The UI debounces typing by 250 ms and limits excerpts to 30 hits.
  Fine for thousands of messages; an FTS table would be the next step for very large histories.

## Features
- **Chat memory**: Room persistence (survives restarts), one history + digest per conversation.
- **Personal memory**: Settings > Memory (add / edit / switch off / delete / clear all, master switch); "Save to memory"
  button under each of the user's own messages in a chat (hidden when memory is off).
- **Conversations**: search by title and message text with excerpts; rename / pin / delete (existing); new
  "Clear conversation" in the chat's top-right menu (stops a running reply first, keeps the chat, resets its digest).
