import json
import os
import stat
import unittest

import check_apk_policy
from tests.helpers import ScriptTestCase

NS = "http://schemas.android.com/apk/res/android:"


def attr(name: str, value: str, resource_id: str = "0x01010003", raw: bool = True) -> str:
    if raw:
        return f'A: {NS}{name}({resource_id})="{value}" (Raw: "{value}")'
    return f"A: {NS}{name}({resource_id})={value}"


def element(depth: int, tag: str, *attrs: str) -> list[str]:
    pad = "  " * depth
    return [f"{pad}E: {tag} (line=1)"] + [f"{pad}  {a}" for a in attrs]


def manifest(permissions=("android.permission.INTERNET",), app_flags=None, components=None) -> str:
    """Build `aapt2 dump xmltree` output in the format aapt2 37 prints."""
    flags = {"allowBackup": "false", "usesCleartextTraffic": "false"} if app_flags is None else app_flags
    lines = ["N: android=http://schemas.android.com/apk/res/android (line=2)"]
    lines += element(1, "manifest", attr("versionCode", "206", "0x0101021b", raw=False),
                     attr("versionName", "2025.07.17", "0x0101021c"),
                     'A: package="com.fernwallet.app" (Raw: "com.fernwallet.app")')
    for p in permissions:
        lines += element(3, "uses-permission", attr("name", p))
    lines += element(3, "application", *[attr(k, v, "0x01010280", raw=False) for k, v in flags.items()])
    for comp in components if components is not None else default_components():
        lines += comp
    return "\n".join(lines) + "\n"


def default_components() -> list[list[str]]:
    return [
        element(5, "activity", attr("name", "com.example.Main"), attr("exported", "true", "0x01010010", raw=False))
        + element(7, "intent-filter"),
        element(5, "service", attr("name", "com.example.Tile"),
                attr("permission", "android.permission.BIND_QUICK_SETTINGS_TILE", "0x01010006"),
                attr("exported", "true", "0x01010010", raw=False)),
        element(5, "receiver", attr("name", "com.example.Internal"), attr("exported", "false", "0x01010010", raw=False))
        + element(7, "intent-filter"),
    ]


BADGING = ("package: name='com.fernwallet.app' versionCode='206' versionName='2025.07.17'\n"
           "minSdkVersion:'28'\ntargetSdkVersion:'34'\napplication-label:'Fern Wallet'\n"
           "native-code: 'arm64-v8a' 'x86_64'\n")

POLICY = {
    "application": {"debuggable": False, "usesCleartextTraffic": False, "allowBackup": False},
    "permissions": {"android.permission.INTERNET": "network"},
    "exported_components": {
        "com.example.Main": {"reason": "launcher"},
        "com.example.Tile": {"permission": "android.permission.BIND_QUICK_SETTINGS_TILE", "reason": "tile"},
    },
}

EXPECTED = {"application ID": "com.fernwallet.app", "application label": "Fern Wallet",
            "versionCode": "206", "versionName": "2025.07.17"}


def evaluate(xmltree=None, policy=None, expected=None, badging=BADGING):
    return check_apk_policy.evaluate(xmltree or manifest(), badging, policy or POLICY,
                                     EXPECTED if expected is None else expected)


