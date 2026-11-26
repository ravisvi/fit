# AGENTS.md — Always-On Engineering Guardrails

These rules apply to **every** task, plan, code change, and refactor in this repository. Refer to [`docs/PRD.md`](docs/PRD.md) for the full product specification.

---

## 1. Single-Module Phone Architecture & Active `v0` Scope

Development is **strictly single-module (`:app`, `applicationId = "com.ravi.fit"` on Pixel phone)** and locked to the 6-phase `v0` specification in [`docs/PRD.md`](docs/PRD.md).

- **No Watch Module:** Do **NOT** maintain or add a Wear OS module (`:wear`), Wear Health Services `ExerciseClient`, or Wear Data Layer (`MessageClient`/`ChannelClient`). **Fitbit Exercise** on the Pixel Watch 3 records live runs and syncs them to **Android Health Connect**.
- **Allowed `v0` Scope (`:app` Pixel Phone):**
  - `V0-01` (Phase 1 — Shipped): Phone Jetpack Compose Material 3 shell (`Today`, `Runs`, `Strength`, `Settings`), Health Connect core permissions, and Jetpack DataStore settings (`126–144 BPM` Zone 2 defaults, Base-Builder vs. NRC Plan mode).
  - `V0-02` (Phase 2 — Shipped): 1-tap NRC launcher (`com.nike.plusgps`), Health Connect run ingestion, Zone 2 time breakdown, **Efficiency Factor (`Speed ÷ HR`)**, **Cardiac Drift (`Pa:HR %`)**, **60-Minute Continuous Zone 2 Milestone** progression, and **NRC Plan / 80-20 Run Log Mode**.
  - `V0-03` (Phase 3 — Priority #1): Overlapping multi-origin Health Connect run deduplication (`com.fitbit.FitbitMobile` preferred, single-origin telemetry scoping, `aliasSessionIds` annotation continuity), Run Detail notes IME/save UX fix, `READ_STEPS` (`StepsCadenceRecord`) + `READ_ELEVATION_GAINED` (`ElevationGainedRecord`) split telemetry, per-kilometer splits, and **Run-vs-Walk Durability** (`% Running`, `Continuous Run Before First Walk`, `Walk Breaks`).
  - `V0-04` (Phase 4 — Priority #2): **Cloud Gemini AI Performance Coach** (`generativelanguage.googleapis.com` via native `HttpsURLConnection` + `org.json`) for **both Running splits/drift and Strength RIR/sets**, Room `Migration(1, 2)` (`coach_messages`), 1-tap Gemini app share intent, and hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) + gitignored `local.properties` API key management.
  - `V0-05` (Phase 5 — Priority #3): Room-backed Strength & Timed-Circuit logger separating `WorkoutTemplate` from mutable `WorkoutSession` (pre-seeded 4 templates + movement-pattern exercise library, `+ Add Set` / `Remove Set`, `RIR` autoregulation hints, live Epley 1RM, mid-workout reorder & movement-pattern swap, *"Keep Original vs. Update Template"* finish prompt, haptics-only timers, Health Connect `EXERCISE_TYPE_STRENGTH_TRAINING` writes, and Strength AI Coach integration).
  - `V0-06` (Phase 6 — Priority #4): Template & Program Studio + Hybrid Today Weekly Adherence Ring, multi-week consistency streak, and `24–36h` Heavy Squat/Deadlift lower-body fatigue guardrail.
- **Strictly Forbidden in `v0`:**
  - Firebase (Auth, Firestore, Cloud Functions, Storage, Crashlytics)
  - Strava / Ktor / Retrofit / Garmin FIT SDK
  - Wear OS modules or watch services

---

## 2. Zero Audio Focus & Zero-Git Secret Policies (Non-Negotiable)

1. **Zero Audio Focus:**
   - **NEVER** request Android audio focus anywhere in the codebase (no `AudioManager.requestAudioFocus`, `AudioFocusRequest`, media sessions, TTS, `SoundPool`, `MediaPlayer`, or tone generators).
   - **ALL** rest-timer and circuit-transition alerts must be **haptics + visual cues only** via `VibrationEffect`.
2. **Zero-Git Secret Storage:**
   - **NEVER** commit, hardcode, log, or track any Gemini/Google Cloud API key in source files, tests, docs, or Gradle scripts.
   - Store user-entered API keys encrypted via `AndroidKeyStore` (`AES/GCM/NoPadding`) inside `context.noBackupFilesDir` (`android:allowBackup="false"`), and read optional local developer keys strictly from gitignored `local.properties`.

---

## 3. Tech Stack & Architectural Constraints

- **100% Native Kotlin** with Coroutines and `StateFlow` for unidirectional UI state.
- **UI:** Jetpack Compose Material 3 (`:app`) with `@Preview` composables for key screens so they can be inspected via Android Compose Preview or Robolectric native screenshot tests.
- **Health Sync:** Android Health Connect SDK (`androidx.health.connect:connect-client`).
- **Persistence:** Room (explicit `Migration`s whenever `version` increments so real on-device data is never wiped!) + Jetpack DataStore Preferences.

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

- Execute phases cleanly and faithfully to `docs/PRD.md`, preserving backwards compatibility for existing Room databases on physical devices.
- Pause and confirm with the user if any request crosses into locked `v1+` cloud/export features.
