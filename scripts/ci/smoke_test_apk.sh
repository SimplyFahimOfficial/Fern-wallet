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

# Platform behaviour that only a running system shows (PR-09). Each step may only fail by crashing or
# hanging the app; none of them tries to read the screen.
crashed() {
  adb logcat -d -b crash > "$out/crash-$1.txt" || true
  if grep -q "Process: $pkg" "$out/crash-$1.txt" || grep -q "FATAL EXCEPTION" "$out/crash-$1.txt"; then
    echo "::error title=Smoke test::$pkg crashed during '$1'; see crash-$1.txt in the smoke-test artifact"
    grep -A 30 "FATAL EXCEPTION" "$out/crash-$1.txt" | head -n 60 || true
    exit 1
  fi
  if ! adb shell pidof "$pkg" > /dev/null; then
    echo "::error title=Smoke test::$pkg is not running after '$1'"
    exit 1
  fi
}

# 1. The system kills the app in the background and brings it back from the recents list: the saved
#    back stack and entry state are read, behind the lock if there is one.
adb logcat -c || true
adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell am kill "$pkg"
sleep 2
# FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY (0x00100000), as the recents list sets it.
adb shell am start -W -n "$activity" -f 0x00100000 | tee "$out/am-restart.txt"
sleep 8
crashed "restart after kill"

# 2. A window as wide as a tablet: with target SDK 36 the portrait lock stops applying from 600 dp,
#    and the app lays out as a centred column instead of stretching.
adb shell wm size 1600x2560 || true
adb shell wm density 320 || true
sleep 3
adb shell am start -W -n "$activity" || true
sleep 6
crashed "tablet-sized window"
adb shell wm size reset || true
adb shell wm density reset || true
sleep 2

# 3. The same entry points the app exports: the Add transaction action and the quick settings tile's
#    intent, as a widget or a shortcut sends them (a new launch, not a restore).
adb shell am start -W -a com.fernwallet.app.intent.action.ADD_TRANSACTION \
  --es add_transaction_type_extra EXPENSE -n "$activity" || true
sleep 5
crashed "add transaction intent"

echo "Smoke test passed: $pkg launched, survived a kill and a restart, a tablet-sized window and an exported intent."
