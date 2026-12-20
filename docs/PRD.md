# Product Requirements Document (PRD) — SimplyFit (`sf`) Personal Hybrid Fitness Coach (`:app` Pixel Phone)

> **Status:** `v0` (`V0-01`–`V0-08`) Shipped; Active **`v0.5`** Iteration (Renamed to **SimplyFit (`sf`)**, `applicationId = "com.ravi.simplyfit"`)  
> **Target Hardware:** Google Pixel 11 Pro (App Host) + Pixel Watch 3 (Fitbit Native Run Sensor + `v0.5` Strength-Only Live HR Companion)  
> **Dev Environment:** Apple Silicon MacBook Air (macOS), Android Studio, `adb`  
> **PRD Scope & Ownership Principle:** This PRD defines **product behavior and user-facing requirements**—not low-level implementation configuration. Concrete AI model IDs, API endpoints, cron/polling schedules, and operational config are owned by Staff/Dev as long as the product behavior and non-negotiable guardrails (Zero Audio Focus, Zero-Git secrets, watch-native running) are met. AI features should default to the latest recommended Gemini model (e.g., Hydrogen) rather than pinning outdated model versions.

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
- **Cloud Reasoning via Google Gemini API (Not On-Device Nano):**
  Uses cloud Google Gemini reasoning over native HTTPS with a **fast, capable default** (kept current by Staff/Dev on the latest recommended Gemini model, e.g., Hydrogen), a **high-reasoning option** for deep split/biomechanical analysis, and optional custom model selection in Settings. Concrete model IDs and endpoint details are owned by Staff/Dev rather than pinned in this PRD.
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
| **Persistence** | Room Database (`version = 5` with explicit non-destructive migrations: run annotations, coach chat threads, strength templates/sessions/sets, template archiving, `targetRir` separation, and closed-loop `coaching_cues`) + Jetpack DataStore | `v0` |
| **Timers & Alerts** | `VibrationEffect` + visual timers + opt-in non-focus-stealing 5s countdown audio cue (`USAGE_ASSISTANCE_SONIFICATION`, strictly zero `requestAudioFocus`) | `v0` / `v0.5` |
| **Wear Companion (Strength-Only HR)** | Lightweight `:wear` module (`MeasureClient` + Wear Data Layer) streaming live Pixel Watch 3 HR to `:app` `ActiveStrengthScreen` top bar during Strength workouts only (never touching running) | `v0.5` |
| **Cloud Backup (`v1.2`)** | Opt-in Firebase Auth (Google Sign-In) + Cloud Firestore offline-first Room replica (`#4`, Room stays UI source of truth, zero secret syncing, `google-services.json` gitignored) | `v1.2` (In Progress) |
| **Future Export (`v1+`)** | Strava/FIT export, Google Sheets sync | `v1+` (Locked) |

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
  - [x] **Coach UI & Settings:** Embed `WorkoutCoachCard` on `RunDetailScreen` (and Strength Hub), add 1-tap **"Share Brief to Gemini App"** action, and add `AiCoachSettingsCard` (encrypted API key, model selector with fast default, high-reasoning option, and custom model override kept current by Staff/Dev, plus athlete profile context) in `SettingsScreen`.
