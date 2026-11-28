#!/usr/bin/env bash
# Copy Room database (fit_database.db*) and DataStore settings from legacy `com.ravi.fit`
# to `com.ravi.simplyfit` on a USB-connected debug Pixel phone.
#
# Prerequisites:
#   1. Both debug builds (`com.ravi.fit` and `com.ravi.simplyfit`) are installed on the phone.
#   2. USB debugging is authorized (`adb devices` shows your Pixel).
#   3. Run this ONLY when you explicitly want to migrate on-device workout history.
#
# Note: Hardware-backed AndroidKeyStore API keys are UID-bound and cannot be copied across
# applicationIds. Re-enter your Gemini API key in SimplyFit Settings (or use local.properties).

set -euo pipefail

OLD_PKG="com.ravi.fit"
NEW_PKG="com.ravi.simplyfit"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo "Checking connected Android device..."
adb get-state >/dev/null

echo "Force-stopping both apps to flush SQLite WAL safely..."
adb shell am force-stop "$OLD_PKG"
adb shell am force-stop "$NEW_PKG"

echo "Exporting Room database and DataStore from $OLD_PKG..."
adb exec-out run-as "$OLD_PKG" tar -cf - databases files/datastore 2>/dev/null > "$TMP_DIR/backup.tar"
if [[ ! -s "$TMP_DIR/backup.tar" ]]; then
  echo "ERROR: Export archive is empty. Confirm $OLD_PKG is a debuggable install with data." >&2
  exit 1
fi

echo "Importing Room database and DataStore into $NEW_PKG..."
adb shell run-as "$NEW_PKG" mkdir -p databases files/datastore
adb shell run-as "$NEW_PKG" tar -xf - < "$TMP_DIR/backup.tar"

echo "Verifying copied files in $NEW_PKG..."
adb shell run-as "$NEW_PKG" ls -la databases files/datastore
echo "Migration complete! Launch SimplyFit ($NEW_PKG) and re-grant Health Connect permissions if prompted."
