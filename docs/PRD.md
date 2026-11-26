# Product Requirements Document (PRD) — Personal Hybrid Fitness Coach (`:app` Pixel Phone)

> **Status:** In Progress (`V0-01` & `V0-02` Shipped; Reprioritized post-Run #1 for Splits, Bug Fixes & Cloud Gemini Coach)  
> **Target Hardware:** Google Pixel 11 Pro (App Host) + Pixel Watch 3 (Fitbit Native Run Sensor)  
> **Dev Environment:** Apple Silicon MacBook Air (macOS), Android Studio, `adb`

---

## 1. Vision & Core Training Philosophy

This is a single-module, local-first Android fitness coach (`:app`, `com.ravi.fit`) built for a Google Pixel phone paired with a Pixel Watch 3 (via Android Health Connect). It solves four coupled real-world training problems without reinventing watch sensor firmware:

### 1.1 Zero-Duplicate Audio + Watch Run Pipeline
- **Pixel Watch 3 (Fitbit Exercise):** Captures GPS + 1 Hz Heart Rate + Cadence + Elevation + Custom Heart Rate Zone (`126–144 BPM`) wrist buzzes (with **Voice Cues OFF**) and writes completed runs automatically to **Android Health Connect**.
- **Nike Run Club (Pixel Phone):** Plays Guided Runs / coaching audio. Even if NRC also writes a session to Health Connect, **Fit automatically deduplicates overlapping running sessions**, preferring the richer watch sensor stream (`com.fitbit.FitbitMobile`) and scoping distance/speed/elevation queries to a single authoritative `dataOrigin` so weekly run counts and distances are never double-counted.
- **Fit (`com.ravi.fit` on Pixel Phone):** Launches NRC in 1 tap, **reads** completed runs + HR/speed/cadence/elevation streams from Health Connect, **logs** flexible strength & timed-circuit sessions locally in Room, and **writes** strength workouts to Health Connect as the unified source of truth.

### 1.2 Two-Stage Aerobic Engine Journey (Run-Walk → Continuous 60-Min Zone 2 → NRC Plan Mode)
- **Stage A — Aerobic Base Builder (Run-Walk → Continuous Zone 2 Without Drift):**
  Progresses safely from Zone 2 run-walks (walking late in the run to stay inside `126–144 BPM`) up to **running the entire distance and eventually 60 continuous minutes in Zone 2 with `< 5%` cardiac drift**, tracked via four sports-science metrics:
  1. **Run-vs-Walk Durability (`% Running`, `Continuous Run Before First Walk`, `Walk Breaks`):** Classifies speed (`< 1.95 m/s` / slower than `8:33 /km`) and cadence (`< 145 spm`) per sample and per kilometer split so you can watch late-run walking shrink week over week until `100%` of the run is continuous Zone 2 running.
  2. **Per-Kilometer Splits (`Km 1..N`):** Pace, Avg/Max BPM, `% Zone 2`, Cadence (`spm`), and `% Running` per kilometer to pinpoint the exact kilometer where heart rate begins drifting toward the ceiling.
  3. **Aerobic Efficiency Factor (`EF = Speed ÷ Avg HR` / Pace at Zone 2):** Proves you are getting faster at the *same* heart rate (`~137 BPM`) over 8–12 weeks.
  4. **Cardiac Drift (`Pa:HR` Aerobic Decoupling):** Compares 1st-half vs. 2nd-half `Speed/HR` after warm-up; `< 5%` drift with `100%` running confirms aerobic base maturity.
- **Stage B — NRC Plan & Run Log Mode (Post-60-Min Milestone):**
  Once the 60-minute Zone 2 base is unlocked (or toggled manually), the app transitions into **NRC Plan Companion Mode**: logging Easy, Speed/Interval, and Long Runs imported from Health Connect, tracking **80/20 Polarization Balance** (~80% easy Zone 1–2 / ~20% hard Zone 3–5), and preserving longitudinal EF, split, and drift trends.

### 1.3 Cloud Gemini AI Performance Coach (Runs + Strength, Zero-Git Key Vault)
- **Backend Cloud Reasoning (Option B — Google Gemini API, Not On-Device Nano):**
  Calls `https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` (`gemini-2.5-pro` default for deep split/biomechanical reasoning, or `gemini-2.5-flash` / custom model ID) via pure native HTTPS (`HttpsURLConnection` + `org.json`).
- **Unified Coaching Across Both Modalities:**
  - **Run Coach:** Evaluates per-km splits, HR zone adherence, `Pa:HR %` drift, `% Running vs. % Walking`, `Continuous Run Before First Walk`, recent 4-week run progression, and athlete notes to deliver structured feedback (*What Went Well*, *Split & Drift Diagnosis*, *Next Run Focus to Run Continuously in Zone 2*) plus interactive follow-up Q&A chat.
  - **Strength Coach:** Evaluates logged exercises, `Weight × Reps @ RIR`, live Epley 1RM progression, early `RIR 0` fatigue flags, and hybrid running/lifting recovery spacing to guide progressive overload and next-session autoregulation.
- **Athlete Context & Personal Gemini Bridge:**
  Persists athlete profile context + per-workout coach chat threads locally in Room (`Migration(1, 2)` preserving all existing notes) and includes a 1-tap **"Share Brief to Gemini App"** (`Intent.ACTION_SEND`) option to hand off any workout summary into the consumer Google Gemini app signed into the user's personal Google account.
- **Strict Zero-Git API Key Security:**
  API keys are encrypted at rest via hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) inside `noBackupFilesDir` (`android:allowBackup="false"`), with optional developer injection from gitignored `local.properties`, and verified by automated repository secret-scan unit tests.

