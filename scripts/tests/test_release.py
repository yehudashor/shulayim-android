"""Behavioral tests for release safety checks; these do not invoke Android builds."""

import importlib.util
import json
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("release", Path(__file__).resolve().parents[1] / "הפצה.py")
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)

upgrade_spec = importlib.util.spec_from_file_location("upgrade", Path(__file__).resolve().parents[1] / "בדיקת_שדרוג_חתום.py")
upgrade = importlib.util.module_from_spec(upgrade_spec)
upgrade_spec.loader.exec_module(upgrade)


class InstalledPackageIdentityTest(unittest.TestCase):
    # Minimal diagnostic fixtures exercise the observed missing-userId condition.
    # They are not represented as verbatim output from the failed emulator run.
    PACKAGE_FIELDS = "versionCode=1 minSdk=26 targetSdk=35\nfirstInstallTime=2026-12-26 14:23:55\n"
    UID_OUTPUT = f"package:{release.APP_ID} uid:10157\n"

    def test_uid_is_available_without_a_dumpsys_user_id_field(self):
        fields = upgrade.parse_installed_package("appId=10157\n" + self.PACKAGE_FIELDS, self.UID_OUTPUT)
        self.assertEqual(10157, fields["uid"])
        self.assertEqual(0, fields["androidUserId"])
        self.assertEqual(1, fields["versionCode"])
        self.assertEqual("2026-12-26 14:23:55", fields["firstInstallTime"])

    def test_older_dumpsys_user_id_field_keeps_the_same_identity(self):
        older = upgrade.parse_installed_package("userId=10157\n" + self.PACKAGE_FIELDS, self.UID_OUTPUT)
        newer = upgrade.parse_installed_package("appId=10157\n" + self.PACKAGE_FIELDS, self.UID_OUTPUT)
        self.assertEqual(older, newer)

    def test_missing_ambiguous_or_other_package_identity_is_rejected(self):
        for invalid in ["", self.UID_OUTPUT.replace(release.APP_ID, release.APP_ID + ".test"), self.UID_OUTPUT * 2]:
            with self.subTest(uid_listing=invalid), self.assertRaises(AssertionError):
                upgrade.parse_installed_package(self.PACKAGE_FIELDS, invalid)
        for invalid in ["", "versionCode=1\n", "firstInstallTime=2026-12-26 14:23:55\n",
                        self.PACKAGE_FIELDS + "firstInstallTime=2026-12-26 14:24:55\n"]:
            with self.subTest(package_dump=invalid), self.assertRaises(AssertionError):
                upgrade.parse_installed_package(invalid, self.UID_OUTPUT)

    def test_update_still_rejects_changed_uid_install_time_or_version(self):
        before = upgrade.parse_installed_package(self.PACKAGE_FIELDS, self.UID_OUTPUT)
        after = {**before, "versionCode": 1004}
        upgrade.verify_installation_continuity(before, after, 1004)
        for key, value in [("uid", 10158), ("androidUserId", 10),
                           ("firstInstallTime", "2026-12-26 14:24:55"), ("versionCode", 1)]:
            with self.subTest(changed=key), self.assertRaises(AssertionError):
                upgrade.verify_installation_continuity(before, {**after, key: value}, 1004)

    def test_raw_package_evidence_is_saved_before_parsing_can_fail(self):
        with tempfile.TemporaryDirectory() as directory:
            device = upgrade.Device(Path(directory))
            with patch.object(device, "shell", side_effect=[self.PACKAGE_FIELDS, "no matching package"]):
                with self.assertRaises(AssertionError):
                    device.installed("01_לפני_השדרוג")
            self.assertEqual(self.PACKAGE_FIELDS, (Path(directory) / "01_לפני_השדרוג_נתוני_חבילה.txt").read_text())
            self.assertEqual("no matching package", (Path(directory) / "01_לפני_השדרוג_זהות_חבילה.txt").read_text())


