# SimplyFit (`sf`)

**SimplyFit** (`applicationId = "com.ravi.simplyfit"`, Kotlin namespace `com.ravi.fit`) is a single-module, local-first Android hybrid running and strength coach built for a **Google Pixel phone paired with a Pixel Watch 3** via **Android Health Connect**.

It combines aerobic **Zone 2 (`126–144 BPM`)** run analytics, a **Cloud Gemini AI Performance Coach**, and an **autoregulated gym-floor strength & timed-circuit logger** without requesting Android audio focus or duplicating watch/phone workouts.

---

## Key User Journeys

*All screenshots below are rendered directly from SimplyFit's Jetpack Compose Material 3 UI using synthetic sample data.*

### 1. Hybrid Daily Briefing (`Today`) & 2. Run Analysis + AI Coach (`Run Detail`)

| Today Hybrid Command Center | Run Detail & Structured AI Coach |
| :---: | :---: |
| <img src="docs/screenshots/today-hybrid-dashboard.png" alt="Today hybrid dashboard with weekly adherence ring, Before You Run briefing, reconciled HR cap, and Next Lift CTA" width="280" /> | <img src="docs/screenshots/run-detail-ai-coach.png" alt="Run Detail AI Coach structured JSON debrief and interactive follow-up plan update" width="280" /> |

- **Today Hybrid Command Center:** Fits both primary training modalities above the fold — circular **Weekly Adherence Ring** (deduplicating app-written strength sessions), a unified **Before You Run** briefing combining the latest run recap, `Auto cue` / `Coach cue ✨`, and a single reconciled **BPM cap** when a heavy Squat/Deadlift occurred within the last `24–48h`, a 1-tap **Open Nike Run Club** launcher, and a 1-tap **Start Next Lift** / **Customize** card.
- **Zone 2 Splits & Cloud Gemini Coach:** Computes per-kilometer splits (pace, avg/max BPM, `% Zone 2`, cadence `spm`, `% Running`), **Run-vs-Walk Durability**, **Efficiency Factor (`Speed ÷ HR`)**, and **Cardiac Drift (`Pa:HR %`)**. The embedded **Gemini AI Coach** produces structured debriefs (*What Went Well*, *Diagnosis*, *Next Run Focus*), supports multi-turn follow-up Q&A with interactive plan-update cards (updating pre-run caps, cross-modal lift swaps, and 7-day body notes), and offers a 1-tap **Share Brief to Gemini App** action.

### 3. `0ms` Offline-First Workout Tailoring & 4. Full-Screen Gym-Floor Logger

| `0ms` Offline-First Tailor Sheet | Full-Screen Active Strength Logger |
| :---: | :---: |
| <img src="docs/screenshots/tailor-workout-sheet.png" alt="Offline-first Tailor Workout sheet with layoff re-entry tier, Legs and Time chips, and 2.5 lb micro-loading nudges" width="280" /> | <img src="docs/screenshots/active-strength-logger.png" alt="Full-screen Active Strength logger in light theme with sticky haptics-only rest timer, live Epley 1RM, and target RIR chips" width="280" /> |

- **`0ms` Offline-First Workout Tailoring:** Opens instantaneously offline with layoff-tier awareness (`1–10d Normal`, `11–20d Re-entry`, `21d+ Ramp-back`), **Legs** readiness (`Fresh` / `Normal` / `Sore — Protect Run`), **Time** budget (`Full` / `30-Min Express`), inverted assisted-machine load math, and inline `±2.5 lb` micro-loading nudges — session-only so master templates stay untouched.
- **Full-Screen Active Strength & Guided Circuits:** Hides bottom navigation during lifting, pins a **Haptics-Only Rest Timer (`VibrationEffect`, strictly zero Android audio focus)** so Nike Run Club / Spotify audio is never interrupted, tracks Warm-up (`W`) / Top (`T`) / Working (`B`) sets with live **Epley 1RM** (suppressed on warm-ups), supports mid-workout reorder (`↑`/`↓`) & movement-pattern swaps (`⇄`), separates target RIR (`🎯`) from 1-tap logged RIR, and includes a dedicated **Guided Auto-Advancing Circuit Player** and **Template Studio**.

---

## Pixel Watch 3 → Health Connect → NRC Pipeline

SimplyFit deliberately avoids maintaining a separate Wear OS module or duplicating watch sensor firmware:

