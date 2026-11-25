# AGENTS.md — Always-On Engineering Guardrails

These rules apply to **every** task, plan, code change, and refactor in this repository. Refer to [`docs/PRD.md`](docs/PRD.md) for the full product specification.

---

## 1. Single-Module Phone Architecture & Active `v0` Scope

Development is **strictly single-module (`:app`, `applicationId = "com.ravi.fit"` on Pixel phone)** and locked to the 5-phase `v0` specification in [`docs/PRD.md`](docs/PRD.md).

- **No Watch Module:** Do **NOT** maintain or add a Wear OS module (`:wear`), Wear Health Services `ExerciseClient`, or Wear Data Layer (`MessageClient`/`ChannelClient`). **Fitbit Exercise** on the Pixel Watch 3 records live runs and syncs them to **Android Health Connect**.
- **Allowed `v0` Scope (`:app` Pixel Phone):**
  - `V0-01` (Phase 1): Phone Jetpack Compose Material 3 shell (`Today`, `Runs`, `Strength`, `Settings`), Health Connect permissions (`READ_EXERCISE`, `READ_HEART_RATE`, `READ_DISTANCE`, `READ_SPEED`, `WRITE_EXERCISE`), and Jetpack DataStore settings (`126–144 BPM` Zone 2 defaults, Base-Builder vs. NRC Plan mode).
  - `V0-02` (Phase 2): 1-tap NRC launcher (`com.nike.plusgps`), Health Connect run ingestion, Zone 2 time breakdown, **Efficiency Factor (`Speed ÷ HR`)**, **Cardiac Drift (`Pa:HR %`)**, **60-Minute Continuous Zone 2 Milestone** progression, and **NRC Plan / 80-20 Run Log Mode**.
  - `V0-03` (Phase 3): Room-backed Strength & Timed-Circuit logger separating `WorkoutTemplate` from mutable `WorkoutSession` (pre-seeded 4 templates + movement-pattern exercise library, `+ Add Set` / `Remove Set`, `RIR` autoregulation hints, live Epley 1RM, mid-workout reorder & movement-pattern swap, *"Keep Original vs. Update Template"* finish prompt, haptics-only timers, and Health Connect `EXERCISE_TYPE_STRENGTH_TRAINING` writes).
  - `V0-04` (Phase 4): Template & Program Studio (create, edit, duplicate, reorder, and archive templates & custom exercises).
  - `V0-05` (Phase 5): Hybrid Today dashboard with Weekly Adherence Ring, multi-week consistency streak, and `24–36h` Heavy Squat/Deadlift lower-body fatigue guardrail.
- **Strictly Forbidden in `v0`:**
  - Firebase (Auth, Firestore, Cloud Functions, Storage, Crashlytics)
  - Strava / Ktor / Garmin FIT SDK
  - Wear OS modules or watch services

---

## 2. Zero Audio Focus Policy (Non-Negotiable)

Nike Run Club (NRC) Guided Runs, music, or podcasts play on the Pixel phone alongside this app.

- **NEVER** request Android audio focus anywhere in the codebase (no `AudioManager.requestAudioFocus`, `AudioFocusRequest`, media sessions, TTS, `SoundPool`, `MediaPlayer`, or tone generators).
- **ALL** rest-timer and circuit-transition alerts must be **haptics + visual cues only** via `VibrationEffect`.

---

## 3. Tech Stack & Architectural Constraints

- **100% Native Kotlin** with Coroutines and `StateFlow` for unidirectional UI state.
- **UI:** Jetpack Compose Material 3 (`:app`) with `@Preview` composables for key screens so they can be inspected via Android Compose Preview.
- **Health Sync:** Android Health Connect SDK (`androidx.health.connect:connect-client`).
- **Persistence:** Room (templates, exercises, sessions, sets, run metadata) + Jetpack DataStore Preferences.

---

## 4. Mandatory Build Verification

- **After every code change**, you MUST run:
  ```bash
  ./gradlew assembleDebug
  ```
  *(Use Android Studio's bundled JDK `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` if `JAVA_HOME` is not set in the shell.)*
- Do not consider any code change complete until `./gradlew assembleDebug` exits with status `0`.
- Do **not** run `adb install`, `adb shell`, or deployment commands unless the user explicitly asks to deploy and confirms the target Pixel phone is connected.

---

## 5. Change Discipline

- Execute one phase (`V0-01` → `V0-05`) at a time, keeping commits clean and faithful to `docs/PRD.md`.
- Pause and confirm with the user if any request crosses into locked `v1+` cloud/export features.
