# SimplyFit Privacy Policy

**Application:** SimplyFit (`com.ravi.simplyfit`) — Android Phone (`:app`) & Wear OS Companion (`:wear`)  
**Last Updated:** December 2026

SimplyFit is a private, local-first hybrid running and strength training tracker built for Android and Wear OS. Your training and biometric data stays on your devices and is never sold, shared with advertisers, or uploaded to a SimplyFit backend server.

---

## 1. Health Connect Data Accessed (`:app`)

With your explicit runtime permission in Android **Health Connect**, SimplyFit accesses only the minimum records required for hybrid running and strength analytics:

- **Read Permissions:**
  - `READ_EXERCISE` — Identifies completed running and workout sessions synced from Fitbit / Health Connect.
  - `READ_HEART_RATE` — Computes Zone 2 time-in-zone, Cardiac Drift (`Pa:HR %`), and Efficiency Factor (`Speed ÷ HR`).
  - `READ_DISTANCE` & `READ_SPEED` — Calculates pace, per-kilometer splits, and run-vs-walk durability.
  - `READ_STEPS` & `READ_ELEVATION_GAINED` — Enriches split cadence and elevation metrics.
- **Write Permissions:**
  - `WRITE_EXERCISE` — Saves completed strength and timed-circuit sessions logged in SimplyFit to Health Connect.
  - `WRITE_HEART_RATE` — Optionally writes heart-rate samples captured during active strength sessions when paired with the SimplyFit Wear OS companion.

Health Connect data is processed strictly on-device in a local Room SQLite database (`android:allowBackup="false"`). SimplyFit never transfers Health Connect records to third-party analytics or ad networks.

---

## 2. Wear OS Body Sensors & Local Data Layer (`:wear`)

- **Permission:** `BODY_SENSORS`
- **Purpose:** Streams live heart rate via Wear Health Services (`MeasureClient`) **exclusively during active Strength / Timed-Circuit workouts** over the local Google Play Services Wearable Data Layer (`MessageClient` / `DataClient`) to your paired phone running SimplyFit.
- **Zero Background Tracking:** The Wear OS companion does not track outdoor runs or transmit sensor data off your paired watch/phone pair.

---

## 3. Optional User-Initiated External Features

SimplyFit operates 100% offline by default. Two optional features make outbound HTTPS requests **only when you explicitly configure a credential and trigger the action**:

1. **AI Performance Coach (`generativelanguage.googleapis.com`):**
   - Requires your own Gemini API key (stored encrypted on-device via hardware-backed `AndroidKeyStore` `AES/GCM/NoPadding` inside `noBackupFilesDir`).
   - Sends only the workout summary / coaching prompt for the debrief or follow-up you tap.
2. **In-App Feedback & Bug Reporter (`api.github.com`):**
   - Requires your own GitHub Personal Access Token (stored encrypted via `AndroidKeyStore`).
   - Submits only the notes, sanitized diagnostic metadata (credentials stripped), and opt-in screenshot you explicitly attach.

---

## 4. Data Retention, Deletion & Contact

- **On-Device Control:** All local workout logs, preferences, and encrypted keys can be deleted at any time by clearing SimplyFit's app storage or uninstalling the app. Health Connect records can be revoked or deleted at any time in Android **Settings > Health Connect**.
- **Contact:** For privacy questions or issue reports, contact the developer at [github.com/ravisvi/fit/issues](https://github.com/ravisvi/fit/issues).
