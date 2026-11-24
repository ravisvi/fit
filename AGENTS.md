# AGENTS.md — Always-On Engineering Guardrails

These rules apply to **every** task, plan, code change, and refactor in this repository. Refer to [`docs/PRD.md`](docs/PRD.md) for the full product specification.

---

## 1. Strict Milestone Lock: `v0` Scope Only

Development is **hard-locked to `v0` (The Zero-Friction Restart)** until the user explicitly declares that the `v0` training gate has been met and unlocks `v1`.

- **Allowed module scope:** Work strictly inside the Wear OS module (`:wear` or `:app`).
- **Allowed `v0` features only:**
  - `V0-01`: `ExerciseClient` (`ExerciseType.RUNNING`, `HEART_RATE_BPM`, elapsed time) inside a `LifecycleService` foreground service.
  - `V0-02`: 1-screen Wear Compose Material 3 UI (large live BPM, elapsed time, `WARMUP`/`JOG`/`WALK` state, color-coded background).
  - `V0-03`: Watch settings screen persisted in Jetpack DataStore (Zone 2 floor/ceiling BPM, optional 3-min walk warm-up timer).
  - `V0-04`: Debounced haptic pacer (`VibrationEffect`: long-pulse "Walk" buzz only after `> 5 s` consecutively above ceiling; gentle double-tap "Jog" cue once HR drops `10–15 bpm` below ceiling).
  - `V0-05`: `OngoingActivity` status chip + low-bit, burn-in-safe Ambient Mode.
  - `V0-06` (P1): Cadence-lock sanity warning (`> 20 bpm` spike in `< 3 s`, or HR within `±2 bpm` of step cadence for `15+` seconds).
- **Strictly Forbidden in `v0`:**
  - Do **NOT** create or scaffold `:mobile` or `:shared` modules.
  - Do **NOT** add dependencies, stubs, or code for:
    - Firebase (Auth, Firestore, Cloud Functions, Cloud Storage, Crashlytics)
    - Room database
    - Android Health Connect SDK
    - Wear Data Layer (`MessageClient`, `ChannelClient`)
    - Strava / Ktor / Garmin FIT SDK / Vico charts
    - Strength tracking templates or NRC launcher intents

---

## 2. Zero Audio Focus Policy (Non-Negotiable)

Nike Run Club (NRC) Guided Runs play on the Pixel phone as a standalone audio player while this app runs on the Pixel Watch.

- **NEVER** request Android audio focus anywhere in the codebase (no `AudioManager.requestAudioFocus`, `AudioFocusRequest`, media sessions, TTS, `SoundPool`, `MediaPlayer`, or tone generators).
- **ALL** pacing cues and warnings on the watch must be **haptics-only** via `VibrationEffect` (plus visual cues on screen).

---

## 3. Tech Stack & Architectural Constraints (`v0`)

- **100% Native Kotlin** with Kotlin Coroutines and `StateFlow` for reactive state.
- **UI:** Wear Compose Material 3. Keep the workout screen single-screen, glanceable, and burn-in-safe in low-bit Ambient Mode.
- **Sensors & Background Execution:** Use Wear OS Health Services `ExerciseClient` (`ExerciseType.RUNNING`) hosted in a `LifecycleService` foreground service paired with `OngoingActivity`.
- **Persistence:** Use Jetpack DataStore for user preferences (Zone 2 floor/ceiling BPM, warm-up toggle/duration).

---

## 4. Mandatory Build Verification

- **After every code change**, you MUST run:
  ```bash
  ./gradlew assembleDebug
  ```
- Do not consider any code change complete until `./gradlew assembleDebug` exits with status `0`. Fix all compilation, resource, or manifest errors before finishing.
- Do **not** run `adb install`, `adb shell`, or deployment commands unless the user explicitly asks to deploy and confirms a target device is connected.

---

## 5. Change Discipline

- Keep changes small, focused on a single `V0-XX` requirement at a time, and faithful to `docs/PRD.md`.
- If a requested change appears to cross into `v1` or `v2` territory, pause and confirm with the user before proceeding.
