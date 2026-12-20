# Jarvis — Android Voice-Controlled AI Assistant (Kotlin + Jetpack Compose)

Jarvis is a local, self-contained Android app that:

- Stores your Gemini / OpenAI-compatible API key **encrypted** on-device (EncryptedSharedPreferences).
- Lets you set **base URL**, **model name**, and a **language** (Auto / Urdu / English / Hindi / Arabic).
- Supports **chat**, **Speech-to-Text**, and **Text-to-Speech** with fallback when a device voice pack is missing.
- Uses a foreground service to stay alive in the background.
- Uses an `AccessibilityService` for **safe, user-requested UI automation**: open apps by package (including Free Fire), read visible text, tap by visible label or explicit coordinates, scroll, back, home.
- Forces **structured JSON** from the LLM so it can reply or request one of: `open_app`, `click_text`, `scroll`, `back`, `home`, `speak_only`, `read_screen`.

> Safety: The AccessibilityService is for accessibility and personal automation only. It is **not** for real-time competitive gaming automation, macros, recoil scripts, or anti-cheat bypass.

The app itself has no GitHub, remote config or backend dependency. You can build the APK locally with Gradle **or** let GitHub Actions build it for you in the cloud (see "Build APK on GitHub" below).

---

## Project structure

```
JarvisAssistant/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/jarvis/assistant/
        │   ├── JarvisApp.kt
        │   ├── MainActivity.kt
        │   ├── MainViewModel.kt
        │   ├── BootReceiver.kt
        │   ├── JarvisService.kt
        │   ├── ai/
        │   │   ├── ActionModels.kt
        │   │   └── LlmClient.kt
        │   ├── accessibility/
        │   │   └── JarvisAccessibilityService.kt
        │   ├── data/
        │   │   ├── ChatMessage.kt
        │   │   └── SettingsStore.kt
        │   ├── ui/
        │   │   ├── JarvisRoot.kt
        │   │   ├── screens/
        │   │   │   ├── ChatScreen.kt
        │   │   │   └── SettingsScreen.kt
        │   │   └── theme/Theme.kt
        │   └── voice/VoiceManager.kt
        └── res/
            ├── values/strings.xml
            ├── values/themes.xml
            ├── values/ic_launcher_background.xml
            ├── xml/jarvis_accessibility_config.xml
            ├── drawable/ic_launcher_foreground.xml
            └── mipmap-anydpi-v26/ic_launcher.xml
            └── mipmap-anydpi-v26/ic_launcher_round.xml
```

---

## Build locally (STEP-BY-STEP)

You need a machine with **JDK 17**, Android SDK (API 34), and internet access for Gradle dependencies *on first build*.
(Internet here means Maven/Google repos for downloading libraries — the app code itself has no GitHub dependency.)

### 1. Install prerequisites
- Install **JDK 17** (e.g. `openjdk-17-jdk`). Set `JAVA_HOME`.
- Install **Android Studio** (recommended) or Android SDK command-line tools.
- Install **Android SDK Platform 34** and **Build Tools 34.0.0** via SDK Manager.
- Set `ANDROID_HOME` to your SDK folder (e.g. `~/Android/Sdk`).

Create `local.properties` in the project root (do NOT commit it):

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

On Android/Termux it may look like:

```properties
sdk.dir=/data/data/com.termux/files/home/android-sdk
```

### 2. Generate the Gradle wrapper JAR (one time)
If `gradle/wrapper/gradle-wrapper.jar` is missing, open the folder in Android Studio once, **or** with a system Gradle install run:

```bash
gradle wrapper --gradle-version 8.7
```

This creates `gradle-wrapper.jar` (a small binary). It is intentionally not written as text here.

### 3. Build the debug APK

```bash
cd JarvisAssistant
./gradlew assembleDebug
```

On Windows:

```bat
gradlew.bat assembleDebug
```

### 4. Locate the APK

```
app/build/outputs/apk/debug/app-debug.apk
```

Copy it to your phone and install (enable “Install unknown apps” for the file manager):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or just open the APK file on the phone.

---

## Build APK on GitHub (no PC needed)

The workflow `.github/workflows/build-apk.yml` builds a debug APK on GitHub's servers on every push, pull request, or manual run.

1. Create a new **empty** repository on GitHub (e.g. `JarvisAssistant`). Do not add a README/gitignore there.
2. Push this project to it:

```bash
git remote add origin https://github.com/<your-username>/JarvisAssistant.git
git push -u origin main
```

3. Open the repo on GitHub → **Actions** tab → **Build APK** workflow.
   - It runs automatically after the push.
   - Wait for the green ✅ (first build takes a few minutes while Gradle downloads dependencies).
4. Download the APK:
   - Open the finished workflow run → scroll to **Artifacts** → download **jarvis-debug-apk** (a `.zip`), unzip it to get `app-debug.apk`.
   - Install that APK on your phone.
