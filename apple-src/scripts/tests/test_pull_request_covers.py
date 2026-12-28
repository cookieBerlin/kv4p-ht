"""Tests of scripts/pull-request-covers.sh with a made-up `gh`; run by `make sideload-test`."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "pull-request-covers.sh"


class PullRequestCoversTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)

    def covers(self, ref, gh="echo true"):
        """What the script prints for `ref`, where `gh` is the shell command that stands in for the GitHub CLI."""
        command = self.folder / "gh"
        command.write_text(f'#!/bin/sh\necho "$@" > "{self.folder}/arguments"\n{gh}\n')
        command.chmod(0o755)
        path = f"{self.folder}:{os.environ['PATH']}"
        result = subprocess.run(
            ["bash", SCRIPT, "someone/project", ref],
            env={**os.environ, "PATH": path}, capture_output=True, text=True, check=True,
        )
        return result.stdout.strip()

    def test_branch_with_an_open_pull_request_is_covered(self):
        self.assertEqual(self.covers("refs/heads/claude/topic"), "true")
        arguments = (self.folder / "arguments").read_text()
        self.assertIn("repos/someone/project/pulls", arguments)
        self.assertIn("state=open", arguments)
        self.assertIn("head=someone:claude/topic", arguments)

    def test_branch_without_one_is_not_covered(self):
        self.assertEqual(self.covers("refs/heads/claude/topic", gh="echo false"), "false")

    def test_main_is_never_covered(self):
        self.assertEqual(self.covers("refs/heads/main"), "false")

    def test_the_run_of_a_pull_request_itself_is_not_covered(self):
        self.assertEqual(self.covers("refs/pull/1/merge"), "false")

    def test_the_jobs_run_if_github_does_not_answer(self):
        self.assertEqual(self.covers("refs/heads/claude/topic", gh="echo '{}'; exit 1"), "false")


if __name__ == "__main__":
    unittest.main()
