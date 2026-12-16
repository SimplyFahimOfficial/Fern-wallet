#!/usr/bin/env bash
# Install an APK on the running emulator, launch it from the launcher, and fail if it
# crashes or is not running after a few seconds. Catches startup regressions that
# compilation cannot: R8/ProGuard rules, Hilt graph errors, manifest/merge problems.
#
# Usage: scripts/ci/smoke_test_apk.sh <apk> <application-id> [<output-dir>]
set -euo pipefail

apk="$1"
pkg="$2"
out="${3:-build/smoke-test}"
mkdir -p "$out"

# Test a fresh install. A copy left in a reused emulator snapshot is signed with another run's
# throwaway key, and `adb install -r` over it fails with INSTALL_FAILED_UPDATE_INCOMPATIBLE.
if adb shell pm list packages "$pkg" 2>/dev/null | tr -d '\r' | grep -qx "package:$pkg"; then
  echo "Removing previously installed $pkg"
  adb uninstall "$pkg" > /dev/null || true
fi

echo "Installing $apk"
adb install "$apk"

adb logcat -c || true
activity="$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER "$pkg" | tail -n 1 | tr -d '\r')"
if [[ "$activity" != "$pkg/"* ]]; then
  echo "::error title=Smoke test::No launcher activity found for $pkg (got: $activity)"
  exit 1
fi

echo "Launching $activity"
adb shell am start -W -n "$activity" | tee "$out/am-start.txt"
if ! grep -q "Status: ok" "$out/am-start.txt"; then
  echo "::error title=Smoke test::'am start' did not report Status: ok"
  adb logcat -d > "$out/logcat.txt" || true
  exit 1
fi

# Give the first screen time to compose and background work (WorkManager, exchange rates) to start.
sleep 15

adb logcat -d > "$out/logcat.txt" || true
adb logcat -d -b crash > "$out/crash.txt" || true
adb shell dumpsys activity activities > "$out/activities.txt" || true

if grep -q "Process: $pkg" "$out/crash.txt" || grep -q "FATAL EXCEPTION.*" "$out/crash.txt"; then
  echo "::error title=Smoke test::$pkg crashed after launch; see crash.txt in the smoke-test artifact"
  grep -A 30 "FATAL EXCEPTION" "$out/crash.txt" | head -n 60 || true
  exit 1
fi
if grep -q "ANR in $pkg" "$out/logcat.txt"; then
  echo "::error title=Smoke test::$pkg is not responding (ANR) after launch"
  exit 1
fi
if ! adb shell pidof "$pkg" > /dev/null; then
  echo "::error title=Smoke test::$pkg is not running 15 s after launch"
  exit 1
fi

# Platform behaviour that only a running system shows (PR-09). Every step runs its adb commands through
# adb_sh (a command that fails fails the smoke test, it is never ignored) and ends in check_step, which
# fails on a crash, an ANR or a dead process. None of the steps tries to read the screen.
fail() {
  echo "::error title=Smoke test::$1"
  exit 1
}

# adb_sh <label> <shell command...>: runs it on the device, fails on a non-zero status, and leaves the
# output in ADB_OUT (not on stdout: a failure is reported from here, in the caller's shell).
ADB_OUT=""
adb_sh() {
  local label="$1"
  shift
  local result
  result="$(adb shell "$* ; echo __rc=\$?" 2>&1 | tr -d '\r')"
  printf '== %s: %s\n%s\n' "$label" "$*" "$result" >> "$out/commands.txt"
  grep -q '^__rc=0$' <<< "$result" || fail "'$label' failed: $* -> $(tail -n 3 <<< "$result" | tr '\n' ' ')"
  ADB_OUT="$(sed '/^__rc=/d' <<< "$result")"
}

# start_activity <label> <am start arguments...>: 'am start' exits 0 even when it did not start anything.
start_activity() {
  local label="$1"
  shift
  adb_sh "$label" am start -W "$@"
  local result="$ADB_OUT"
  printf '%s\n' "$result" > "$out/am-$(tr ' ' '-' <<< "$label").txt"
  grep -q "Status: ok" <<< "$result" || fail "'$label': 'am start' did not report Status: ok: $result"
  if grep -qi "^Error" <<< "$result"; then fail "'$label': am start reported an error: $result"; fi
}

# check_step <label>: the app is alive, did not crash and did not stop responding since the step began.
check_step() {
  local label="$1" slug
  slug="$(tr ' ' '-' <<< "$label")"
  adb logcat -d -b crash > "$out/crash-$slug.txt" || fail "'$label': could not read the crash log"
  adb logcat -d > "$out/logcat-$slug.txt" || fail "'$label': could not read the log"
  if grep -q "Process: $pkg" "$out/crash-$slug.txt" || grep -q "FATAL EXCEPTION" "$out/crash-$slug.txt"; then
    grep -A 30 "FATAL EXCEPTION" "$out/crash-$slug.txt" | head -n 60 || true
    fail "$pkg crashed during '$label'; see crash-$slug.txt in the smoke-test artifact"
  fi
  if grep -qE "ANR in $pkg|Input dispatching timed out .*$pkg" "$out/logcat-$slug.txt"; then
    fail "$pkg stopped responding (ANR) during '$label'; see logcat-$slug.txt in the smoke-test artifact"
  fi
  adb shell pidof "$pkg" > /dev/null || fail "$pkg is not running after '$label'"
}

