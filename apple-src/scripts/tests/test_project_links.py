"""Tests that the documents the scripts generate, and the files of the repository, link to the repository they are
built from (ADR-0089); run by `make sideload-test` with the other script tests."""

import os
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parent.parent
ROOT = SCRIPTS.parent.parent
REPOSITORY = "https://github.com/example/radio"


def output(script, *arguments):
    environment = {**os.environ, "KV4P_REPOSITORY_URL": REPOSITORY}
    result = subprocess.run([str(SCRIPTS / script), *arguments], capture_output=True, text=True, env=environment)
    if result.returncode != 0:
        raise AssertionError(result.stderr)
    return result.stdout


class ProjectLinksTests(unittest.TestCase):
    def test_what_to_test_links_to_the_steps_in_the_building_repository(self):
        with tempfile.TemporaryDirectory() as folder:
            tests = Path(folder) / "tests.md"
            tests.write_text("| [HW-01](#hw-01) | Connect | x | ⬜ | ⬜ |\n")
            text = output("what-to-test.sh", "iOS", str(tests))
        self.assertIn(f"Steps: {REPOSITORY}/blob/main/docs/apple/hardware-tests.md\n", text)

    def test_the_app_review_notes_name_the_source_code(self):
        text = output("app-review-notes.sh")
        self.assertIn(f"Source code: {REPOSITORY}\n", text)
        self.assertIn("Pocket Ham controls", text)
        self.assertNotIn("{{", text)
        self.assertNotIn("# App Review notes", text)

    def test_sideloading_refuses_an_invalid_repository(self):
        for repository in ["project", "a/b/c", "a b/c", "https://github.com/example/radio"]:
            with self.subTest(repository=repository), tempfile.TemporaryDirectory() as folder:
                # A copy, as the script builds below its own folder.
                scripts = Path(folder) / "apple-src" / "scripts"
                scripts.mkdir(parents=True)
                (scripts / "sideload.sh").write_bytes((SCRIPTS / "sideload.sh").read_bytes())
                (Path(folder) / "tools").mkdir()
                rule = Path(folder) / "tools" / "repository-url.sh"
                rule.write_bytes((ROOT / "tools" / "repository-url.sh").read_bytes())
                rule.chmod(0o755)
                result = subprocess.run(
                    ["bash", str(scripts / "sideload.sh")], capture_output=True, text=True,
                    env={**os.environ, "TAG": "ios-sideload", "REPOSITORY": repository})
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("REPOSITORY is not owner/name", result.stderr)
                self.assertFalse((scripts.parent / ".build").exists())

    def test_only_the_app_target_runs_scripts_outside_the_sandbox(self):
        config = SCRIPTS.parent / "Config"
        self.assertNotIn("ENABLE_USER_SCRIPT_SANDBOXING", (config / "Base.xcconfig").read_text())
        project = (SCRIPTS.parent / "App/KV4PHT.xcodeproj/project.pbxproj").read_text()
        self.assertEqual(project.count("ENABLE_USER_SCRIPT_SANDBOXING = NO;"), 2)  # Debug and Release of the app

    def test_no_file_names_a_fork(self):
        # ADRs are history and stay as written. The bundle identifier io.github.<name> is no link.
        fork = re.compile(r"github\.com/(cookie" r"berlin|maggo" r"1404)|cookie" r"berlin\.github\.io|maggo" r"1404",
                          re.IGNORECASE)
        files = subprocess.run(
            ["git", "-C", str(ROOT), "ls-files", "-z", "--", ".", ":(exclude)docs/apple/adr",
             ":(exclude)docs/apple/parity-plan.md"],
            capture_output=True, text=True, check=True).stdout.split("\0")
        found = [name for name in files if name and (ROOT / name).is_file()
                 and fork.search((ROOT / name).read_text(encoding="utf-8", errors="ignore"))]
        self.assertEqual(found, [])


if __name__ == "__main__":
    unittest.main()