class EvaluateTest(unittest.TestCase):

    def test_compliant_apk_passes(self):
        report, permissions, exported = evaluate()
        self.assertEqual(report.errors, [])
        self.assertEqual(report.warnings, [])
        self.assertEqual(permissions, ["android.permission.INTERNET"])
        self.assertEqual(exported, 2)
        self.assertIn("minSdk=28 targetSdk=34", report.notes[0])

    def test_identity_and_version_mismatch(self):
        report, _, _ = evaluate(expected={**EXPECTED, "application ID": "com.fernwallet.app.debug",
                                               "versionCode": "207"})
        self.assertEqual(len(report.errors), 2)
        self.assertTrue(any("application ID" in e for e in report.errors))
        self.assertTrue(any("versionCode" in e for e in report.errors))

    def test_unsafe_application_flags(self):
        cases = {
            "debuggable": {"allowBackup": "false", "debuggable": "true"},
            "usesCleartextTraffic": {"allowBackup": "false", "usesCleartextTraffic": "true"},
            "allowBackup": {"usesCleartextTraffic": "false"},
        }
        for flag, flags in cases.items():
            with self.subTest(flag=flag):
                report, _, _ = evaluate(manifest(app_flags=flags))
                self.assertEqual(len(report.errors), 1, report.errors)
                self.assertIn(flag, report.errors[0])

    def test_new_permission_fails_and_removed_permission_warns(self):
        report, _, _ = evaluate(manifest(permissions=("android.permission.CAMERA",)))
        self.assertTrue(any("android.permission.CAMERA is not in the allowlist" in e for e in report.errors))
        self.assertTrue(any("android.permission.INTERNET is no longer requested" in w for w in report.warnings))

    def test_unlisted_exported_component_fails(self):
        extra = element(5, "provider", attr("name", "com.example.Files"),
                        attr("exported", "true", "0x01010010", raw=False))
        report, _, exported = evaluate(manifest(components=default_components() + [extra]))
        self.assertEqual(exported, 3)
        self.assertTrue(any("exported provider com.example.Files" in e for e in report.errors))

    def test_component_with_wrong_guarding_permission_fails(self):
        policy = json.loads(json.dumps(POLICY))
        policy["exported_components"]["com.example.Tile"]["permission"] = "android.permission.SOMETHING_ELSE"
        report, _, _ = evaluate(policy=policy)
        self.assertTrue(any("guarded by" in e for e in report.errors))

    def test_component_without_exported_attribute_but_with_intent_filter_counts_as_exported(self):
        legacy = element(5, "receiver", attr("name", "com.example.Legacy")) + element(7, "intent-filter")
        report, _, _ = evaluate(manifest(components=default_components() + [legacy]))
        self.assertTrue(any("com.example.Legacy" in e for e in report.errors))

    def test_missing_application_is_a_tool_error(self):
        with self.assertRaises(check_apk_policy.ToolError):
            evaluate(xmltree="N: android=x\n  E: manifest (line=2)\n")


STARTUP_POLICY = {
    **POLICY,
    "startup": {
        "provider": "androidx.startup.InitializationProvider",
        "required_initializers": ["androidx.profileinstaller.ProfileInstallerInitializer"],
        "forbidden_initializers": ["androidx.work.WorkManagerInitializer"],
    },
}


def startup_provider(*initializers: str) -> list[list[str]]:
    provider = element(5, "provider", attr("name", "androidx.startup.InitializationProvider"),
                       attr("exported", "false", "0x01010010", raw=False))
    for name in initializers:
        provider += element(7, "meta-data", attr("name", name), attr("value", "androidx.startup", "0x01010024"))
    return [provider]


class StartupInitializersTest(unittest.TestCase):
    PROFILE = "androidx.profileinstaller.ProfileInstallerInitializer"

    def errors(self, *initializers: str, provider: bool = True) -> list[str]:
        components = default_components() + (startup_provider(*initializers) if provider else [])
        report, _, _ = evaluate(manifest(components=components), policy=STARTUP_POLICY)
        return report.errors

    def test_profile_installer_without_workmanager_passes(self):
        self.assertEqual(self.errors(self.PROFILE, "androidx.emoji2.text.EmojiCompatInitializer"), [])

    def test_removed_provider_fails(self):
        errors = self.errors(provider=False)
        self.assertEqual(len(errors), 1)
        self.assertIn("nothing installs the baseline profile", errors[0])

    def test_missing_profile_installer_fails(self):
        errors = self.errors("androidx.emoji2.text.EmojiCompatInitializer")
        self.assertEqual(len(errors), 1)
        self.assertIn("ProfileInstallerInitializer is missing", errors[0])

    def test_startup_policy_without_provider_is_reported_not_a_crash(self):
        policy = {**POLICY, "startup": {"required_initializers": [self.PROFILE]}}
        report, _, _ = evaluate(manifest(components=default_components()), policy=policy)
        self.assertEqual(report.errors, ["the startup policy has no 'provider'"])

    def test_workmanager_initializer_fails(self):
        errors = self.errors(self.PROFILE, "androidx.work.WorkManagerInitializer")
        self.assertEqual(len(errors), 1)
        self.assertIn("WorkManagerInitializer must not run", errors[0])


