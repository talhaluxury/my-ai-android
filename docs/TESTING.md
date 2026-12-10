# Testing

Mark a feature "working" only after its steps pass on a real ARM64 phone. Record the device name here.

## Automated
`gradle testDebugUnitTest :core:domain:test` runs `PromptBuilderTest`, `LanguageDetectorTest`, `ServerUrlPolicyTest`, `CommonUtilsTest`.

## Manual checklist
1. **Install**: install `app-debug.apk`; app opens to an empty chat list with an "Add a model" card.
2. **Import model**: Models > Import .gguf, choose a small instruct GGUF. A non-GGUF file must be rejected. The model appears and is Default.
3. **Chat offline** (airplane mode): new chat, send "Hello". Tokens stream; tokens/s appears after the reply.
4. **Stop**: send a long request, tap Stop. Reply shows "Stopped"; sending again works.
5. **Regenerate**: tap the refresh icon on the last reply; it is replaced.
6. **Chats**: rename, pin, delete, search by title and by message text; restart the app and check history persists.
7. **Memory**: Settings > add "I prefer Roman Urdu"; new chat; the model should take it into account. Switch memory off and check it no longer does.
8. **Languages**: send Urdu script and Roman Urdu text; bubbles align correctly; quality depends on the model.
9. **Voice input**: mic button asks permission; speech appears in the input box. **Voice output**: speaker icon reads a reply (needs a voice for the language).
10. **Download**: Models > Download from link with a direct https .gguf link; pause and resume; try an http link (must be refused).
11. **Online (optional)**: Settings > turn off Offline-only; run `llama-server` on a PC on the same Wi-Fi; add `http://<pc-ip>:8080` and its model name; chat. A public `http://` address must be refused.
12. **Privacy**: Delete all chats, Clear memory; confirm they are gone.
13. **Low RAM**: on a device under 5 GB the Models screen shows a warning.

14. **Interrupted-reply recovery**: start a long reply, then force-stop the app from system settings; reopen. The cut-off reply must show as stopped (not an endless spinner) and sending again must work.
15. **Crash report**: only on a debug build with a deliberate crash; after relaunch a dialog offers the report (class names and frames, no chat text). Copy and Dismiss both work; Dismiss removes the file.

## Offline engine (Agent 4) — checks
Automated: `./scripts/test-native.sh` (native core against a stub, g++ only) and `gradle :inference:llama:testDebugUnitTest`
(Kotlin engine with a fake native layer; runs in CI). Real-engine: *Native smoke test* workflow (needs a `model_url`).
None of these has been run against real llama.cpp yet. On a real ARM64 phone, record the device name and check:

16. **Stop during prompt processing**: in a long chat, send a message and tap Stop within the first second (before any token).
    The reply must stop within about a second, show "Stopped", and the next message must work.
17. **Stop mid-reply** repeatedly (5 times): no crash, no growing memory, next reply works.
18. **Switch models**: two imported models; chat A then change the chat's model to B and send. B answers; no crash.
    Switch while a reply is streaming: the reply ends with a short message, the app stays responsive.
19. **Too-big model**: import a model larger than about 75% of RAM. Sending shows a clear "too large / not enough memory"
    message instead of the app closing.
20. **Context too small/large**: set context size to the maximum on a 6 GB phone with a 3B model; either it works or you get
    the memory message, never a silent crash. A very long chat gives the "chat too long" message.
21. **Background**: load a model, send the app to the background for a few minutes under memory pressure, return and send a
    message: it reloads automatically (first reply is slower).
22. **Urdu / emoji output**: ask for Urdu script and an emoji; no replacement characters appear at token boundaries.
23. **Airplane mode** end to end with an installed model (no network calls are made by the offline engine).

## Known gaps
Image understanding is not implemented in the engine; voice depends on device language packs.


## Memory and context (Agent 5)
- `python3 scripts/test-memory-sql.py` — real SQLite: v1->v2 migration, every Room `@Query`, search/summary/clear/edit. Needs only Python 3. Runs in CI.
- `gradle :core:domain:test` — `ContextPlanTest` (budget, digest, recall, truncation, per-conversation isolation) and
  `MemoryLogicTest` (secret detector, relevance, token maths, digest, memory use cases). Written, **not yet run**.
- Manual on device: save a note from a chat message; try saving "my password is abc123" (must be refused); edit and
  delete a note; switch memory off and confirm the model no longer knows the note; chat 50+ turns and ask about an early fact;
  search for a word from an old message; Clear conversation mid-reply; kill and reopen the app.

## Voice and vision (Agent 6)
Automated (run on a host, no phone): `scripts/test-native.sh` (includes the image path against stubbed libmtmd),
`:core:domain:test`, `:inference:llama:testDebugUnitTest`.
Manual checklist (needs a device; none of this has been run yet):
1. Mic button -> permission prompt. Deny twice -> banner offers "Open settings". Allow -> "Listening", speak, text appears.
2. Flight mode + On-device only ON: recognition works if an offline pack is installed, otherwise a clear error.
3. Settings: switch language to Urdu / Roman Urdu; check results. Auto-send OFF keeps text in the box.
4. Tap the speaker on a reply: audio plays; pause/resume repeats the sentence; stop stops. Code blocks not read.
5. Settings > Voice output: change voice/speed/pitch, play sample. Pick a language with no voice -> error shown.
6. Text-only model: tap attach -> explanation. Vision model + mmproj: attach, ask, answer refers to the picture.
7. Wrong mmproj -> clear error on first image send; text chat still works afterwards.
8. Rotate phone/EXIF-rotated photo, PNG with transparency, very large photo: all attach quickly.

## Agent 7: QA status and ARM64 phone test

Run here: `scripts/test-native.sh` (stubbed llama.cpp, ASan/UBSan) and `scripts/test-memory-sql.py`: passed.
NOT run: Gradle build, any Kotlin unit test (including the new ones), emulator or device tests. No Android SDK/network.

### On the phone (arm64-v8a, Android 8+; 6 GB RAM or more advised)
1. GitHub > Actions > Build APK > Run workflow. Download `MyAI-debug-apk`, unzip, install.
2. Import a small GGUF (about 1B parameters, Q4). Turn on airplane mode and chat.
3. Press Stop while the model loads and mid-reply; send again. Repeat 5 times and watch for growing memory.
4. Swipe the app away mid-reply; reopen. The reply must show as stopped.
5. Check history, rename, delete, and a saved memory fact after a reboot.
6. Deny the microphone once, then permanently; check both messages.
7. Attach an image with a text-only model: it must be refused.
8. Try a model larger than free RAM: expect an error, not a crash.
9. Online: `http://192.168.x.x:8080` works with offline-only off; `http://example.com` is refused.

## Known limitations (Agent 7)
- Never compiled with Gradle; Compose screens may have compile errors.
- Regenerate deletes the old answer before knowing a new one can be produced.
- Cleartext traffic is enabled in the manifest for LAN servers; only the app's URL check restricts it.
- Chats, memory and attachments are not encrypted by the app (Android sandbox and device encryption only).
- Redirecting servers are refused: enter the final server address.
- No ViewModel, Room or Compose instrumentation tests. Model import has no storage pre-check.
- No automated test covers the redirect, downloader or ViewModel fixes.
