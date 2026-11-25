# Product Requirements Document (PRD) — Personal Hybrid Fitness Coach (`:app` Pixel Phone)

> **Status:** Pre-Implementation (`v0` Active Scope — Single-Module Pixel Phone App + Health Connect)  
> **Target Hardware:** Google Pixel Phone (App Host) + Pixel Watch 3 (Fitbit Native Run Sensor)  
> **Dev Environment:** Apple Silicon MacBook Air (macOS), Android Studio, `adb`

---

## 1. Vision & Core Training Philosophy

This is a single-module, local-first Android fitness coach (`:app`, `com.ravi.fit`) built for a Google Pixel phone paired with a Pixel Watch 3 (via Android Health Connect). It solves three coupled real-world training problems without reinventing watch sensor firmware:

### 1.1 Zero-Duplicate Audio + Watch Run Pipeline
- **Pixel Watch 3 (Fitbit Exercise):** Captures GPS + 1 Hz Heart Rate + Custom Heart Rate Zone (`126–144 BPM`) wrist buzzes (with **Voice Cues OFF**) and writes completed runs automatically to **Android Health Connect**.
- **Nike Run Club (Pixel Phone):** Plays Guided Runs / coaching audio (with Health Connect write **OFF** → zero duplicate workouts).
- **Fit (`com.ravi.fit` on Pixel Phone):** Launches NRC in 1 tap, **reads** completed runs + HR/speed streams from Health Connect, **logs** flexible strength & timed-circuit sessions locally in Room, and **writes** strength workouts to Health Connect as the unified source of truth.

### 1.2 Two-Stage Aerobic Engine Journey (Base Builder → 60-Min Zone 2 → NRC Plan Mode)
- **Stage A — Aerobic Base Builder (Current Capacity → 60 Minutes Continuous Zone 2):**
  Progresses safely from 20–25 min Zone 2 run-walks up to **60 minutes continuous running in Zone 2 (`126–144 BPM`) with `< 5%` cardiac drift**, tracked via sports-science metrics:
  1. **Longest Zone 2 Session & Weekly Zone 2 Minutes** (guided by a `+10%` weekly duration progression with 4th-week deloads).
  2. **Aerobic Efficiency Factor (`EF = Speed ÷ Avg HR` / Pace at Zone 2):** Proves you are getting faster at the *same* heart rate (`~137 BPM`) over 8–12 weeks.
  3. **Cardiac Drift (`Pa:HR` Aerobic Decoupling):** Compares 1st-half vs. 2nd-half `Speed/HR` after warm-up; `< 5%` drift at 60 minutes confirms aerobic base maturity.
- **Stage B — NRC Plan & Run Log Mode (Post-60-Min Milestone):**
  Once the 60-minute Zone 2 base is unlocked (or toggled manually), the app transitions into **NRC Plan Companion Mode**: logging Easy, Speed/Interval, and Long Runs imported from Health Connect, tracking **80/20 Polarization Balance** (~80% easy Zone 1–2 / ~20% hard Zone 3–5), and preserving longitudinal EF & drift trends.

### 1.3 Sports-Science Autoregulated Strength & Flexible Programming
Real gyms have crowded racks and daily recovery fluctuates—especially alongside running. Following evidence-based **RIR Autoregulation** and modern template/session separation:
- **Template vs. Live Session Separation:** Starting a workout clones the template into a mutable live session.
- **Dynamic Set Autoregulation:** Add (`+1 Set`) or remove/skip sets on the fly, tag Warm-up (`W`) / Top (`T`) / Working (`B`) sets, log **RIR (`0–4`)**, view previous-session ghost numbers, and receive non-intrusive fatigue hints when hitting `RIR 0` early.
- **On-the-Fly Reorder & Movement-Pattern Swaps:** Reorder exercises (`↑`/`↓`) when equipment is busy or swap an exercise (`⇄`) for a biomechanically equivalent movement pattern (`Horizontal Push`, `Hinge`, `Squat`, `Vertical Pull`, `Horizontal Pull`, `Vertical Push`, `Core`, `Carry`) while retaining movement history.
- **End-of-Workout Choice:** If structural changes were made mid-workout, Finish prompts **"Keep Original Template"** (one-off adaptation) vs. **"Update Template"** (evolve the master routine), alongside a full **Template & Program Studio** to edit or create new routines anytime.

---

## 2. Technology Stack (Single Module `:app`)

| Layer | Technologies | Milestone |
| :--- | :--- | :--- |
| **Module & Language** | Single Android Phone module (`:app`, `com.ravi.fit`), 100% Native Kotlin, Coroutines, `StateFlow` | `v0` |
| **UI** | Jetpack Compose Material 3, Navigation Compose | `v0` |
| **Health Data** | Android Health Connect SDK (`androidx.health.connect:connect-client`) — Read `ExerciseSessionRecord`, `HeartRateRecord`, `SpeedRecord`, `DistanceRecord`; Write Strength `ExerciseSessionRecord` | `v0` |
| **Persistence** | Room Database (templates, exercise library, mutable workout sessions, sets, run annotations) + Jetpack DataStore (Zone 2 BPM bounds, Base-Builder vs. NRC Plan mode) | `v0` |
| **Timers & Alerts** | `VibrationEffect` + visual timers (**strictly zero Android audio focus**) | `v0` |
| **Future Cloud / Export (`v1+`)** | Optional Firebase Auth/Firestore cloud backup, Strava/FIT export, Google Sheets sync | `v1+` (Locked) |