class ForbiddenPermissionTest(ScriptTestCase):
    POLICY = {**POLICY, "permissions": {**POLICY["permissions"], "android.permission.INTERNET": "x"},
              "forbidden_permissions": {"android.permission.INTERNET": "Fern Wallet is offline"}}

    def test_forbidden_permission_fails_even_if_allowlisted(self):
        report, _, _ = evaluate(manifest(), policy=self.POLICY)
        self.assertEqual(report.errors, ["permission android.permission.INTERNET is forbidden: Fern Wallet is offline"])

    def test_app_bundle_with_a_forbidden_permission_is_found(self):
        import zipfile
        for name, permission, expected in (("bad.aab", "android.permission.INTERNET", ["android.permission.INTERNET"]),
                                           ("good.aab", "android.permission.VIBRATE", [])):
            path = os.path.join(self.tmp, name)
            with zipfile.ZipFile(path, "w") as bundle:
                # protobuf manifest: the permission name is a plain UTF-8 string field
                bundle.writestr("base/manifest/AndroidManifest.xml", b"\x0a\x1buses-permission\x12" + permission.encode())
            with self.subTest(name=name):
                self.assertEqual(check_apk_policy.aab_forbidden_permissions(path, self.POLICY["forbidden_permissions"]),
                                 expected)


class AabAllowlistTest(ScriptTestCase):
    def bundle(self, *permissions: str) -> str:
        import zipfile
        path = os.path.join(self.tmp, "app.aab")
        with zipfile.ZipFile(path, "w") as aab:
            aab.writestr("base/manifest/AndroidManifest.xml",
                         b"".join(b"\x0a\x1buses-permission\x12" + p.encode() + b"\x00" for p in permissions))
        return path

    def test_allowlisted_permissions_pass(self):
        path = self.bundle("android.permission.INTERNET", "android.permission.VIBRATE")
        allowed = {"android.permission.INTERNET": "import", "android.permission.VIBRATE": "haptics"}
        self.assertEqual(check_apk_policy.aab_unlisted_permissions(path, allowed), [])

    def test_a_permission_only_the_bundle_has_is_found(self):
        path = self.bundle("android.permission.VIBRATE", "android.permission.CAMERA", "android.permission.READ_CONTACTS")
        allowed = {"android.permission.VIBRATE": "haptics"}
        self.assertEqual(check_apk_policy.aab_unlisted_permissions(path, allowed),
                         ["android.permission.CAMERA", "android.permission.READ_CONTACTS"])

    def test_component_guard_permissions_are_allowed_too(self):
        policy = {"permissions": {"android.permission.VIBRATE": "x"},
                  "exported_components": {"a.Job": {"permission": "android.permission.BIND_JOB_SERVICE"},
                                          "a.Main": {"reason": "no guard"}}}
        path = self.bundle("android.permission.VIBRATE", "android.permission.BIND_JOB_SERVICE")
        self.assertEqual(check_apk_policy.aab_unlisted_permissions(path, check_apk_policy.aab_allowed_permissions(policy)), [])

    def test_internet_is_unlisted_when_the_policy_does_not_allow_it(self):
        path = self.bundle("android.permission.INTERNET")
        self.assertEqual(check_apk_policy.aab_unlisted_permissions(path, {}), ["android.permission.INTERNET"])


class MainTest(ScriptTestCase):
    def fake_aapt2(self, xmltree: str) -> str:
        """An executable named aapt2 that prints canned `dump xmltree` / `dump badging` output."""
        self.write("xmltree.txt", xmltree)
        self.write("badging.txt", BADGING)
        path = self.write("bin/aapt2", "#!/bin/sh\n"
                          f'if [ "$2" = "xmltree" ]; then cat "{self.tmp}/xmltree.txt"; '
                          f'else cat "{self.tmp}/badging.txt"; fi\n')
        os.chmod(path, stat.S_IRWXU)
        return path

    def args(self, aapt2: str) -> list[str]:
        return ["--apk", self.write("app.apk", b"PK"), "--aapt2", aapt2,
                "--policy", self.write("policy.json", json.dumps(POLICY)),
                "--package", "com.fernwallet.app", "--label", "Fern Wallet"]

    def test_end_to_end_pass_and_fail(self):
        code, out = self.run_main(check_apk_policy.main, self.args(self.fake_aapt2(manifest())))
        self.assertEqual(code, 0, out)
        self.assertIn("result: passed", out)

        code, out = self.run_main(check_apk_policy.main,
                                  self.args(self.fake_aapt2(manifest(app_flags={"allowBackup": "false",
                                                                                "debuggable": "true"}))))
        self.assertEqual(code, 1)
        self.assertIn("debuggable", self.summary())

    def test_refuses_a_binary_that_is_not_aapt2(self):
        not_aapt2 = self.write("bin/sh-wrapper", "#!/bin/sh\necho hi\n")
        os.chmod(not_aapt2, stat.S_IRWXU)
        code, _ = self.run_main(check_apk_policy.main, self.args(not_aapt2))
        self.assertEqual(code, 2)

    def test_missing_apk_is_a_tool_error(self):
        args = self.args(self.fake_aapt2(manifest()))
        args[1] = os.path.join(self.tmp, "missing.apk")
        self.assertEqual(self.run_main(check_apk_policy.main, args)[0], 2)