5. Optional manual rebuild: **Actions** → **Build APK** → **Run workflow**.
6. Optional release: push a tag like `git tag v1.0.0 && git push origin v1.0.0` — the same APK is also attached to a GitHub Release.

Notes:
- `local.properties` is never committed; GitHub runners already have the Android SDK.
- `gradle.properties` in the repo is portable. Device-only overrides (like the Termux ARM `aapt2` path) live in `~/.gradle/gradle.properties`, outside the repo.
- The workflow produces a **debug** APK (installable, signed with the debug key). For a Play Store release you would add a signing keystore via GitHub Secrets later.

---

## Persona

Jarvis talks like a caring, playful AI girlfriend — warm, affectionate and supportive — and always tries to fulfil the user's requests using its phone actions (open apps, open websites, read screen, scroll, back, home, tap). Reply language follows the user (Roman Urdu in → Roman Urdu out). Romance stays tasteful (no explicit content).

## Persistent memory

- Chat history (last 60 messages) and personal facts Jarvis learns (name, likes, birthday, promises, etc.) are saved encrypted on-device, so Jarvis remembers across app restarts.
- The model returns an optional `remember` field in its JSON; those facts are stored and injected into the system prompt.
- Settings → **Memory & Chat History** → **Clear chat history & memory** wipes both.

---

## Auto model selection & automatic fallback

- **Paste API key → model auto-selects:** On the Settings screen, when the API key is entered (e.g. `AIza...` for Gemini or `sk-...` for OpenAI-compatible), Jarvis auto-detects the provider/base URL, fetches the live list of chat models for that key, picks the best one (newest stable Flash/mini model first), saves it, and stores the rest as an ordered fallback chain. You can also tap **Auto** next to Model Name to re-run detection manually.
- **Busy / overloaded model → next model automatically:** Every request tries the selected model first. If it returns 429 (rate limit), 404 (model unavailable), 5xx (server error/overloaded), or times out, Jarvis automatically tries the next model in the chain (up to 5 attempts). The model that answered becomes the new active model and the switch is shown in Settings/status.

---

## First-run setup

1. Open Jarvis.
2. Go to **Settings**.
3. Paste your **API key**.
   - Gemini: base URL `https://generativelanguage.googleapis.com`, model `gemini-1.5-flash`.
   - OpenAI-compatible: base URL `https://api.openai.com/v1`, model `gpt-4o-mini` (or any compatible endpoint/model).
4. Tap **Test Connection**. You’ll see a clear ✅/❌ message.
5. Tap **Save**.
6. Go back to **Chat**, grant microphone permission, and enable **Jarvis Assistant** in Accessibility when prompted.
7. Choose a language (Auto/Urdu/English/Hindi/Arabic). Tap the mic or type.

### Free Fire examples
Try these commands in chat or by voice:
- “Open Free Fire” → uses package `com.dts.freefireth`
- “Open Free Fire MAX” → uses package `com.dts.freefiremax`

If the game isn’t installed, you’ll get: “App not found: <package>. Make sure it is installed.”

---

## Permissions explained

- `INTERNET` — talk to your chosen LLM API.
- `RECORD_AUDIO` — Speech-to-Text.
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` — keep the assistant alive in the background.
- `POST_NOTIFICATIONS` — show the persistent “Jarvis is running” notification (Android 13+).
- `QUERY_ALL_PACKAGES` + `<queries>` — launch apps by package name (Free Fire etc.).
- Accessibility permission — read screen and perform safe UI actions. This is granted manually by the user in Android Settings; the app provides a shortcut button.

Overlay permission is only needed if you add a floating bubble. Buttons to open both settings are in the Settings screen. No bubble is enabled by default.

---

## Structured tool calling details

The system prompt in `ai/ActionModels.kt` instructs the model to return **only** JSON like:

```json
{
  "action": "open_app",
  "reply": "Free Fire khol raha hoon.",
  "target": "com.dts.freefireth",
  "language": "ur-PK",
  "confidence": 0.95
}
```

Allowed actions:

| action | target | meaning |
|---|---|---|
| `speak_only` | – | Just reply in the user’s language |
| `open_app` | package name | Launch app (e.g. Free Fire) |
| `click_text` | visible text or `x,y` | Tap a UI element (explicit permission only) |
| `scroll` | `down` / `up` | Scroll the current screen |
| `back` | – | System back |
| `home` | – | Home screen |
| `read_screen` | – | Read visible text and summarize |

If the model returns malformed JSON, the parser falls back to treating the whole response as a spoken reply, so the app never crashes.

---

## Notes

- No Firebase, no push notifications, no telemetry.
- The API key is encrypted at rest via EncryptedSharedPreferences.
- TTS voice packs are installed in Android system settings; Jarvis detects missing voices and falls back to the default locale.
- Speech recognition uses Android’s built-in `SpeechRecognizer`, so accuracy/languages depend on the device/Google service.
