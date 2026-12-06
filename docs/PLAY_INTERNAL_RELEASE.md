# SimplyFit Private Google Play Internal Testing Release Runbook

SimplyFit (`com.ravi.simplyfit`) ships both the **Pixel phone app (`:app`)** and **Pixel Watch 3 companion (`:wear`)** under the same `applicationId` so Play Services Wearable (`MessageClient` / `DataClient` under `/simplyfit/strength`) pairs phone and watch securely. Every push to `main` (ignoring doc-only edits) builds signed release bundles and delivers them over-the-air via **Google Play Internal Testing** (`internal` + `wear:internal`) while keeping the app **100% private** (never promoted to Production).

---

## Versioning & Signing Architecture

- **Shared Upload Certificate:** Both `:app` and `:wear` sign `release` builds with the identical upload key, enrolled in **Google Play App Signing**.
- **Disjoint Monotonic Version Codes:** Google Play rejects duplicate `versionCode` values across tracks for the same `applicationId`.
  - Local defaults: `:app = 2`, `:wear = 3` (verified non-colliding at Gradle configuration time).
  - CI (`.github/workflows/play-internal.yml`): `:app = 10 + run_number * 2` (even), `:wear = 11 + run_number * 2` (odd).
- **Zero-Secret Release Bundles:** `app/build.gradle.kts` explicitly sets `DEFAULT_GEMINI_API_KEY = ""` and `DEFAULT_GITHUB_FEEDBACK_TOKEN = ""` in `buildTypes.release` so developer `local.properties` values can never compile into Play Console `.aab` bundles.

---

## 1. Create the Shared Upload Keystore (One-Time, Outside Git)

Generate a single PKCS12/JKS upload keystore outside the repository (`.gitignore` also blocks `*.jks`, `*.keystore`, `*.p12`, and `keystore.properties`):

```bash
mkdir -p ~/.android-keystores
keytool -genkeypair -v \
  -keystore ~/.android-keystores/simplyfit-upload.jks \
  -storetype PKCS12 \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias simplyfit-upload
```

*(Optional local release test)* Create gitignored `keystore.properties` at the repo root if you want local `./gradlew :app:bundleRelease :wear:bundleRelease` to sign:

```properties
SIMPLYFIT_UPLOAD_STORE_FILE=/Users/<you>/.android-keystores/simplyfit-upload.jks
SIMPLYFIT_UPLOAD_STORE_PASSWORD=<store-password>
SIMPLYFIT_UPLOAD_KEY_ALIAS=simplyfit-upload
SIMPLYFIT_UPLOAD_KEY_PASSWORD=<key-password>
```

---

## 2. Configure Google Play Console (One-Time)

1. **Create App:** In Play Console, create `SimplyFit` (`com.ravi.simplyfit`) and opt into **Play App Signing** (Google manages the app signing key; your local `.jks` is the upload key).
2. **Enable Wear OS Form Factor:** Go to **Test and release > Setup > Advanced settings > Form factors**, add **Wear OS**, and opt into Wear OS release tracks.
3. **Complete App Content Declarations:**
   - **Privacy Policy URL:** `https://github.com/ravisvi/fit/blob/main/docs/PRIVACY_POLICY.md`
   - **Health Apps Declaration:** Declare **Activity and Fitness** usage matching Health Connect (`READ_EXERCISE`, `READ_HEART_RATE`, `READ_DISTANCE`, `READ_SPEED`, `READ_STEPS`, `READ_ELEVATION_GAINED`, `WRITE_EXERCISE`, `WRITE_HEART_RATE`) and Wear OS `BODY_SENSORS` (strength-only live HR).
   - **Data Safety:** Declare on-device storage, zero ads/analytics, and user-initiated-only external calls (Gemini AI Coach / GitHub feedback).
4. **Initial Manual `.aab` Upload (API Prerequisite):**
   - Trigger `.github/workflows/play-internal.yml` once (before adding `PLAY_SERVICE_ACCOUNT_JSON`) or run `./gradlew :app:bundleRelease :wear:bundleRelease` locally with `keystore.properties`.
   - Download the signed `app-release.aab` and `wear-release.aab` from the workflow artifact.
   - Manually upload `app-release.aab` to **Internal testing** (`internal`) and `wear-release.aab` to **Wear OS > Internal testing** (`wear:internal`) so Google Play initializes both tracks for API edits.

---

## 3. Exit Play `Draft` State Without Publishing Publicly

Google Play rejects automated API uploads with `status: completed` while an app remains in **`Draft`** state. To unlock fully automatic `completed` Internal Testing OTA updates while keeping SimplyFit **100% private**:

1. While still in `Draft` state, you can run `play-internal.yml` manually via **Actions > Play Internal Testing Release > Run workflow** with `release_status = draft`.
2. Perform a **one-time private Closed Testing (Alpha)** publish (`internal` / Closed testing -> **Add testers** using an email list containing **only your own Google account**, never sharing the opt-in link publicly, and **never creating a Production release**).
3. Once Play approves that private Closed Testing release and the app exits `Draft` state, every subsequent push to `main` automatically publishes `status: completed` builds to `internal` and `wear:internal` within minutes. *(Never promote any release to Production.)*

---

## 4. Provision Service Account & GitHub Secrets

1. In Google Cloud Console (linked to your Play Console account), enable **Google Play Android Developer API** (`androidpublisher.googleapis.com`).
2. Create a **Service Account** and download its JSON key (store temporarily outside Git; delete local copies once uploaded to GitHub Secrets).
3. In Play Console **Users and permissions**, invite the service account email and grant **Release manager** (or **Release to testing tracks**) permission on **SimplyFit**.
4. Add these 5 **GitHub Actions Repository Secrets** (`Settings > Secrets and variables > Actions`):
   - `SIMPLYFIT_UPLOAD_KEYSTORE_BASE64`: output of `base64 -i ~/.android-keystores/simplyfit-upload.jks`
   - `SIMPLYFIT_UPLOAD_STORE_PASSWORD`: upload keystore password
   - `SIMPLYFIT_UPLOAD_KEY_ALIAS`: upload key alias (e.g., `simplyfit-upload`)
   - `SIMPLYFIT_UPLOAD_KEY_PASSWORD`: upload key password
   - `PLAY_SERVICE_ACCOUNT_JSON`: raw JSON text of the Play service-account key

5. On your Pixel phone and Pixel Watch 3, opt your owner Google account into the Internal Testing link once; subsequent updates arrive automatically via Google Play.
