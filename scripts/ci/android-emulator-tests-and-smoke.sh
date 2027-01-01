#!/usr/bin/env bash
set -Eeuo pipefail

readonly PACKAGE_ID="com.luma.remote.test"
readonly MAIN_ACTIVITY="com.luma.remote.MainActivity"
readonly OPTIMIZED_APK="android/app/build/outputs/apk/release/app-release.apk"
readonly LOG_DIR="build/diagnostics"
readonly LOG_FILE="$LOG_DIR/optimized-private-apk-smoke-logcat.txt"

collect_failure_logs() {
    local status="${1:-1}"
    local failed_command="${2:-unknown command}"
    local failed_line="${3:-unknown line}"

    trap - ERR
    mkdir -p "$LOG_DIR"
    {
        echo "Optimized APK smoke test failed."
        echo "Exit status: $status"
        echo "Command: $failed_command"
        echo "Line: $failed_line"
        echo
        echo "--- ADB devices ---"
        adb devices -l 2>&1 || true
        echo
        echo "--- Recent logcat ---"
        adb logcat -d -v threadtime -t 400 2>&1 || true
    } > "$LOG_FILE"

    echo "::group::Optimized APK smoke-test failure diagnostics"
    tail -n 250 "$LOG_FILE" || true
    echo "::endgroup::"
    exit "$status"
}

on_error() {
    local status=$?
    collect_failure_logs "$status" "$BASH_COMMAND" "$LINENO"
}
trap on_error ERR

# The Android Emulator Runner has already booted the API 35 emulator.
# Keep UI tests on the unshrunk Debug variant to avoid R8 cross-APK test issues.
./android/gradlew -p android connectedDebugAndroidTest

# Then replace the Debug target APK with the optimized Release variant.
# Both variants use the same test package ID and Gradle's default Debug certificate.
test -s "$OPTIMIZED_APK"
adb wait-for-device
install_output="$(adb install -r "$OPTIMIZED_APK" 2>&1)"
printf '%s\n' "$install_output"
grep -Fq "Success" <<< "$install_output"

adb shell am force-stop "$PACKAGE_ID"
launch_output="$(adb shell am start -W -n "$PACKAGE_ID/$MAIN_ACTIVITY" 2>&1 | tr -d '\r')"
printf '%s\n' "$launch_output"
grep -Fq "Status: ok" <<< "$launch_output"

sleep 2
process_id="$(adb shell pidof "$PACKAGE_ID" 2>/dev/null | tr -d '\r' | xargs || true)"
test -n "$process_id"
echo "Optimized private APK installed and launched successfully (PID $process_id)."
