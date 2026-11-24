# Product Requirements Document (PRD) — Personal Android + Wear OS Hybrid Fitness App

> **Status:** Pre-Implementation (`v0` Active Scope)  
> **Target Hardware:** Google Pixel Phone + Pixel Watch 3  
> **Dev Environment:** Apple Silicon MacBook Air (macOS), Android Studio, `adb` (`/opt/homebrew/bin/adb`)

---

## 1. Vision & Problem Statement

This is a personal, single-user Android + Wear OS fitness platform engineered to solve two coupled problems:

### Problem A — The Workflow Gap (Audio vs. Telemetry Duplication)
Listening to Nike Run Club (NRC) Guided Runs on a Pixel phone while simultaneously tracking heart rate and GPS on a Pixel Watch forces two parallel fitness apps to run side by side, producing duplicate workout entries and fragmented health data.

**Solution:** Establish a single unified architecture where:
- **NRC runs strictly as an audio player** (with Health Connect / workout sync disabled).
- **This app** owns live watch telemetry, watch-only haptic Zone 2 pacing, and (starting in `v1`) serves as the **single source of truth** writing workout records to Android Health Connect.

### Problem B — The Adherence & Hybrid Training Gap
Rebuilding training consistency from ~1 workout/week up to 5–6 days/week requires balancing two competing demands:
1. Progressing smoothly from **Zone 2 run-walks** to **continuous 10 km Zone 2 runs**.
2. Maintaining **3 strength sessions/week** without accumulated lower-body soreness pushing aerobic running heart rate into Zone 3–4.

**Solution:** Gate feature complexity behind actual training milestones (`v0 → v1 → v2`) so the software stays zero-friction early on and unlocks deeper tracking, strength templates, and fatigue analytics only as training volume earns them.

---

## 2. Technology Stack

| Layer | Technologies | Target Milestone |
| :--- | :--- | :--- |
| **Core Language & Async** | 100% Native Kotlin, Kotlin Coroutines, `StateFlow` | `v0+` |
| **Wear OS UI** | Wear Compose Material 3 (`:wear` / `:app`) | `v0+` |
| **Watch Sensors & Lifecycle** | Wear OS Health Services (`ExerciseClient` with `ExerciseType.RUNNING`), `LifecycleService` foreground service, `OngoingActivity`, low-bit burn-in-safe Ambient Mode | `v0+` |
| **Watch Alerts & Persistence** | `VibrationEffect` (haptics only — zero audio focus), Jetpack DataStore | `v0+` |
| **Mobile UI** | Jetpack Compose Material 3 (`:mobile`) | `v1+` |
| **Watch-to-Phone Sync & Buffer** | Local Room buffer (1 Hz watch telemetry), Wear Data Layer (`MessageClient` + `ChannelClient`), `kotlinx.serialization` | `v1+` |
| **Health & Cloud** | Android Health Connect SDK, Firebase Auth (single-user), Cloud Firestore (offline persistence enabled) | `v1+` |
| **Analytics, Export & Ops** | Vico Compose charts, Garmin FIT SDK, Ktor (Strava API v3), Cloud Storage, Firebase Cloud Functions (Google Sheets mirroring), Firebase Crashlytics | `v2` |

---

## 3. Milestone-Gated Roadmap (`v0 → v1 → v2`)

### Milestone Overview

| Version | Codename | Active Weeks | Training Goal | Unlock Gate for Next Version | Scope |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`v0`** *(ACTIVE)* | **The Zero-Friction Restart** | Weeks 1–3 | 3 sessions/week (1–2 × 20–25 min Zone 2 run-walks + 2 strength sessions) | 3 consecutive weeks at 3+ sessions/week | Wear OS only (`:wear` or `:app`) |
| **`v1`** *(FUTURE)* | **The Hybrid Rhythm** | Weeks 4–8 | 4–5 days/week (2–3 runs building to 5–7 km continuous + 2–3 strength sessions) | 35–40 min continuous Zone 2 jog | Wear OS + `:mobile` + Health Connect + Firebase |
| **`v2`** *(FUTURE)* | **The 10K Aerobic Engine** | Weeks 9–14+ | 5–6 days/week; Saturday long run scaled to 10 km continuous Zone 2 with <5% cardiac drift | — | Analytics, fatigue guardrails, FIT/Strava/Sheets |

