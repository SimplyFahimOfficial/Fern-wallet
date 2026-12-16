"""scripts/ci/smoke_test_apk.sh against a fake device (fake_adb.py), PR-13 review.

The emulator job is the real test; this one pins what the script asserts and how it leaves the device:
- landscape is asserted from the display's real rotation: reached on API 36 and up, not reached (and said so) below;
- the display, rotation, auto-rotate, font and animation settings are put back to what they were, on success, on a
  failed check and on a signal; a setting that did not exist is deleted again.
"""
import json
import os
import shutil
import signal
# Tests run this repository's script with fixed argument lists.
import subprocess  # nosec B404
import time
import unittest

from tests.helpers import ScriptTestCase

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASH = shutil.which("bash") or "/bin/bash"
PKG = "com.fernwallet.app"

# What a user's phone might look like before the test: custom values everywhere.
CUSTOM = {
    "system:accelerometer_rotation": "1",
    "system:user_rotation": "2",
    "system:font_scale": "1.3",
    "global:animator_duration_scale": "0.5",
}


class SmokeTestScriptTest(ScriptTestCase):
    def setUp(self):
        super().setUp()
        self.bin = os.path.join(self.tmp, "bin")
        os.makedirs(self.bin)
        shutil.copy(os.path.join(SCRIPTS, "tests", "fake_adb.py"), os.path.join(self.bin, "adb"))
        os.chmod(os.path.join(self.bin, "adb"), 0o755)
        self.state_path = os.path.join(self.tmp, "state.json")
        self.out = os.path.join(self.tmp, "out")

    def device(self, api=36, settings=None, **extra):
        state = {
            "package": PKG, "api": api, "installed": False, "settings": dict(CUSTOM if settings is None else settings),
            "physical_size": "1080x2400", "physical_density": "420",
            "size_override": None, "density_override": None,
        }
        state.update(extra)
        with open(self.state_path, "w", encoding="utf-8") as f:
            json.dump(state, f)
        return state

    def state(self):
        with open(self.state_path, encoding="utf-8") as f:
            return json.load(f)

    def env(self):
        return {**os.environ, "PATH": f"{self.bin}:{os.environ['PATH']}", "FAKE_ADB_STATE": self.state_path,
                "SMOKE_FAST": "1", "GITHUB_STEP_SUMMARY": self.summary_path}

    def run_script(self):
        return subprocess.run([BASH, os.path.join(SCRIPTS, "smoke_test_apk.sh"), "app.apk", PKG, self.out],
                              env=self.env(), cwd=self.tmp, capture_output=True, text=True, timeout=120,
                              check=False)  # nosec B603 # nosemgrep

    def assertRestored(self, before):
        after = self.state()
        self.assertEqual(after["settings"], before["settings"], "settings differ from before the test")
        self.assertEqual(after["size_override"], before["size_override"])
        self.assertEqual(after["density_override"], before["density_override"])

    def notes(self):
        with open(os.path.join(self.out, "notes.txt"), encoding="utf-8") as f:
            return f.read()

    # ---- orientation ----

    def test_api_36_asserts_that_the_display_really_rotated_to_landscape(self):
        before = self.device(api=36)
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("Landscape: verified on API 36", self.notes())
        self.assertNotIn("NOT exercised", self.notes())
        self.assertRestored(before)

    def test_api_36_fails_when_the_display_does_not_rotate(self):
        before = self.device(api=36, rotation_broken=True)
        result = self.run_script()
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("did not rotate to landscape on API 36", result.stdout)
        self.assertRestored(before)

    def test_below_api_36_the_portrait_lock_is_asserted_and_landscape_is_reported_as_not_exercised(self):
        before = self.device(api=34)
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("Landscape: NOT exercised on API 34", self.notes())
        with open(self.summary_path, encoding="utf-8") as summary:
            self.assertIn("NOT exercised on API 34", summary.read())
        self.assertRestored(before)

    def test_below_api_36_fails_when_the_lock_does_not_hold(self):
        before = self.device(api=34, lock_ignored=True)
        result = self.run_script()
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("portrait lock should hold", result.stdout)
        self.assertRestored(before)

    # ---- the device is left as it was ----

    def test_a_setting_that_did_not_exist_is_deleted_again(self):
        before = self.device(api=36, settings={"system:user_rotation": "0"})
        result = self.run_script()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        after = self.state()["settings"]
        self.assertNotIn("system:font_scale", after)
        self.assertNotIn("global:animator_duration_scale", after)
        self.assertNotIn("system:accelerometer_rotation", after)
        self.assertRestored(before)

    def test_a_display_override_that_existed_is_set_again_and_none_is_reset(self):
        before = self.device(api=36, size_override="1200x1900", density_override="300")
        self.assertEqual(self.run_script().returncode, 0)
        self.assertRestored(before)
        self.assertEqual(self.state()["size_override"], "1200x1900")

        before = self.device(api=36)
        self.assertEqual(self.run_script().returncode, 0)
        self.assertIsNone(self.state()["size_override"])
        self.assertRestored(before)

    def test_a_crash_in_a_later_step_still_restores_everything(self):
        # The fourth start is in the large font step: font and animations are already changed.
        before = self.device(api=36, crash_on_start=5)
        result = self.run_script()
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("crashed", result.stdout)
        self.assertRestored(before)

    def test_a_signal_during_a_step_restores_everything(self):
        before = self.device(api=36, block_after_font=True)
        proc = subprocess.Popen([BASH, os.path.join(SCRIPTS, "smoke_test_apk.sh"), "app.apk", PKG, self.out],
                                env=self.env(), cwd=self.tmp, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                text=True, start_new_session=True)  # nosec B603 # nosemgrep
        try:
            deadline = time.time() + 60
            while time.time() < deadline:
                try:
                    if self.state().get("blocked_once"):
                        break
                except (OSError, ValueError):
                    pass
                time.sleep(0.1)
            else:
                self.fail("the script never reached the font step")
            os.killpg(proc.pid, signal.SIGTERM)
            proc.communicate(timeout=60)
        finally:
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGKILL)
        self.assertNotEqual(proc.returncode, 0)
        self.assertRestored(before)


if __name__ == "__main__":
    unittest.main()
