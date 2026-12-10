# Privacy

- Chats, memory facts, settings and models are stored in app-private storage on the device.
- Offline chat sends nothing anywhere. The app has no analytics, ads, accounts or cloud backup (`allowBackup=false`).
- The INTERNET permission is used only if the user downloads a model from a link or enables the optional
  self-hosted server. Offline-only mode is on by default.
- No API keys exist in the code. If the user's own server needs a token, it is encrypted with an
  Android Keystore key (AES-GCM) and stored on the device.
- Speech recognition and text-to-speech use Android's system services; their data handling follows the
  device vendor's policy (offline recognition is requested when available).

## Memory and conversation context (Agent 5)
- Everything below lives in the app-private Room database (`myai.db`) and works with no internet connection.
- **Nothing is saved to memory automatically.** A note is stored only when the user taps "Save to memory" on one of
  their own messages or adds/edits a note in Settings > Memory.
- Text that looks like a password, PIN, one-time code, access key, payment card, identity number (e.g. CNIC/SSN) or
  bank account number is refused even when typed by the user (`SensitiveInfoDetector`). This is a heuristic, so it
  can miss secrets in unusual formats and can occasionally refuse harmless text.
- "Use memory in chats" off = no memory note is sent to the model. Individual notes can also be switched off, edited
  or deleted; "Clear memory notes" removes them all.
- Older parts of a chat are condensed by a rule-based digest stored with that conversation. It never leaves the
  device and is deleted with the conversation (or by "Clear conversation").
- Each conversation's history, digest and recalled messages are separate: another chat's messages are never put into
  the prompt.
- No message text is written to logs.

## Voice and images (Agent 6)
- Microphone access is requested only when the mic button is tapped. Audio is handled by Android's speech service, not
  stored by the app. With "On-device recognition only" the app refuses to use a recogniser that is not on-device
  (Android 13+). On older Android the system may still send audio to its online service; this is outside the app's control.
- Text-to-speech uses Android's engine; text is not sent anywhere by the app.
- Attached images are copied (downscaled) into app-private storage, analysed only by the local model, never sent to
  online models, and deleted when the attachment is removed before sending.