---

## 4. `v0` — The Zero-Friction Restart [ACTIVE SCOPE]

- **Module Scope:** Wear OS only (`:wear` or `:app`).
- **Training Goal (Weeks 1–3):** 3 sessions/week (1–2 × 20–25 min Zone 2 run-walks + 2 strength sessions).
- **Gate to Unlock `v1`:** 3 consecutive weeks hitting 3+ sessions/week.

### `v0` Functional Requirements

| ID | Priority | Feature | Detailed Specification |
| :--- | :---: | :--- | :--- |
| **`V0-01`** | P0 | **Exercise Session Service** | Start and stop a running session via Wear OS Health Services `ExerciseClient` (`ExerciseType.RUNNING`), collecting live `HEART_RATE_BPM` and elapsed time inside a `LifecycleService` foreground service. |
| **`V0-02`** | P0 | **Single-Screen Live Pacer UI** | 1-screen Wear Compose Material 3 UI displaying: large live BPM readout, elapsed time, current pacing state (`WARMUP`, `JOG`, `WALK`), and a color-coded background (**Blue** = below floor, **Green** = in Zone 2, **Amber/Red** = above ceiling). |
| **`V0-03`** | P0 | **Zone 2 Settings & Warm-Up** | Watch settings screen persisted via Jetpack DataStore for configuring Zone 2 floor BPM, Zone 2 ceiling BPM, and an optional 3-minute walk warm-up timer. |
| **`V0-04`** | P0 | **Debounced Haptic Pacer** | Pure `VibrationEffect` haptic cue engine with hysteresis/debouncing:<br>• **Walk cue:** Fire a distinct long-pulse "Walk" buzz **only** if HR remains above ceiling for `> 5` consecutive seconds.<br>• **Jog cue:** Fire a gentle double-tap "Jog" cue once HR drops `10–15 bpm` below the ceiling. |
| **`V0-05`** | P0 | **Ongoing Activity & Ambient Mode** | Expose an `OngoingActivity` status chip on the watch face/launcher while active, plus a low-bit, burn-in-safe Ambient Mode layout so live pacing stays glanceable without draining battery or risking OLED burn-in. |
| **`V0-06`** | P1 | **Cadence-Lock Sanity Warning** | Non-intrusive warning indicator when optical HR exhibits likely cadence lock or sensor glitch: HR spikes `> 20 bpm` in `< 3 s` or tracks step cadence within `±2 bpm` for `15+` consecutive seconds. |

### `v0` Strict Guardrails
1. **Wear OS Module Only:** All code lives strictly inside the Wear OS module (`:wear` or `:app`).
2. **No Future-Milestone Code:** Do **not** create `:mobile`, `:shared`, Firebase, Room, Health Connect, Strava, Vico, FIT SDK, or Cloud Functions code during `v0`.
3. **Zero Audio Focus:** Do **not** request Android audio focus or play audio cues anywhere. All pacing feedback must be watch-only haptics (`VibrationEffect`) so NRC Guided Run audio on the Pixel phone plays completely uninterrupted.

---

## 5. `v1` — The Hybrid Rhythm [FUTURE — LOCKED]

- **Target Window:** Weeks 4–8 (unlocked after 3 consecutive weeks of 3+ sessions/week).
- **Training Goal:** 4–5 days/week (2–3 runs building to continuous 5–7 km + 2–3 strength sessions).
- **Gate to Unlock `v2`:** Complete a 35–40 minute continuous Zone 2 jog.

