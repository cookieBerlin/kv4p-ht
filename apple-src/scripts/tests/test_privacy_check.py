"""Tests of scripts/privacy-check.sh in a made-up repository; run by `make sideload-test`."""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
ANONYMOUS = "someone@users.noreply.github.com"
# Put together here, as the check reads this file too.
PERSONAL = "someone@" + "mail.test"


class PrivacyCheckTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.repo = Path(folder.name)
        (self.repo / "apple-src/scripts").mkdir(parents=True)
        for name in ["scripts/privacy-check.sh", "scripts/apple-paths.sh", "apple-paths.txt", "privacy-exclusions.txt"]:
            shutil.copy(ROOT / name, self.repo / "apple-src" / name)
        self.git("init", "-q", "-b", "main")
        self.git("add", ".")
        self.commit(ANONYMOUS)
        self.git("branch", "base")

    def git(self, *arguments, email=ANONYMOUS):
        names = {"GIT_AUTHOR_NAME": "Someone", "GIT_COMMITTER_NAME": "Someone"}
        emails = {"GIT_AUTHOR_EMAIL": email, "GIT_COMMITTER_EMAIL": email}
        subprocess.run(
            ["git", "-c", "commit.gpgsign=false", *arguments],
            cwd=self.repo, env={**os.environ, **names, **emails}, check=True, capture_output=True,
        )

    def commit(self, email):
        self.git("commit", "-q", "--allow-empty", "-m", "A change", email=email)

    def check(self):
        return subprocess.run(
            ["bash", "apple-src/scripts/privacy-check.sh", "base", "main"],
            cwd=self.repo, capture_output=True, text=True,
        )

    def test_personal_address_fails_without_being_shown(self):
        self.commit(PERSONAL)
        result = self.check()
        self.assertEqual(result.returncode, 1)
        self.assertNotIn(PERSONAL, result.stdout + result.stderr)

    def test_commit_of_the_original_project_passes(self):
        self.commit(PERSONAL)
        self.git("update-ref", "refs/remotes/upstream/main", "HEAD")
        self.commit(ANONYMOUS)
        result = self.check()
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_own_commit_on_top_of_the_original_project_fails(self):
        self.git("update-ref", "refs/remotes/upstream/main", "HEAD")
        self.commit(PERSONAL)
        self.assertEqual(self.check().returncode, 1)


if __name__ == "__main__":
    unittest.main()