### 1.4 Sports-Science Autoregulated Strength & Flexible Programming
- **Template vs. Live Session Separation:** Starting a workout clones the template into a mutable live session.
- **Dynamic Set Autoregulation:** Add (`+1 Set`) or remove/skip sets on the fly, tag Warm-up (`W`) / Top (`T`) / Working (`B`) sets, log **RIR (`0–4`)**, view previous-session ghost numbers, and receive non-intrusive fatigue hints when hitting `RIR 0` early.
- **On-the-Fly Reorder & Movement-Pattern Swaps:** Reorder exercises (`↑`/`↓`) when equipment is busy or swap an exercise (`⇄`) for a biomechanically equivalent movement pattern while retaining movement history.
- **End-of-Workout Choice:** Prompts **"Keep Original Template"** vs. **"Update Template"**, alongside a full **Template & Program Studio**.

---

## 2. Technology Stack (Single Module `:app`)

| Layer | Technologies | Milestone |
| :--- | :--- | :--- |
| **Module & Language** | Single Android Phone module (`:app`, `com.ravi.fit`), 100% Native Kotlin, Coroutines, `StateFlow` | `v0` |
| **UI** | Jetpack Compose Material 3, Navigation Compose | `v0` |
| **Health Data** | Android Health Connect SDK (`androidx.health.connect:connect-client`) — Read `ExerciseSessionRecord`, `HeartRateRecord`, `SpeedRecord`, `DistanceRecord`, `StepsCadenceRecord`, `ElevationGainedRecord`; Write Strength `ExerciseSessionRecord` | `v0` |
| **AI Coach** | Google Gemini REST API (`HttpsURLConnection` + `org.json`) + `AndroidKeyStore` (`AES-256-GCM`) key vault | `v0` |
| **Persistence** | Room Database (`version = 2` with explicit non-destructive migrations: run annotations, coach chat threads, strength templates/sessions/sets) + Jetpack DataStore | `v0` |
| **Timers & Alerts** | `VibrationEffect` + visual timers (**strictly zero Android audio focus**) | `v0` |
| **Future Cloud / Export (`v1+`)** | Optional Firebase Auth/Firestore cloud backup, Strava/FIT export, Google Sheets sync | `v1+` (Locked) |

---

## 3. Reprioritized `v0` Implementation Checklist (`:app` Pixel Phone Only)

- [x] **Phase 1 — `V0-01`: Single-Module Phone Shell, Health Connect & Settings** *(Completed & Deployed)*
  - [x] 4-tab Material 3 shell (`Today`, `Runs`, `Strength`, `Settings`) + `PermissionsRationaleActivity`.
  - [x] Health Connect core permission onboarding & Jetpack DataStore (`126–144 BPM` Zone 2 defaults, stage & weekly goal).
- [x] **Phase 2 — `V0-02`: Base Aerobic Engine, NRC Launcher & Run Scorecard** *(Completed & Deployed)*
  - [x] 1-tap NRC Launchpad (`com.nike.plusgps`), Zone 2 time breakdown, Efficiency Factor (`Speed ÷ HR`), Cardiac Drift (`Pa:HR %`), 60-Min Base-Builder milestone, and 80/20 Run Log mode.