```text
Pixel Watch 3 (Fitbit Exercise)          Nike Run Club (Pixel Phone)
  GPS + 1 Hz HR + Cadence + Elevation      Guided Run coaching audio
                 │                                    │
                 └──────────► Android Health Connect ◄┘
                                       │
                        Overlap Deduplication (>= 50%)
                        Prefer com.fitbit.FitbitMobile
                        Single-origin telemetry scoping
                        Preserve aliasSessionIds notes
                                       │
                                       ▼
                         SimplyFit (:app, Room + DataStore)
                     Reads Runs  •  Writes Strength Sessions
```

- **Zero Double-Counting:** Overlapping Health Connect `ExerciseSessionRecord` entries from Fitbit and Nike Run Club are merged into one canonical run preferring `com.fitbit.FitbitMobile`, scoping `DistanceRecord`, `SpeedRecord`, `StepsCadenceRecord`, and `ElevationGainedRecord` to that single authoritative `dataOrigin`, while preserving user notes across `aliasSessionIds`.
- **Unified Strength Source of Truth:** Completed strength and circuit sessions are persisted locally in Room (`FitDatabase`, non-destructive migrations `v1 → v5`) and written back to Health Connect as `EXERCISE_TYPE_STRENGTH_TRAINING`.

---

## Architecture & Tech Stack

| Layer | Implementation |
| :--- | :--- |
| **Module & Language** | Single Android Phone module (`:app`), 100% Native Kotlin, Coroutines, `StateFlow` (`minSdk = 34`, `targetSdk = 37`) |
| **UI** | Jetpack Compose Material 3, Navigation Compose, neutral zinc canvas + semantic multi-accent palette |
| **Health Sync** | Android Health Connect SDK (`androidx.health.connect:connect-client`) |
| **AI Coach** | Native HTTPS (`HttpsURLConnection` + `org.json`) to `generativelanguage.googleapis.com` (Gemini 4 Hydrogen with automatic Flash failover, or Gemini 3 Flash) |
| **Persistence & Security** | Room (`version = 5`), Jetpack DataStore Preferences, hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) in `noBackupFilesDir` (`android:allowBackup="false"`) |
| **Timers & Alerts** | `VibrationEffect` haptics + visual cues only (**strictly zero Android audio focus**) |

---

## Getting Started

### Prerequisites
- **Android Studio** (or JDK 17 via Android Studio's bundled JBR)
- **Android 14+ (`API 34+`)** device with **Android Health Connect** enabled (target hardware: Pixel phone + Pixel Watch 3)

### Local Gemini API Key Setup (Zero-Git Policy)

SimplyFit never commits or logs API keys (enforced by automated tests in [`ZeroGitSecretPolicyTest.kt`](app/src/test/java/com/ravi/fit/security/ZeroGitSecretPolicyTest.kt)). Configure your Gemini API key using **either** option:

1. **In-App Encrypted Vault (Recommended):** Open **Settings → AI Performance Coach**, paste your Gemini API key, and tap **Save**. The key is encrypted on-device with hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) inside `noBackupFilesDir`.
2. **Local Developer Build Fallback:** Add your key to the gitignored `local.properties` file in the repository root:
   ```properties
   GEMINI_API_KEY=your_gemini_api_key_here
   ```

> Both the Run Coach and Strength Coach remain optional — all Zone 2 split analytics, Health Connect syncing, strength logging, guided circuits, and `0ms` offline workout tailoring work 100% locally without an API key.

### Build & Verify

```bash
# Build debug APK
./gradlew assembleDebug

# Run all unit, Room migration, secret-policy, and Robolectric Compose UI tests
./gradlew testDebugUnitTest
```

*(On macOS, if `JAVA_HOME` is not set in your shell, prefix commands with `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.)*

---

## Project Documentation

- [`docs/PRD.md`](docs/PRD.md) — Full product requirements, shipped `V0-01` through `V0-08` checklist, and locked `v1+` roadmap.
- [`AGENTS.md`](AGENTS.md) — Always-on engineering guardrails (single-module `:app` scope, Zero Audio Focus, Zero-Git Secret Policy, and Room migration rules).
- [`docs/AUTOMATION_DESIGN.md`](docs/AUTOMATION_DESIGN.md) — Automated verification and TinyTeam workflow design.

---

## Disclaimer

SimplyFit is a personal side project. All code and opinions here are my own and unrelated to my employer (Google).
