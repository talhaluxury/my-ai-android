# Releasing MY AI

## Signing (secrets are never stored in the repository)

Create a keystore once and keep it safe (losing it means you cannot update installed apps):

```bash
keytool -genkeypair -v -keystore myai-release.keystore -alias myai -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 myai-release.keystore    # copy the output into the KEYSTORE_BASE64 secret
```

In GitHub: **Settings > Secrets and variables > Actions**, add `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Never commit `*.keystore` or `*.jks` (they are in `.gitignore`).

## Cut a release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Make sure **Build APK** and **CI** are green on `main` and the phone checklist in docs/TESTING.md has passed.
3. `git tag v0.1.0 && git push origin v0.1.0`.
4. The workflow builds the debug APK, then (only if all secrets exist) the signed release APK, uploads it as
   `MyAI-release-apk` and attaches it to a GitHub Release. Without secrets it prints a warning and builds no release.

Release builds use R8 (`isMinifyEnabled`, `isShrinkResources`). This has not been run yet; if it fails or crashes at runtime,
check `app/proguard-rules.pro` first (JNI classes are kept).

## Release checklist

- [ ] CI green (native host tests, SQL tests, Kotlin unit tests, debug build)
- [ ] llama.cpp tag in `scripts/setup-llama.sh` builds, and `native-smoke` passed with a real model
- [ ] Debug APK installed on an ARM64 phone; TESTING.md items 1 to 23 recorded with the device name
- [ ] Airplane-mode chat works with an imported model
- [ ] Release APK built and **installed and started** (R8 can break things debug does not)
- [ ] Version bumped, tag pushed, notes list known issues (docs/KNOWN_ISSUES.md)
- [ ] No keystore, key or model file in the repository (`git ls-files | grep -Ei 'keystore|jks|gguf'` is empty)