- [x] **Phase 3 — `V0-03` (Priority #1): Post-Run Bug Fixes, Per-Km Splits & Run-Walk Durability Telemetry** *(Completed & Deployed)*
  - [x] **Bug Fix — Duplicate Weekly Runs:** Deduplicate overlapping Health Connect `ExerciseSessionRecord`s (`>= 50%` window overlap, preferring `com.fitbit.FitbitMobile` / richest HR+speed stream over `com.nike.plusgps`), scope `DistanceRecord` / `SpeedRecord` / `ElevationGainedRecord` / `StepsCadenceRecord` queries to a single best `dataOrigin`, and preserve `aliasSessionIds` so notes saved on either duplicate session ID remain attached.
  - [x] **Bug Fix — Run Notes Save UX:** Add `.imePadding()` to `RunDetailScreen`, dismiss keyboard focus on save, reflect saved vs. unsaved button state (`"Notes Saved ✓"` vs. `"Save Notes"`), and show explicit on-device save confirmation.
  - [x] **Health Connect Split & Cadence Telemetry:** Add `READ_STEPS` (`StepsCadenceRecord`) and `READ_ELEVATION_GAINED` (`ElevationGainedRecord`) permissions with graceful fallback when ungranted, plus `ExerciseSessionRecord.laps`.
  - [x] **Per-Km Split & Run-Walk Analyzer (`SplitAnalyzer`):** Compute per-kilometer splits (pace, avg/max BPM, `% Zone 2`, mean `spm`, `% Running`) and session-level `RunWalkDurability` (`% Running`, `Continuous Run Before First Walk`, `Walk Breaks`) to track progression toward 100% continuous Zone 2 running without walking.
- [x] **Phase 4 — `V0-04` (Priority #2): Cloud Gemini AI Performance Coach (Runs + Strength) & Zero-Git Key Security** *(Completed & Deployed)*
  - [x] **Zero-Git Key Vault (`SecureApiKeyStore`):** Hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) storage in `noBackupFilesDir`, optional `local.properties` `GEMINI_API_KEY` build-time fallback, `android:allowBackup="false"`, and automated git/source secret-leak guard test.
  - [x] **Non-Destructive Room `Migration(1, 2)`:** Add `coach_messages` table while preserving existing `run_annotations` rows on device.
  - [x] **Unified Run & Strength Coach Engine (`CoachPromptBuilder` + `GeminiCoachClient`):** Support both `RunCoachContext` (splits, run/walk durability, `Pa:HR %` drift, trailing 4-week trend, athlete notes) and `StrengthCoachContext` (exercises, sets, `Weight × Reps @ RIR`, Epley 1RM, fatigue flags), with structured coaching output + multi-turn follow-up Q&A chat.
  - [x] **Coach UI & Settings:** Embed `WorkoutCoachCard` on `RunDetailScreen` (and Strength Hub), add 1-tap **"Share Brief to Gemini App"** action, and add `AiCoachSettingsCard` (encrypted API key, model selector `gemini-2.5-pro` / `gemini-2.5-flash`, athlete profile context) in `SettingsScreen`.
- [x] **Phase 5 — `V0-05` (Priority #3): Autoregulated Strength & Timed-Circuit Logger + Live Strength Coach** *(Completed & Deployed)*
  - [x] Pre-seeded Movement-Pattern Exercise Library + 4 Personal Templates (*Heavy Benchpress*, *Heavy Squat*, *Heavy Deadlift*, *Home Full Body Timed Circuit*).
  - [x] Mutable live `WorkoutSession` cloning, ghost numbers, live Epley 1RM, `+ Add Set` / `Remove Set`, `RIR 0–4` autoregulation hints, mid-session reorder & movement-pattern swaps, haptics-only timers, Health Connect `EXERCISE_TYPE_STRENGTH_TRAINING` writes, *"Keep Original vs. Update Template"* prompt, and post-lift **Strength AI Coach** debrief.
- [ ] **Phase 6 — `V0-06` (Priority #4): Program & Template Studio + Hybrid Today Fatigue Guardrail**
  - [ ] Dedicated Template & Program Editor (create, edit, duplicate, reorder, archive templates & custom exercises).
  - [ ] Hybrid Today Adherence Ring (deduplicating app-written strength sessions), multi-week streak, and `24–36h` Heavy Squat/Deadlift lower-body fatigue guardrail.

---

## 4. Future Backlog (`v1+` — Locked Until Requested)
- Optional Firebase Auth + Cloud Firestore cross-device backup.
- Garmin `.fit` / Strava API v3 export & Google Sheets Cloud Function mirroring.
- Optional Wear OS companion if wrist rest-timer buzzes are ever desired.
