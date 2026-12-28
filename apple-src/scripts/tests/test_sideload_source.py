"""Tests of scripts/sideload-source.py with a made-up IPA; run by `make sideload-test`."""

import hashlib
import json
import plistlib
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "sideload-source.py"

INFO = {
    "CFBundleIdentifier": "com.example.app",
    "CFBundleDisplayName": "Example App",
    "CFBundleShortVersionString": "1.2.3",
    "CFBundleVersion": "20260102.0304",
    "MinimumOSVersion": "27.0",
    "KV4PICloud": "NO",
    "NSMicrophoneUsageDescription": "Talks.",
    "NSBluetoothAlwaysUsageDescription": "Connects.",
}


class SideloadSourceTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name)
        (self.root / "notes.md").write_text("- A change.\n")

    def ipa(self, info=INFO, extra=()):
        path = self.root / "App.ipa"
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("Payload/App.app/Info.plist", plistlib.dumps(info, fmt=plistlib.FMT_BINARY))
            # A plist of a nested bundle, which is not the app's.
            archive.writestr("Payload/App.app/Nested.bundle/Info.plist", plistlib.dumps({}))
            for name in extra:
                archive.writestr(name, b"x")
        return path

    def run_script(self, ipa, repository="https://github.com/someone/project"):
        output = self.root / "apps.json"
        result = subprocess.run(
            [sys.executable, str(SCRIPT), "--ipa", str(ipa), "--repository-url", repository, "--tag", "ios-sideload",
             "--date", "2026-01-02T03:04:00Z", "--notes", str(self.root / "notes.md"), "--output", str(output)],
            capture_output=True, text=True)
        return result, output

    def test_the_source_describes_the_ipa(self):
        ipa = self.ipa()
        result, output = self.run_script(ipa)
        self.assertEqual(result.returncode, 0, result.stderr)
        source = json.loads(output.read_text())
        self.assertEqual(source["identifier"], "io.github.someone.project.source")
        self.assertTrue(source["name"])
        app = source["apps"][0]
        self.assertEqual(app["name"], "Example App")
        self.assertEqual(app["bundleIdentifier"], "com.example.app")
        self.assertEqual(app["developerName"], "someone")
        base = "https://github.com/someone/project/releases/download/ios-sideload"
        self.assertEqual(app["iconURL"], f"{base}/icon.png")
        self.assertTrue(app["localizedDescription"])
        self.assertEqual(app["appPermissions"], {
            "entitlements": [],
            "privacy": {"NSBluetoothAlwaysUsageDescription": "Connects.", "NSMicrophoneUsageDescription": "Talks."},
        })
        self.assertEqual(app["versions"], [{
            "version": "1.2.3",
            "buildVersion": "20260102.0304",
            "date": "2026-01-02T03:04:00Z",
            "localizedDescription": "- A change.",
            "downloadURL": f"{base}/App.ipa",
            "size": ipa.stat().st_size,
            "sha256": hashlib.sha256(ipa.read_bytes()).hexdigest(),
            "minOSVersion": "27.0",
        }])

    def test_an_app_with_icloud_is_refused(self):
        result, output = self.run_script(self.ipa(info=INFO | {"KV4PICloud": "YES"}))
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("KV4PICloud", result.stderr)
        self.assertFalse(output.exists())

    def test_a_provisioned_app_is_refused(self):
        result, _ = self.run_script(self.ipa(extra=["Payload/App.app/embedded.mobileprovision"]))
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("mobileprovision", result.stderr)

    def test_an_archive_without_an_app_is_refused(self):
        path = self.root / "Empty.ipa"
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("readme.txt", b"x")
        result, _ = self.run_script(path)
        self.assertNotEqual(result.returncode, 0)

    def test_a_repository_without_owner_is_refused(self):
        result, _ = self.run_script(self.ipa(), repository="project")
        self.assertNotEqual(result.returncode, 0)


if __name__ == "__main__":
    unittest.main()
