# Installing MY AI

## Requirements

- Android 8.0 (API 26) or newer, **ARM64 (arm64-v8a)** phone. x86 emulators are not supported by the APK.
- 6 GB RAM or more is the minimum supported; small models (about 1 to 3 B parameters, Q4) fit best.

## Install the APK

1. Get `app-debug.apk` from the `MyAI-debug-apk` artifact (see docs/BUILD.md) and unzip it.
2. Copy it to the phone and open it. Allow "Install unknown apps" for your file manager or browser when asked.
3. Or with a USB cable and `adb`: `adb install -r app-debug.apk`.

A debug APK is signed with a debug key. Releases signed with your own key are described in docs/RELEASE.md.
Updating from a build signed with a different key requires uninstalling first.

## Add a model (the app ships none)

MY AI does not bundle or download any model on its own. Without one, the chat screen shows **"No model installed"**.

1. Choose a GGUF instruct model whose licence you accept (for example a small Q4 model). Do not use models you have no right to use.
2. **Models > Import .gguf file** (or **Download from link** with a direct `https://` link; `http://` is refused).
3. Make it the default, open a chat, and send a message. Turn on airplane mode to confirm it works offline.

Image understanding additionally needs a vision GGUF **and** its matching `mmproj` file.

## Permissions

- `INTERNET`: only for optional model downloads and the optional self-hosted server.
- `RECORD_AUDIO`: only for voice input, requested when you tap the microphone.
