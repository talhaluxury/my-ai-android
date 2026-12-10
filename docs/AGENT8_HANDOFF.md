# Agent 8 handoff (release engineering)

Environment: JDK 21, g++, Python 3. No Gradle, no Android SDK/NDK, no network. So no Gradle build, Kotlin test or APK was produced.

## Actually run
- `scripts/test-native.sh` (stubbed llama.cpp, ASan/UBSan): ALL NATIVE HOST TESTS and ALL VISION HOST TESTS passed.
- `scripts/test-memory-sql.py`: ALL PASSED.
- Static checks: all 4 workflow YAML files parse; `bash -n` on setup-llama.sh; every `com.myai` import resolves to a module the importing module depends on.

## Changed
- `.github/workflows/build-apk.yml`: strict llama pin on tags, `--stacktrace`, APK summary (size, SHA-256, ABIs), `if-no-files-found: error`, release APK artifact, warning when signing secrets are missing, 90 min timeout.
- Added `.github/workflows/generate-wrapper.yml`.
- `scripts/setup-llama.sh`: warning annotation on fallback; `LLAMA_CPP_STRICT=1` fails instead of falling back.
- `.gitignore`: apk/aab/log, env/keystore.properties/google-services.json, *.gguf.
- `README.md`: GitHub upload steps, current status, stale default-branch text removed.
- Added `docs/BUILD.md`, `INSTALLATION.md`, `RELEASE.md`, `KNOWN_ISSUES.md`, `AGENT8_HANDOFF.md`.
- No source code was changed.

## Next
1. Push, run Build APK, fix the first compile errors from `MyAI-build-reports`.
2. Run native-smoke with a real model; then the phone checklist in TESTING.md.
3. Generate and commit the Gradle wrapper.
