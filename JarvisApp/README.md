# Jarvis for Android

Voice assistant that controls your phone. Native Android (Kotlin + Jetpack Compose).

## Build
1. Open the `JarvisApp` folder in **Android Studio** (Koala or newer). It will generate the Gradle wrapper and sync.
2. Plug in a phone (Android 9+), enable USB debugging, press Run.

## First-run setup (in the app: Settings)
| Step | Why |
|---|---|
| Grant the permission prompts | mic, calls, contacts, SMS, notifications |
| Paste an **Anthropic API key** | online brain (conversation + smart actions) |
| Paste an **ElevenLabs API key + voice ID** | natural voice; falls back to Android TTS if blank/offline |
| **Enable accessibility control** → turn on "Jarvis" | Home/Back/Recents/screenshot/lock and real force-stop of apps |
| **Allow display over other apps** | Android 10+ blocks background apps from opening other apps without it |
| **Start always-on** | wake word "Jarvis" + incoming-call announcements |

## What it can do
- Open apps ("open WhatsApp"), close them ("close Chrome")
- Answer / reject / end calls, announce who is calling, place calls by contact name or number
- Send SMS, set timers/alarms, flashlight, volume, battery, time/date
- Home / back / recents / notifications / screenshot / lock screen
- Web search, YouTube play, navigation, Wi-Fi/Bluetooth panels
- "Remember that ..." long-term notes, fed into the brain
- Anything else: asks the LLM, which can trigger any of the above as actions

## Brain & offline/online
1. `OfflineRouter` – instant rule-based commands, no network needed.
2. Claude API – used when online and a key is set.
3. `LocalLlm` – optional on-device model. Copy a MediaPipe Gemma `.task` file to
   `Android/data/com.jarvis.assistant/files/model.task` (or set a path in Settings).
- Speech-to-text: Android recognizer; uses the on-device model when offline (download your language's offline speech pack in Google/Android settings).
- Voice out: ElevenLabs when online, Android TTS when offline.

## Honest limitations
- This project was written without being compiled or run. Expect to fix a few build errors or API-level quirks on first sync.
- Android does not let normal apps kill other apps. "Close" = kill background processes + driving the Force-stop screen via accessibility, which depends on your phone's English UI labels ("Force stop", "OK"). Edit `JarvisAccessibilityService` for other languages/OEM skins.
- Always-on wake word uses repeated speech-recognizer sessions: it can beep on some phones and uses battery. A real wake-word engine (e.g. Porcupine, openWakeWord) is the upgrade path.
- Many phones (Xiaomi, Oppo, Samsung…) kill background services; exempt Jarvis from battery optimisation.
- Answering/ending calls needs `ANSWER_PHONE_CALLS`; the caller number needs `READ_CALL_LOG`. The call announcement and listening may conflict with the ringtone audio.
- API keys are stored in plain SharedPreferences. For anything beyond personal use, move them to EncryptedSharedPreferences / Keystore.
- `QUERY_ALL_PACKAGES` and accessibility use will be rejected by Google Play review. This is for sideloading/personal use.
