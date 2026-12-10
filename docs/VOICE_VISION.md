# Voice and image understanding (Agent 6)

Everything here is optional. With no microphone permission, no TTS engine and no vision model the app behaves as before.

## Voice input (speech to text)
- Engine: Android's own `SpeechRecognizer` (no extra library, no model bundled).
- On Android 13+ with "On-device recognition only" ON (default) the app uses `createOnDeviceSpeechRecognizer`; if the
  device has no on-device recogniser the app says so instead of silently sending audio to a server.
  On Android 12 and older the app can only *request* offline recognition (`EXTRA_PREFER_OFFLINE`); the system may still
  use the network. Turn the switch off to allow the system's online recogniser.
- Languages (Settings > Voice input): Auto, English (en-US), Urdu (ur-PK), Roman Urdu. Offline language packs must be
  installed in the system speech settings; if one is missing, the system reports an error and the app shows it.
- **Roman Urdu is approximate.** Android has no Roman Urdu recogniser. The app uses the en-IN recogniser, which
  transcribes Urdu speech phonetically in Latin letters only as well as that engine guesses. Expect mistakes.
- States: starting, listening (with live partial text), processing, done/cancel, errors (no speech, no match, busy,
  network, permission, no recogniser). Denied permission shows an "Open settings" action when Android will no longer ask.
- "Send when done" switch: off = the text is put into the message box for editing.

## Voice output (text to speech)
- Engine: Android `TextToSpeech` (works offline when the voice is installed). Code blocks are not read aloud;
  markdown marks and links are removed. Long replies are spoken sentence by sentence.
- Controls on each reply: listen, pause/resume, stop. Android TTS has no real pause: "pause" stops and "resume"
  repeats the sentence that was interrupted.
- Settings > Voice output: read replies automatically, language (Auto/English/Urdu/Roman Urdu uses en-IN voice),
  voice picker (installed voices only), speed, pitch, sample, shortcut to install voices.
- If the device has no Urdu voice the app reports it; it never silently reads Urdu with a wrong voice.

## Image understanding
- Pipeline: photo picker -> preprocessing (EXIF rotation, max side 768 px, transparency flattened to white, JPEG q90,
  stored in app-private storage) -> prompt with one media marker per image -> llama.cpp `libmtmd` encodes the image
  with the model's **mmproj** file -> the text model answers. 100% on device.
- Needs a **vision GGUF model plus its matching mmproj file**. Add the model in Models, then use the "add image
  support" button on its card to attach the mmproj. The projector must come from the same model family; a wrong one
  is reported when the first image is sent (the projector is loaded lazily to save memory).
- Text-only models: the attach button explains why images are unavailable and what to do. A message with images is
  never sent to a model that cannot see; the app shows the reason instead of answering without looking.
- Online (self-hosted server) models never receive images in this version.
- Only the newest image-carrying message sends its pictures (max 4); older pictures stay visible in the chat but
  are not re-sent. Each image reserves about 576 tokens of the context budget (an estimate).
- Memory: the projector adds RAM use; the app refuses early with a message if free RAM is clearly too low.

## Build notes
- Vision is built by default (`-DMYAI_ENABLE_VISION=ON`, libmtmd, video OFF). Use `-DMYAI_ENABLE_VISION=OFF` to
  build without it; the app then says images are not supported in this build.
- llama.cpp is pinned to tag **b13120** in `scripts/setup-llama.sh`.
