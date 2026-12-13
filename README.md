# Momo AI — Android AI Phone Assistant & Interactive Cat Companion

Native Android (Kotlin + Jetpack Compose, Material 3, minSdk 26, targetSdk 35) port of the Dexter local-first AI assistant and interactive Desktop Cat companion.

## Architecture
- `assets/`: `AssetCatalog` + cat animations (`assets/cat/animations/`) and sound effects (`assets/cat/sounds/`).
- `data/`: Room SQLite database (`MomoDatabase`: `kv_store`, `jarvis_messages`, `notes`, `reminders`, `routines`) and `SettingsRepository`.
- `brain/`: `MomoBrain` multi-provider tool-calling client (Groq with dynamic `/v1/models` fallback, OpenAI, Gemini, Ollama/custom OpenAI-compatible server) + zero-API-key `LocalIntentRouter`.
- `actions/`: `AndroidActionExecutor` (12 native Android tools: app launching, WhatsApp, Dial/SMS, Alarm/Timer, Volume/Flashlight/Brightness/Settings panels, Media playback, Web/YouTube search, Notes, Reminders via `AlarmManager` + `WorkManager`, Routines, Cat control, and `MomoAccessibilityService` screen assist).
- `overlay/`: `MomoOverlayService` (`SYSTEM_ALERT_WINDOW`) + `CatPhysicsEngine` (drag/fling ballistics, gravity, edge bouncing, shake-to-annoy temper tracker, screen edge perching, and `AudioManager` media-groove dancing) + `CatSoundPlayer`.
- `voice/`: `VoicePipelineManager` (`SpeechRecognizer` `en-IN`/`hi-IN` + optional Groq Whisper audio upload + `TextToSpeech`), `MomoTileService` Quick Settings tile, and `MomoWidgetProvider` home widget.
- `ui/`: 4-tab Jetpack Compose dark-mode studio (`Momo Chat`, `Routines & Reminders`, `Overlay & Cat`, `Settings & Permissions`).

## Build
```bash
./gradlew assembleDebug
```
