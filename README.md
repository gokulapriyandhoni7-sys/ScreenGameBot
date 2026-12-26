# ScreenAgent — Android Vision & Touch Game Automation

**ScreenAgent** is a Kotlin + Jetpack Compose Android application that watches the device screen via `MediaProjection` and executes automated taps, holds, and swipes via `AccessibilityService` (`dispatchGesture`), controlled by a draggable floating HUD and a pass-through debug overlay.

## Supported Modes (Single-Player & Offline Games)

1. **Subway Surfers (`SubwaySurfersAgent`)**
   - 3-lane perspective-aligned CV obstacle detector splitting each lane into Upper (tall train / overhead barrier) and Lower (low hurdle) bands.
   - Automatically dodges Left/Right, Jumps (Swipe Up), Rolls (Swipe Down), and optionally restarts from the Play button.
2. **Temple Run (`TempleRunAgent`)**
   - Detects 90-degree Left/Right turns (forward horizon barrier + open stone wing), Jump obstacles/gaps, and Slide traps.
   - *Platform limitation:* Android `AccessibilityService` cannot inject accelerometer/gyroscope tilt on unrooted phones, so minor lateral tilt shifting remains manual.
3. **Traffic Rider (`TrafficRiderAgent`)**
   - 5-sector highway threat detector with tail-light & edge scoring, multi-touch Brake + Steer (`MultiStroke`), and configurable Left/Right/Brake/Throttle button coordinates.
   - *Game setting required:* Set **Traffic Rider → Settings → Controls → Buttons** (Touch), not Tilt.
4. **Custom Rules (`CustomRulesAgent`)**
   - Define watch zones (`NormRect`), conditions (`COLOR_MATCH`, `COLOR_MISMATCH`, `HIGH_CONTRAST_EDGE`, `MOTION_SPIKE`, `PERIODIC_INTERVAL`), and actions (`TAP`, `HOLD`, `SWIPE`) for any single-player game (includes presets for 4-Column Tile Tappers, Obstacle Jumpers, and Periodic Tappers).
5. **Vision AI (`VisionLlmClient`)**
   - Optional Gemini or OpenAI-compatible multimodal VLM loop for slower single-player turn-based/puzzle games.

## Fair-Play & Privacy Design
- Competitive online multiplayer chess platforms (such as Chess.com and Lichess) are explicitly excluded and auto-paused if brought to foreground.
- `canRetrieveWindowContent="false"` in `accessibility_service_config.xml`: UI text, notifications, and password fields are never scraped.

## Building & Testing
```bash
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