---

## 3. Active `v0` Phased Specification (`:app` Pixel Phone Only)

### Phase 1 — `V0-01`: Single-Module Phone Shell, Health Connect & Settings
- Convert `:app` into the Pixel phone Jetpack Compose Material 3 app with bottom navigation (`Today`, `Runs`, `Strength`, `Settings`).
- Implement Health Connect onboarding & permission management (`READ_EXERCISE`, `READ_HEART_RATE`, `READ_DISTANCE`, `READ_SPEED`, `WRITE_EXERCISE`).
- Persist Zone 2 bounds (`floorBpm = 126`, `ceilingBpm = 144` default for age 33) and Running Mode (`BASE_BUILDER_60M` vs. `NRC_PLAN_LOG`) in Jetpack DataStore.

### Phase 2 — `V0-02`: Aerobic Progress Engine (Run-Walk → 60m Zone 2 → NRC Plan Mode)
- **1-Tap NRC Launchpad** (`com.nike.plusgps` intent) + pre-run watch checklist.
- **Health Connect Run Importer & `AerobicAnalyzer`:**
  - Computes Time-in-Zone-2 (`Below` / `In Zone 2` / `Above`), Weekly Zone 2 Minutes, **Efficiency Factor (`Speed ÷ Avg HR` + Zone 2 Pace)**, and **Cardiac Drift (`Pa:HR %` 1st-half vs. 2nd-half Speed/HR decoupling)**.
- **Two-Mode Run Experience:**
  - **Base-Builder Mode:** Tracks progress toward the **60-Minute Continuous Zone 2 (`< 5%` drift) Milestone**, suggests weekly long-run duration (`+10%` rule + 4th-week deload), and charts EF & Zone 2 duration trends.
  - **NRC Plan / Log Mode:** Allows tagging imported runs (*Easy Zone 2*, *NRC Speed/Tempo*, *NRC Long Run*, *Recovery*), adding run notes, and monitoring weekly **80/20 Easy-vs-Hard distribution**.

### Phase 3 — `V0-03`: Autoregulated Strength & Timed-Circuit Logger
- Pre-seeded **Movement-Pattern Exercise Library** + **4 Personal Templates**:
  1. **Heavy Benchpress Based:** Bench Press (ramping), RDLs / Single-Leg RDLs, Face Pulls, Dips / Single-Arm Pulldowns, Leg Raises.
  2. **Heavy Squat Based:** Squat (ramping), Assisted Pull-ups, Face Pulls, Bulgarian Split Squats, Hollow Body Hold.
  3. **Heavy Deadlift Based:** Deadlift / RDLs (ramping), Overhead Press, Seated Cable / DB Rows, Dips, Farmer's Carries.
  4. **Home Full Body (Timed Circuit):** `45s work / 30s jump rope / 90s rest × 3` (Pull-up + Negatives, Goblet Squats, Neutral Grip Press, Kickstand RDLs, DB Floor Press) + `20s / 10s × 2` core finisher (Hanging Knee Raises, Weighted Russian Twists, Plank Reach Outs, Hollow Body Hold).
- **Mid-Workout Flexibility & Sports-Science UX:**
  - Previous-session ghost performance (`Last: weight × reps @ RIR`) + live **Epley 1RM** (`weight × (1 + reps / 30)`).
  - Set types (`Warm-up`, `Top`, `Working`), `+5/-5 lb` & rep steppers, `RIR 0–4` selector.
  - **`+ Add Set`** & **`Remove / Skip Set`** (unchecked sets never block completion) + **`RIR 0` Autoregulation Fatigue Hint**.
  - **Mid-session Reorder (`↑`/`↓`)**, **`⇄ Swap Exercise`** (grouped by movement pattern), and **`+ Add Exercise`**.
  - **Haptics-only Rest & Circuit Timers** (`VibrationEffect`, zero audio focus).
  - **Finish Flow:** Writes `EXERCISE_TYPE_STRENGTH_TRAINING` to Health Connect, and if structural changes were made, prompts **"Keep Original Template"** vs. **"Update Template"**.

### Phase 4 — `V0-04`: Program & Template Studio
- Dedicated **Template & Program Editor** in the Strength tab:
  - Create new workout templates, duplicate or archive existing ones, customize exercise order, default working/warm-up set counts, target rep ranges, and rest timer durations, and add custom exercises to any movement pattern.

### Phase 5 — `V0-05`: Hybrid Adherence Dashboard & Leg-Fatigue Guardrail
- **Today Command Center:**
  - Weekly Hybrid Adherence Ring (combining Health Connect runs + Room strength sessions, deduplicating app-written strength records) and multi-week consistency streak tracker.
  - **Hybrid Lower-Body Fatigue Guardrail:** Automatically flags if Heavy Squat / Heavy Deadlift (or high lower-body volume) was logged within the past `24–36 hours`, advising an easy walk-jog or `-5 BPM` recovery ceiling so leg soreness doesn't push runs into Zone 3.

---

## 4. Future Backlog (`v1+` — Locked Until Requested)
- Optional Firebase Auth + Cloud Firestore cross-device backup.
- Garmin `.fit` / Strava API v3 export & Google Sheets Cloud Function mirroring.
- Optional Wear OS companion if wrist rest-timer buzzes are ever desired.
