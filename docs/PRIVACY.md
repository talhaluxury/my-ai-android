# Privacy

- Chats, memory facts, settings and models are stored in app-private storage on the device.
- Offline chat sends nothing anywhere. The app has no analytics, ads, accounts or cloud backup (`allowBackup=false`).
- The INTERNET permission is used only if the user downloads a model from a link or enables the optional
  self-hosted server. Offline-only mode is on by default.
- No API keys exist in the code. If the user's own server needs a token, it is encrypted with an
  Android Keystore key (AES-GCM) and stored on the device.
- Speech recognition and text-to-speech use Android's system services; their data handling follows the
  device vendor's policy (offline recognition is requested when available).