class RuntimeIconTest(ScriptTestCase):
    """Saved icons are looked up by name; the resource shrinker removes them unless they are kept."""

    DUMP = ("  resource 0x7f080001 drawable/ic_vue_main_share\n"
            "  resource 0x7f080002 drawable/ic_custom_dna_l\n"
            "  resource 0x7f080003 drawable/ic_other\n")

    def test_icon_names_come_from_the_prefixes_only(self):
        for name in ("ic_vue_main_share.xml", "ic_custom_dna_l.xml", "ic_other.xml", "logo.png"):
            self.write(f"drawable/{name}", "<vector/>")
        self.assertEqual(check_apk_policy.icon_names_in_dir(os.path.join(self.tmp, "drawable")),
                         {"ic_vue_main_share", "ic_custom_dna_l"})

    def test_nothing_missing_when_every_icon_is_present(self):
        self.assertEqual(check_apk_policy.missing_icons(self.DUMP, {"ic_vue_main_share", "ic_custom_dna_l"}), [])

    def test_shrunk_icons_are_reported(self):
        self.assertEqual(check_apk_policy.missing_icons(self.DUMP, {"ic_vue_main_share", "ic_vue_gone", "ic_custom_gone_s"}),
                         ["ic_custom_gone_s", "ic_vue_gone"])

    def test_the_families_come_from_keep_xml_not_from_a_second_list(self):
        keep = self.write("keep.xml", '<resources xmlns:tools="x" tools:keep="@drawable/ic_a_*,@drawable/ic_b_*" />')
        self.assertEqual(check_apk_policy.kept_icon_prefixes(keep), ("ic_a_", "ic_b_"))
        for name in ("ic_a_x.xml", "ic_b_y.xml", "ic_c_z.xml"):
            self.write(f"drawable/{name}", "<vector/>")
        self.assertEqual(
            check_apk_policy.icon_names_in_dir(os.path.join(self.tmp, "drawable"), ("ic_a_", "ic_b_")),
            {"ic_a_x", "ic_b_y"},
        )

    def test_a_keep_xml_that_keeps_no_family_is_an_error_not_an_empty_check(self):
        ns = 'xmlns:tools="http://schemas.android.com/tools"'
        for body in (f'<resources {ns} tools:keep="@layout/main" />', "<resources />", f'<resources {ns} tools:keep="" />'):
            with self.subTest(body=body):
                with self.assertRaises(check_apk_policy.ToolError):
                    check_apk_policy.kept_icon_prefixes(self.write("empty.xml", body))

    def test_a_keep_xml_that_is_not_well_formed_is_an_error_not_a_pass(self):
        # A double hyphen inside a comment is not XML. The shrinker ignores such a file silently.
        ns = 'xmlns:tools="http://schemas.android.com/tools"'
        good = self.write("good.xml", f'<resources {ns} tools:keep="@drawable/ic_a_*"><!-- see drawables-dir --></resources>')
        self.assertEqual(check_apk_policy.kept_icon_prefixes(good), ("ic_a_",))  # same file, only the comment differs
        bad = self.write("bad.xml", f'<resources {ns} tools:keep="@drawable/ic_a_*"><!-- see --drawables-dir --></resources>')
        with self.assertRaises(check_apk_policy.ToolError) as raised:
            check_apk_policy.kept_icon_prefixes(bad)
        self.assertIn("not well-formed", str(raised.exception))

    def test_the_real_keep_xml_keeps_both_families(self):
        self.assertEqual(check_apk_policy.kept_icon_prefixes(), ("ic_vue_", "ic_custom_"))

    def test_a_prefix_match_is_not_a_hit(self):
        # ic_vue_main_share_2 is not ic_vue_main_share.
        self.assertEqual(check_apk_policy.missing_icons("  resource 0x1 drawable/ic_vue_main_share_2\n",
                                                        {"ic_vue_main_share"}), ["ic_vue_main_share"])


if __name__ == "__main__":
    unittest.main()
