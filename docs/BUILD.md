# Building MY AI

> Status: **no Gradle build of this project has been run yet** (Agents 2 to 8 had no Android SDK or network).
> The first GitHub Actions run is the first real compile. Expect to fix compile errors; the failure
> artifact `MyAI-build-reports` holds the reports.

## Toolchain (pinned in the repository)

| Item | Version | Where |
|---|---|---|
| JDK | 17 (Temurin) | workflows |
| Gradle | 8.10.2 | workflows (`gradle/actions/setup-gradle`) |
| Android Gradle Plugin | 8.7.3 | `gradle/libs.versions.toml` |
| Kotlin / KSP | 2.0.21 / 2.0.21-1.0.28 | `gradle/libs.versions.toml` |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 | `app/build.gradle.kts`, root `build.gradle.kts` |
| NDK | 27.2.12479018 | `inference/llama/build.gradle.kts`, `scripts/setup-sdk.sh` |
| CMake | 3.22.1 | same |
| llama.cpp | tag `b13120` | `scripts/setup-llama.sh` |
| ABI | `arm64-v8a` only | `abiFilters` |

Application ID `com.myai.app`, `versionCode 1`, `versionName 0.1.0` (`app/build.gradle.kts`).

## Build with GitHub Actions (recommended)

1. Push the repository (see README, "Upload to GitHub").
2. **Actions > Build APK > Run workflow** (it also runs on every push to `main`).
3. Open the finished run: download the artifact **`MyAI-debug-apk`** (a zip containing `app-debug.apk`).
   The job summary shows the APK size, SHA-256 and the ABIs inside.
4. If the run fails, download **`MyAI-build-reports`** and read the first error (Kotlin, KSP or CMake).

Other workflows:

- **CI**: host native tests, SQLite memory tests, unit tests, debug build. Runs on pull requests and `main`.
- **Native smoke test** (manual): builds real llama.cpp on the runner and runs the engine core against a GGUF you link.
  This is the check that the JNI-free core matches the real llama.cpp API.
- **Generate Gradle wrapper** (manual): produces `gradlew` and the wrapper JAR as an artifact; commit them once.

## Build locally

```bash
./scripts/setup-llama.sh                        # clones llama.cpp (needs git + network)
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
# SDK pieces: platforms;android-35, build-tools;35.0.0, ndk;27.2.12479018, cmake;3.22.1
gradle :app:assembleDebug                       # or ./gradlew after committing the wrapper
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.
Tests: `gradle testDebugUnitTest :core:domain:test`, `./scripts/test-native.sh`, `python3 scripts/test-memory-sql.py`.

## llama.cpp version

`scripts/setup-llama.sh` clones the pinned tag. If the tag cannot be fetched it falls back to the default branch
and prints a GitHub warning annotation (the build is then **not reproducible** and the JNI code may not match the API).
Tag builds (`v*`) set `LLAMA_CPP_STRICT=1`, so they fail instead of falling back.
If a newer llama.cpp breaks the build, go back to the pinned tag or build with `-DMYAI_ENABLE_VISION=OFF`.