- [x] **Phase 5 — `V0-05` (Priority #3): Autoregulated Strength & Timed-Circuit Logger + Live Strength Coach** *(Completed & Deployed)*
  - [x] Pre-seeded Movement-Pattern Exercise Library + 4 Personal Templates (*Heavy Benchpress*, *Heavy Squat*, *Heavy Deadlift*, *Home Full Body Timed Circuit*).
  - [x] Mutable live `WorkoutSession` cloning, ghost numbers, live Epley 1RM, `+ Add Set` / `Remove Set`, `RIR 0–4` autoregulation hints, mid-session reorder & movement-pattern swaps, haptics-only timers, Health Connect `EXERCISE_TYPE_STRENGTH_TRAINING` writes, *"Keep Original vs. Update Template"* prompt, and post-lift **Strength AI Coach** debrief.
- [x] **Phase 6 — `V0-06` (Priority #4 + UX Priority 1): Program & Template Studio, Hybrid Today Guardrail & Above-the-Fold UX** *(Completed)*
  - [x] **Full-Screen `TemplateStudioScreen` & Shared `ExercisePickerSheet`:** Dedicated `NavHost` route (`template_studio`) + reusable searchable `ModalBottomSheet` with `MovementPattern` filter chips and Custom Exercise authoring (create, edit, duplicate, reorder, archive, and restore routines; Room `Migration(3, 4)` adding `isArchived`).
  - [x] **Hybrid Today Command Center & Guardrail:** Circular **Weekly Adherence Ring** (deduplicating app-written strength sessions), multi-week consistency streak (`Streak: X wks • Gate X/3`), **`24–36h` Heavy Squat/Deadlift lower-body fatigue guardrail** positioned right above the NRC Launchpad, **1-tap `"Start Next Lift"`** card (replacing redundant `"Go to Runs"` / `"Go to Strength"` nav cards), **`PullToRefreshBox`** on `Today` and `Runs`, and auto-hiding `FitbitSyncStatusCard` on `Runs` once permissions are granted so synced runs appear above the fold.
- [x] **Phase 7 — `V0-07` (UX Priority 2): Gym-Floor Ergonomics, Guided Circuit Player & Visual Polish Sprint** *(Completed)*
  - [x] **Full-Screen Active Strength Logger:** Dedicated `NavHost` route hiding Bottom Nav, sticky pinned Rest Timer bar, compact tabular set layout (`Set | lbs | Reps | RIR | ✓`), direct decimal/numeric keypad input supporting **`2.5 lb` micro-loading**, `48 dp` minimum touch targets, high-contrast RIR chips, `SetType.WARMUP` 1RM suppression, and a `Discard Workout` confirmation `AlertDialog`.
  - [x] **Guided Auto-Advancing Circuit Player:** Dedicated player for `isTimedCircuit` templates with giant countdown, active station + `"Up Next"` preview, auto-advancing `Work → Jump Rope/Transition → Next Station → Round Rest` loop with `VibrationEffect` cues (zero audio focus), and bodyweight-friendly rows hiding `0 lb` steppers by default.
  - [x] **Visual, Iconography & AI Coach Polish:** Bespoke `24dp` XML vector icons (`Runs`, `Strength`, `Coach`, `NRC Launch`), Material 3 tonal surface hierarchy (`surfaceContainerLow` / `surfaceContainer` / `surfaceContainerHigh`), athlete-friendly copy & pluralization (eliminating engineering jargon like `"Room"`, `"noBackupFilesDir"`, `"Re-Analyze Splits"` on Strength, and `"1 sets"`), concise AI Coach user bubbles + bold markdown rendering, quick Run Tag strip + Coach jump chip on `RunDetailScreen`, and collapsible configured setup cards in `SettingsScreen`.

- [x] **Phase 8 — `V0-08` (UX Priority 3): Semantic Multi-Accent Palette, Closed-Loop AI Coach & 1-Tap Workout Tailoring** *(Completed)*
  - [x] **Neutral Zinc Canvas & `FitSemanticColors` Multi-Accent Theme:** Replace monochrome green-on-green surfaces with neutral charcoal/slate backgrounds and cards plus semantic focus colors (**Cobalt** = Primary CTAs, `🎯` Coach Focus & Target RIR; **Emerald** = Zone 2, `Done ✓` & What Went Well; **Amber** = Diagnosis, `11–20d Re-entry` & HR Recovery Cap; **Coral** = `RIR 0` & Peak Soreness Alert).
  - [x] **Structured JSON Coach Debriefs, Follow-Up Deltas & Rich Markdown Scrubber:** Upgrade primary workout analysis and follow-up Q&A to structured JSON (`headline`, `whatWentWell`, `diagnosis`, `nextRunFocus` / `nextStrengthFocus`, plus interactive follow-up `proposedRunFocus` / `proposedStrengthSwap` / 7-day cross-modal `bodyNote` cards) rendered with `4dp` semantic accent bars, alongside an AST block+inline renderer & unmatched-delimiter scrubber (`CoachRichTextRenderer`) so historical and free-form Room messages never show raw `**`, `*`, or `###`.
  - [x] **Closed-Loop Pre-Run Briefing & Compact Above-the-Fold `TodayScreen`:** Auto-generate a deterministic `NextRunFocusCue` on every qualifying Health Connect run sync (`>= 15m`) and upgrade it to a `Coach cue ✨` when analyzed; merge the Squat/Deadlift Fatigue Guardrail (`48h` after layoff re-entry, `36h` normal) and Run Focus into a single **"Before You Run"** card with one unambiguous whole-run BPM cap (`min(zone2Ceiling, guardrailCap, coachWholeRunCap)`) + opening pace chip, fitting both primary and secondary modalities above the `763dp` fold.
  - [x] **Same-Template Strength Continuity, Layoff Tiers, `0ms` `"Customize / Tailor"` Sheet & Honest 1-Tap RIR (`Migration 4 → 5`):** Remember set-by-set Warm-up / Top / Back-off loads from the last session of the same template (with cross-template movement awareness and inverted assisted-machine load math), classify `1–10d Normal` vs. `11–20d Re-entry` vs. `21d+ Ramp-back` with safe default primary CTAs, open `TailorWorkoutSheet` in `0ms` offline with multi-variant background Gemini refinement (`Legs × Time` chips + circuit-native `Rounds/Seconds` units + inline `±2.5 lb` nudges, session-only without mutating master templates), and separate `targetRir` (`🎯` dashed marker) from `loggedRir` (`NULL` until tapped, with 1-tap RIR chip logging & set completion).

---

## 3.5 Active `v0.5` Iteration — Gym-Floor Polish, Feedback Loop & Strength-Only Live Watch HR

- [ ] **Global In-App Feedback & Bug Reporter (`#19`, P1):** Accessible from any screen to file a GitHub Issue with user notes, sanitized diagnostic logs, and opt-in screenshot upload (PAT encrypted via `AndroidKeyStore`).
- [ ] **Active Strength Finish & Recovery Flow (`#20`, `#21`):** Modal Finish dialog with clear `"Finish & Keep Original Template"` vs. `"Finish & Update Template"` labels, incomplete-sets warning, and ability to reopen/resume a recently completed workout without duplicating Health Connect records.
- [ ] **Extended Exercise Substitution & Beginner / Advanced Gym Modes (`#22`):** Curated muscle-group swaps (e.g., Dips → Triceps Extension) in Beginner mode, plus an Advanced-mode extended substitute panel unlocking cross-pattern search and custom exercise creation in Swap.
- [ ] **Opt-In 5-Second Countdown Audio Cue (`#23`):** Settings-configurable 5-second warning sound for rest & circuit timers mixed strictly without requesting audio focus (music/podcasts/NRC never pause or duck).
- [ ] **Strength-Only Live Watch Heart Rate (`#24`):** Lightweight `:wear` companion (`MeasureClient` + Wear Data Layer) streaming live Pixel Watch 3 HR to the `ActiveStrengthScreen` top bar during Strength/Circuit sessions only—leaving Fitbit / Google Health run tracking completely untouched.

---

## 4. Post-`v0.5` Roadmap (`v1.0 → v2.0` — Phases 9–12, Locked Until `v0.5` Complete)

### Phase 9 — `v1.0`: Visual Analytics & Hypertrophy Volume Landmarks
- **Vico Compose Longitudinal Charts:** Multi-month trendlines for Zone 2 Pace / Efficiency Factor (`Speed ÷ HR`), Weekly Zone 2 Minutes, Epley 1RM curves per movement, and Cardiac Drift trends.
- **Weekly Movement-Pattern Set Landmarks:** Tracks weekly hard working sets (`RIR 0–3`) per biomechanical pattern against sports-science hypertrophy bands (`MEV` / `MAV` ~`10–20 sets/wk`).

### Phase 10 — `v1.1`: Pixel Watch Biometrics & Readiness Correlation
- Reads passive recovery metrics already synced to **Android Health Connect** by Pixel Watch 3 / Fitbit:
  - **Resting Heart Rate (`RestingHeartRateRecord`)**
  - **Heart Rate Variability (`HeartRateVariabilityRmssdRecord`)**
  - **Sleep Duration & Stages (`SleepSessionRecord`)**
- Integrates biometric recovery trends alongside the `24–48h` lower-body lifting load on the `Today` readiness banner.

### Phase 11 — `v1.2`: Cloud Backup & Data Portability
- Opt-in single-user **Firebase Auth (Google Sign-In) + Cloud Firestore offline-first Room replica** (`#4`) so phone upgrades never lose training history.
  - Room remains the 100% offline-first UI source of truth; Firestore mirrors asynchronously in the background.
  - Zero syncing of hardware-backed `AndroidKeyStore` secrets (Gemini API key, GitHub PAT); `google-services.json` remains strictly gitignored.
  - Firebase Crashlytics, Storage, and Cloud Functions remain out of scope unless explicitly requested later.
  - Zero running interference and Zero Audio Focus guardrails remain unchanged.
- 1-tap CSV / Google Sheets mirroring and optional `.fit` / Strava API v3 workout sync.

### Phase 12 — `v2.0`: Mesocycle & Race-Taper Periodization
- 4–6 week strength accumulation → deload blocks (`RIR 3 → RIR 1 → Deload`) that automatically scale lower-body lifting volume down during NRC 10K / Half-Marathon peak and taper weeks.
- Optional lightweight Wear OS companion tile/receiver if wrist gym rest-timer buzzes are ever desired.
