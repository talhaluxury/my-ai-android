# Agent 5 handoff (memory and context)

**Honest status:** nothing Kotlin/Gradle was compiled or run here (no Kotlin compiler, Gradle, Android SDK or network
in the authoring sandbox). What *was* run: `scripts/test-memory-sql.py` (real SQLite: migration + every `@Query`
+ search/summary/clear/edit behaviour, 61 checks, all pass) and a Python re-implementation of the budgeting
algorithm used only as a design check. The Kotlin unit tests were written but have **not been executed**. The first CI run is the real test.

## Added files
- `core/domain/src/main/kotlin/com/myai/core/domain/`: `TokenEstimator.kt`, `TextRelevance.kt`, `SensitiveInfoDetector.kt`,
  `ExtractiveSummarizer.kt`, `MemoryUseCases.kt`
- Tests: `core/domain/src/test/kotlin/com/myai/core/domain/ContextPlanTest.kt`, `MemoryLogicTest.kt` (contains 5 test classes)
- `scripts/test-memory-sql.py`, `docs/MEMORY_SYSTEM.md`, `docs/AGENT5_HANDOFF.md`

## Modified files
- `core/model/.../Models.kt` (Conversation +summary/summarizedUpTo, MemoryFact +updatedAt, new MessageHit; defaults keep old code compiling)
- `core/database/.../{Entities,Daos,Mappers,AppDatabase}.kt` (v2, MIGRATION_1_2, new queries, `escapeLike`)
- `core/domain/.../{Repositories,PromptBuilder,ReplyGenerator}.kt` (interface additions, planner rewrite, digest persistence)
- `core/data/.../{ConversationRepositoryImpl,MemoryRepositoryImpl}.kt`
- `feature/chat/.../{ChatViewModel,ChatScreen}.kt` (save-to-memory, clear conversation, notice banner)
- `feature/conversations/.../{ConversationsViewModel,ConversationsScreen}.kt` (debounced search, excerpts)
- `feature/settings/.../{SettingsViewModel,SettingsScreen}.kt` (guarded add, edit note)
- `.github/workflows/ci.yml` (runs the SQL test), `docs/PRIVACY.md`

Unchanged: inference modules, online engine, voice, vision, datastore, all UI components in `core/ui`.

## Interface changes (additive)
`ConversationRepository`: `searchMessages`, `clearMessages`, `setSummary`. `MemoryRepository`: `update`, `count`, `hasSame`.
`PromptBuilder.plan()` returns `ContextPlan`; `build()` still works.

## Known issues / limits
1. Never compiled or run on a device. Expect small compile errors on first CI; likely spots: Room KSP on the new
   `MessageHitRow` query, the aliased imports of `userMessage` in `ChatViewModel`/`SettingsViewModel`, `@ColumnInfo` on constructor properties.
2. `schemas/2.json` is not committed (Room writes it on the first build; commit it then). The migration is plain `ADD COLUMN`
   and was checked on SQLite, but Room's own schema validation only happens on a device/emulator.
3. The digest is extractive (first words of each old message), so it can miss details. Recall is keyword based
   (no synonyms, weak for heavy Urdu inflection). An LLM-written digest would cost an extra model call per reply.
4. Token counts are estimates; thresholds (35/20/12/8 %) are untuned guesses.
5. Sensitive-info detection is heuristic. It refuses 13-digit numbers and any "password/pin/otp ... value" phrase, so it
   can reject harmless text; it can miss unusual secret formats. Phone numbers and e-mails are NOT blocked.
6. No KV-cache reuse (Agent 4 issue 3): the digest changes the system turn only when it changes, so a future cache keyed on a stable
   prefix will benefit, but nothing uses that yet.
7. No instrumented (on-device) tests for the DAOs or screens; `MessageDao` + `Flow` queries are covered only by the SQLite script.
8. "Clear conversation" is only in the chat screen menu, not the list menu. Memory is global (not per chat) by design.

## For Agent 6
- Fix CI first; run `gradle :core:domain:test` and read ContextPlanTest failures (they pin the budget behaviour).
- After the first successful build commit `core/database/schemas/com.myai.core.database.AppDatabase/2.json`, and add a
  `MigrationTestHelper` androidTest for 1 -> 2 (needs `1.json`; build v1 from tag before this change if available).
- On a real phone: long chat (50+ turns) with a 1024/2048 window; check no crash, the digest section in the prompt, reply latency.
- Consider: show "context nearly full / older messages condensed" in the chat UI (data is in `ContextPlan`), an FTS4 search table,
  export/import of memory notes, and an LLM-written digest behind a setting.
- Do not log message text; keep new repository methods `suspend`/`Flow`; update this file's interfaces list.
