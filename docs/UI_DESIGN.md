# MY AI - UI/UX design (Agent 2)

Status: **written, not compiled, not run on a device.** No Android SDK or Kotlin compiler was available
when this was produced. The first GitHub Actions build is the real test; expect a few small compile fixes.

## Design principles
- Minimal and calm: one indigo accent, warm-neutral light theme, near-black dark theme, lots of space.
- Mode is always visible: green = **On device** (offline), blue = **Your server** (online).
- No fake features: every control is wired to an existing ViewModel member. Nothing is mocked.
- Works for Urdu, Roman Urdu and English: `TextDirection.Content` on all message and input text,
  generous line heights, RTL-safe icons (`AutoMirrored`).
- Responsive: content is capped at 720dp; at >= 840dp the chat history is a permanent sidebar.

## Tokens (core/ui)
| File | Contents |
|---|---|
| `Color.kt` | `LightScheme`, `DarkScheme`, `MyAiExtras` (offline, online, warning, user bubble, code colours). Read extras with `MaterialTheme.myAi`. |
| `Type.kt` | `MyAiTypography` (system sans-serif), `CodeTextStyle`. |
| `Shape.kt` | `MyAiShapes`, `Spacing` (4dp scale, `contentMaxWidth`, `expandedBreakpoint`). |
| `Theme.kt` | `MyAiTheme(themeMode, content)` - same signature as before. |

## Reusable components (core/ui)
| Component | Use |
|---|---|
| `MyAiLogo` | Brand mark (vector, no asset). |
| `ModeSelector`, `ModeChip`, `AiMode` | Offline/online selector and read-only pill. |
| `ModelCard`, `Tag` | Selectable model row (chat picker and Models screen). |
| `ChatComposer`, `UserBubble`, `MessageAction`, `AttachmentChip` | Chat input and messages. |
| `EmptyState`, `LoadingState`, `ErrorState`, `InlineBanner`, `ProgressCard`, `TypingIndicator` | Loading, empty and error states. |
| `SectionHeader`, `SettingsGroup`, `SettingsDivider`, `SettingsSwitchRow`, `SettingsSliderRow`, `ChoicePills` | Settings building blocks. |

`Markdown.kt` only had its code-block colours changed to use the new tokens. `Dialogs.kt` is unchanged.

## Screens and where they live
| Screen | File | Notes |
|---|---|---|
| Splash | `app/.../SplashScreen.kt` | Timed (about 1.1 s). Does no loading. System splash colours in `res/values*/`. |
| Home + sidebar/history | `feature/conversations/.../ConversationsScreen.kt` | Drawer on phones, permanent sidebar >= 840dp. Search, grouped by Pinned/Today/Yesterday/Previous 7 days/Older, pin/rename/delete. |
| Chat | `feature/chat/.../ChatScreen.kt` | Model + mode pill opens a bottom sheet (offline/online selector + model list). |
| Model selection | `feature/models/.../ModelsScreen.kt` | Segmented On device / Your server, default-model card selection, import/download, progress, warnings. |
| Settings | `feature/settings/.../SettingsScreen.kt` | "AI mode" selector bound to `AppSettings.offlineOnly`. |
| Offline/online selector | `ModeSelector` | Chat sheet (filters by model source), Models screen (filter), Settings (real switch). |
| Loading/error states | `States.kt` | `TypingIndicator`, `ProgressCard`, `InlineBanner`, `ErrorState`, `LoadingState`, `EmptyState`. |

## Compatibility with the shared project
- **ViewModels, `core:domain`, `core:model`, `core:data`, inference modules: untouched.**
- Screen function names and parameters are unchanged. Only addition: `ModelsScreen(onBack, onOpenSettings = {}, vm)`; the default keeps old call sites compiling.
- `app/.../AppNavGraph.kt` was edited (splash start route, transitions, `onOpenSettings` for Models). This is the one file outside the UI modules that changed.
- No new Gradle dependencies; all module `build.gradle.kts` files are unchanged.
- `res/values/colors.xml` and `themes.xml` were edited, `values-night/colors.xml` and `values-v31/themes.xml` added.

## Manual test plan (UI)
1. **Splash**: cold start shows logo then tagline, then Home. No white flash in dark mode.
2. **Home**: with no model installed, the "Add a model to start" card shows and opens Models. Tapping the big "Message MY AI" bar creates a chat and opens it.
3. **Sidebar**: menu button and edge swipe open it; search filters by title and message text; pin, rename, delete work; groups are correct. Rotate a tablet/foldable (>= 840dp): sidebar becomes permanent.
4. **Chat**: send a message - typing dots, then streamed Markdown; Stop turns the send button into stop; copy, read aloud, regenerate work; an error shows the red banner with Retry on the last reply.
5. **Model/mode picker**: tap the pill under the chat title. Tabs filter On device / Your server; choosing a model switches the chat's model; "Manage models" opens Models.
6. **Models**: tab filter, import/download progress card, low-RAM warning, tap a card to set default, delete with confirmation.
7. **Settings**: AI mode toggle flips Offline-only (and shows/hides "Your own server"); theme pills change theme immediately; sliders and context pills persist after restart.
8. **Urdu/Roman Urdu**: type Urdu in the composer - text aligns right and is not clipped. Check a long Urdu reply.
9. **Accessibility**: TalkBack reads buttons ("Send", "Stop", "Voice input"); font scale 200% does not clip the composer or top bar.

## Known limitations (honest list)
- Not compiled. Material 3 calls were written for Compose BOM 2024.10.01 (Material3 1.3.x) and not verified by a build.
- No Urdu (Nastaliq) font is bundled; the system font is used. Quality depends on the device.
- Dynamic colour was removed on purpose (fixed brand palette). To restore it, change `MyAiTheme`.
- Image attachments appear as "Image N" chips, not thumbnails (no image-loading library in the project).
- Home shows no mode pill because `ConversationsUiState` has no offline flag; the mode is shown in Chat, Models and Settings.
- The conversation list has no "loading" state (the ViewModel does not expose one), so it can briefly show "No chats yet" on cold start.
- Message action buttons are 40dp, slightly under the 48dp touch-target guideline.
- Tablet/foldable layout and TalkBack behaviour have not been tested on a device.
- The architecture limits online mode to a server the user runs ("Your server"). The master prompt asks for free public inference options; that is a product decision outside the UI phase and is labelled per the architecture document.