### `v1` Planned Capabilities

#### 5.1 Watch-to-Phone Telemetry & Lossless Sync
- Local **Room** buffer on the watch capturing **1 Hz** HR, GPS, pace, and cadence samples.
- Live telemetry ticks streamed to `:mobile` via Wear Data Layer `MessageClient`.
- Lossless post-run bulk transfer to `:mobile` via Wear Data Layer `ChannelClient` (serialized with `kotlinx.serialization`).

#### 5.2 Single Source of Truth in Android Health Connect
- `:mobile` writes completed workouts directly to Android Health Connect:
  - `EXERCISE_TYPE_RUNNING` including full GPS route and HR time series.
  - `EXERCISE_TYPE_STRENGTH_TRAINING` for logged strength workouts.
- 1-tap **NRC Launcher Intent** (`com.nike.plusgps`) inside `:mobile` to launch Guided Runs effortlessly before starting a session.

#### 5.3 Dual-Mode Strength Tracker (Firebase Auth + Offline Cloud Firestore)
- Single-user Firebase Auth + Cloud Firestore with offline persistence.
- Fast logging UX:
  - 1-tap ramping set confirmation with `+5` / `-5 lb` adjusters, RIR tag, and live **Epley 1RM** calculation.
  - Watch rest-timer haptics triggered via `MessageClient`.
  - Weekly adherence ring summarizing running + strength progress.
- Pre-seeded with 4 personal workout templates:

1. **Heavy Benchpress Based**
   - Bench Press (ramping sets)
   - RDLs / Single-Leg RDLs
   - Face Pulls
   - Dips / Single-Arm Pulldowns
   - Leg Raises
2. **Heavy Squat Based**
   - Squat (ramping sets + Epley 1RM calculator)
   - Assisted Pull-ups
   - Face Pulls
   - Bulgarian Split Squats
   - Hollow Body Hold
3. **Heavy Deadlift Based**
   - Deadlift / RDLs
   - Overhead Press
   - Seated Cable / DB Rows
   - Dips
   - Farmer's Carries
4. **Home Full Body (Timed Circuit)**
   - **Main Circuit:** 45s work / 30s jump rope / 90s rest × 3 rounds:
     - Pull-up + Negatives
     - Goblet Squats
     - Neutral Grip Press
     - Kickstand RDLs
     - DB Floor Press
   - **Core Finisher:** 20s work / 10s rest × 2 rounds:
     - Hanging Knee Raises
     - Weighted Russian Twists
     - Plank Reach Outs
     - Hollow Body Hold
   - **Watch Integration:** Sends phase transition buzzes to the Pixel Watch via `MessageClient`.

---

## 6. `v2` — The 10K Aerobic Engine [FUTURE — LOCKED]

- **Target Window:** Weeks 9–14+ (unlocked after completing a 35–40 min continuous Zone 2 jog).
- **Training Goal:** 5–6 days/week, scaling the Saturday long run to a continuous **10 km in Zone 2** with **< 5% cardiac drift**.

### `v2` Planned Capabilities
- **Cardiac Drift Analytics:** Post-run first-half vs. second-half Speed/HR aerobic decoupling analysis rendered with **Vico Compose** charts.
- **Hybrid Fatigue Guardrail:** Cross-references strength logs with upcoming runs; suggests a recovery HR ceiling if a **Heavy Squat** or **Heavy Deadlift** session was logged within the previous **24–36 hours**.
- **External Export & Archival:**
  - `.fit` file generation via the **Garmin FIT SDK**.
  - Automatic upload to **Strava API v3** (via **Ktor**) and backup to **Cloud Storage**.
  - **Firebase Cloud Functions** mirroring completed workouts to the user's personal Google Sheet.
- **Longitudinal Hybrid Trends:** 1RM progression vs. weekly aerobic volume charts.
- **Stability Monitoring:** Firebase Crashlytics integration.