# 1. The system kills the app in the background and brings it back from the recents list: the saved
#    back stack and entry state are read, behind the lock if there is one.
adb logcat -c || fail "could not clear the log"
adb_sh "go home" input keyevent KEYCODE_HOME
sleep 3
adb_sh "kill the background process" am kill "$pkg"
sleep 2
# FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY (0x00100000), as the recents list sets it.
start_activity "restart after kill" -n "$activity" -f 0x00100000
sleep 8
check_step "restart after kill"

# 2. A window as wide as a tablet: with target SDK 36 the portrait lock stops applying from 600 dp,
#    and the app lays out as a centred column instead of stretching. Always put the display back.
restore_display() {
  adb shell wm size reset > /dev/null 2>&1 || true
  adb shell wm density reset > /dev/null 2>&1 || true
  adb shell settings put system user_rotation 0 > /dev/null 2>&1 || true
  adb shell settings put system font_scale 1.0 > /dev/null 2>&1 || true
  adb shell settings put global animator_duration_scale 1.0 > /dev/null 2>&1 || true
}
trap restore_display EXIT
adb logcat -c || fail "could not clear the log"
adb_sh "tablet size" wm size 1600x2560
adb_sh "tablet density" wm density 320
adb_sh "read the display" "wm size; wm density"
# The effective values: an "Override" line wins over the "Physical" one. The width is the shorter side
# in pixels, so the check holds in either orientation; dp = px * 160 / density.
display_value() { sed -n "s/^$1: //p" <<< "$ADB_OUT" | tail -n 1; }
size="$(display_value "Override size")"; size="${size:-$(display_value "Physical size")}"
density="$(display_value "Override density")"; density="${density:-$(display_value "Physical density")}"
display_says="$(tr '\n' ' ' <<< "$ADB_OUT")"
[[ "$size" =~ ^([0-9]+)x([0-9]+)$ ]] || fail "could not read the display size; 'wm size; wm density' says: $display_says"
width_px=$(( BASH_REMATCH[1] < BASH_REMATCH[2] ? BASH_REMATCH[1] : BASH_REMATCH[2] ))
[[ "$density" =~ ^[0-9]+$ && "$density" -gt 0 ]] || fail "could not read the display density; 'wm size; wm density' says: $display_says"
width_dp=$(( width_px * 160 / density ))
[ "$width_dp" -ge 600 ] || fail "the window is $width_dp dp wide ($size at $density dpi), not a tablet (>= 600 dp); 'wm size; wm density' says: $display_says"
sleep 3
start_activity "tablet-sized window" -n "$activity"
sleep 6
check_step "tablet-sized window"
# Landscape: on a tablet-sized window the orientation lock no longer applies, so the activity is recreated
# in landscape and must restore its state. user_rotation 1 is landscape; auto-rotate off pins it.
adb logcat -c || fail "could not clear the log"
adb_sh "auto-rotate off" settings put system accelerometer_rotation 0
adb_sh "landscape" settings put system user_rotation 1
sleep 6
check_step "landscape on a tablet-sized window"
adb_sh "portrait" settings put system user_rotation 0
sleep 4
check_step "back to portrait"
adb_sh "display size reset" wm size reset
adb_sh "display density reset" wm density reset
sleep 2

# 3. The largest system font and "remove animations" (animator scale 0): the app has to start, lay out and
#    survive a restart with both. Reset by the trap above.
adb logcat -c || fail "could not clear the log"
adb_sh "largest font" settings put system font_scale 2.0
adb_sh "animations off" settings put global animator_duration_scale 0
start_activity "large font, animations off" -n "$activity"
sleep 6
adb_sh "go home" input keyevent KEYCODE_HOME
sleep 2
adb_sh "kill the background process" am kill "$pkg"
sleep 2
start_activity "restart with large font" -n "$activity" -f 0x00100000
sleep 6
check_step "large font and animations off"
adb_sh "font reset" settings put system font_scale 1.0
adb_sh "animations reset" settings put global animator_duration_scale 1.0

# 4. The entry point the app exports: the Add transaction action, as a widget or a shortcut sends it
#    (a new launch, not a restore).
adb logcat -c || fail "could not clear the log"
start_activity "add transaction intent" -a com.fernwallet.app.intent.action.ADD_TRANSACTION \
  --es add_transaction_type_extra EXPENSE -n "$activity"
sleep 5
check_step "add transaction intent"

echo "Smoke test passed: $pkg launched, survived a kill and a restart, a tablet-sized window in portrait and landscape, the largest font with animations off, and an exported intent."
