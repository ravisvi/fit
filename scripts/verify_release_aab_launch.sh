#!/usr/bin/env bash
# Verifies that the signed release AAB installs and cold-launches MainActivity cleanly on ART
# without crashing before allowing CI to publish to Google Play.

set -euo pipefail

readonly PACKAGE_NAME="com.ravi.simplyfit"
readonly LAUNCH_COMPONENT="com.ravi.simplyfit/com.ravi.fit.MainActivity"
readonly AAB_PATH="${SIMPLYFIT_AAB_PATH:-app/build/outputs/bundle/release/app-release.aab}"
readonly BUNDLETOOL_VERSION="1.18.1"
readonly BUNDLETOOL_URL="https://github.com/google/bundletool/releases/download/${BUNDLETOOL_VERSION}/bundletool-all-${BUNDLETOOL_VERSION}.jar"
readonly LAUNCH_SETTLE_SECONDS=8
readonly WORK_DIR="${RUNNER_TEMP:-/tmp}/simplyfit-aab-smoke"

if [ ! -f "$AAB_PATH" ]; then
  echo "::error::Release AAB not found at $AAB_PATH"
  exit 1
fi

mkdir -p "$WORK_DIR"
trap 'rm -rf "$WORK_DIR"' EXIT
BUNDLETOOL_JAR="$WORK_DIR/bundletool-all-${BUNDLETOOL_VERSION}.jar"
APKS_PATH="$WORK_DIR/app-release-universal.apks"

if [ ! -f "$BUNDLETOOL_JAR" ]; then
  echo "Downloading bundletool ${BUNDLETOOL_VERSION}..."
  curl -fsSL "$BUNDLETOOL_URL" -o "$BUNDLETOOL_JAR"
fi

rm -f "$APKS_PATH"
BUILD_ARGS=(
  --bundle="$AAB_PATH"
  --output="$APKS_PATH"
  --mode=universal
)

if [ -n "${SIMPLYFIT_UPLOAD_STORE_FILE:-}" ] && [ -f "${SIMPLYFIT_UPLOAD_STORE_FILE}" ]; then
  TRIMMED_ALIAS="$(printf '%s' "${SIMPLYFIT_UPLOAD_KEY_ALIAS:-}" | tr -d '\r\n' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"
  KS_PASS_FILE="$WORK_DIR/ks.pass"
  KEY_PASS_FILE="$WORK_DIR/key.pass"
  printf '%s' "${SIMPLYFIT_UPLOAD_STORE_PASSWORD:-}" > "$KS_PASS_FILE"
  printf '%s' "${SIMPLYFIT_UPLOAD_KEY_PASSWORD:-}" > "$KEY_PASS_FILE"
  chmod 600 "$KS_PASS_FILE" "$KEY_PASS_FILE"
  BUILD_ARGS+=(
    --ks="$SIMPLYFIT_UPLOAD_STORE_FILE"
    --ks-pass="file:$KS_PASS_FILE"
    --ks-key-alias="$TRIMMED_ALIAS"
    --key-pass="file:$KEY_PASS_FILE"
  )
fi

echo "Extracting universal APK from $AAB_PATH..."
java -jar "$BUNDLETOOL_JAR" build-apks "${BUILD_ARGS[@]}"

echo "Installing release APK onto emulator..."
adb uninstall "$PACKAGE_NAME" >/dev/null 2>&1 || true
java -jar "$BUNDLETOOL_JAR" install-apks --apks="$APKS_PATH"

echo "Launching $LAUNCH_COMPONENT and monitoring ART crash buffer for ${LAUNCH_SETTLE_SECONDS}s..."
adb logcat -c
adb shell am start -W -n "$LAUNCH_COMPONENT"
sleep "$LAUNCH_SETTLE_SECONDS"

CRASH_LOG="$(adb logcat -d -b crash || true)"
APP_PID="$(adb shell pidof "$PACKAGE_NAME" | tr -d '\r\n' || true)"

if printf '%s' "$CRASH_LOG" | grep -q "Process: ${PACKAGE_NAME}"; then
  echo "::error::Release AAB crashed on launch (${PACKAGE_NAME})! Blocking Google Play upload."
  printf '%s\n' "$CRASH_LOG"
  exit 1
fi

if [ -z "$APP_PID" ]; then
  echo "::error::${PACKAGE_NAME} process is not running after launch! Blocking Google Play upload."
  printf '%s\n' "$CRASH_LOG"
  adb logcat -d | grep -E "AndroidRuntime|${PACKAGE_NAME}" | tail -n 80 || true
  exit 1
fi

echo "Release AAB launch smoke test PASSED (${PACKAGE_NAME} alive at PID ${APP_PID}, zero crashes)."
rm -rf "$WORK_DIR"
