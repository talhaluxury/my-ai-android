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