class ReleaseSafetyTest(unittest.TestCase):
    def setUp(self):
        self.metadata = release.release_metadata(7, "a" * 40, "123", "1.0.0")

    def test_version_number_increases_and_is_stable_on_retry(self):
        previous = release.release_metadata(6, "b" * 40, "122", "1.0.0")
        retry = release.release_metadata(7, "a" * 40, "123", "1.0.0")
        self.assertGreater(self.metadata["versionCode"], previous["versionCode"])
        self.assertEqual(1007, self.metadata["versionCode"])
        self.assertEqual("1.0.7", self.metadata["versionName"])
        self.assertEqual(self.metadata["tag"], retry["tag"])

    def test_older_or_retried_workflow_does_not_replace_newer_release(self):
        for code in [1007, 1008]:
            latest = {"body": f"<!-- shulayim-version-code:{code} -->"}
            self.assertFalse(release.should_release(self.metadata, latest)[0])
        self.assertTrue(release.should_release(self.metadata, {"body": "<!-- shulayim-version-code:1006 -->"})[0])

    def test_unknown_old_release_is_not_silently_assumed_compatible(self):
        with self.assertRaises(ValueError):
            release.should_release(self.metadata, {"body": "old release"})

    def test_debug_wrong_version_and_unwanted_permissions_are_rejected(self):
        valid = "package: name='io.github.yehudashor.shulayim' versionCode='1007' versionName='1.0.7' platformBuildVersionName='15'\n"
        release.verify_badging(valid, self.metadata)
        for invalid in [valid + "application-debuggable\n", valid.replace("1007", "1006"), valid + "uses-permission: name='android.permission.INTERNET'\n"]:
            with self.assertRaises(ValueError):
                release.verify_badging(invalid, self.metadata)

    def test_other_signer_or_additional_signer_cannot_pass(self):
        expected = "c" * 64
        output = f"Signer #1 certificate SHA-256 digest: {expected}\n"
        self.assertEqual(expected, release.verify_certificate(output, expected))
        with self.assertRaises(ValueError):
            release.verify_certificate(output, "d" * 64)
        with self.assertRaises(ValueError):
            release.verify_certificate(output + f"Signer #2 certificate SHA-256 digest: {'d' * 64}\n", expected)

    def test_source_identity_and_run_number_are_validated(self):
        for number in [0, -1, 2_100_000_000]:
            with self.assertRaises(ValueError):
                release.release_metadata(number, "a" * 40, "123", "1.0.0")
        with self.assertRaises(ValueError):
            release.release_metadata(1, "main", "123", "1.0.0")

    def test_obtainium_configuration_contains_no_credentials(self):
        self.assertEqual({"id", "url", "author", "name"}, set(release.obtainium_config()))
        self.assertEqual(release.APP_ID, release.obtainium_config()["id"])
        self.assertTrue(release.obtainium_link().startswith("https://apps.obtainium.imranr.dev/redirect?r="))

    def test_pending_draft_tag_is_resolved_using_the_cli_draft_lookup(self):
        response = {"isDraft": True, "isPrerelease": False, "targetCommitish": "a" * 40, "url": "https://github.com/yehudashor/shulayim-android/releases/tag/v1.0.7"}
        with patch.object(release.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, json.dumps(response), "")) as run:
            draft = release.release_for_tag("v1.0.7")
        self.assertTrue(draft["draft"])
        self.assertEqual("a" * 40, draft["target_commitish"])
        self.assertEqual(["gh", "release", "view"], run.call_args.args[0][:3])

    def test_lookup_error_is_not_mistaken_for_permission_to_create_a_duplicate(self):
        for error in ["HTTP 403: Forbidden", "network timeout"]:
            with patch.object(release.subprocess, "run", return_value=subprocess.CompletedProcess([], 1, "", error)):
                with self.assertRaises(RuntimeError):
                    release.release_for_tag("v1.0.7")
        with patch.object(release.subprocess, "run", return_value=subprocess.CompletedProcess([], 1, "", "release not found\n")):
            self.assertIsNone(release.release_for_tag("v1.0.7"))

    def test_runtime_evidence_for_a_different_binary_or_version_is_rejected(self):
        report = {"status": "passed", "applicationId": release.APP_ID, "sourceCommit": "a" * 40,
                  "fromVersionCode": 1, "toVersionCode": 1007, "releaseApkSha256": "b" * 64, "certificateSha256": "c" * 64}
        release.verify_runtime_report(report, self.metadata, "b" * 64, "c" * 64)
        for key, value in [("status", "failed"), ("toVersionCode", 1006), ("sourceCommit", "d" * 40),
                           ("releaseApkSha256", "e" * 64), ("certificateSha256", "f" * 64)]:
            changed = {**report, key: value}
            with self.assertRaises(ValueError):
                release.verify_runtime_report(changed, self.metadata, "b" * 64, "c" * 64)


if __name__ == "__main__":
    unittest.main()
