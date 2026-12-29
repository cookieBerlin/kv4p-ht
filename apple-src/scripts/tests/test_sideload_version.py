"""Tests of scripts/sideload-version.sh; run by `make sideload-test`."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "sideload-version.sh"


class SideloadVersionTests(unittest.TestCase):
    def version(self, marketing, run=None):
        with tempfile.TemporaryDirectory() as folder:
            config = Path(folder) / "Version.xcconfig"
            config.write_text(f"// A comment.\nMARKETING_VERSION = {marketing}\n")
            env = {key: value for key, value in os.environ.items() if key != "GITHUB_RUN_NUMBER"}
            if run is not None:
                env["GITHUB_RUN_NUMBER"] = run
            return subprocess.run(["bash", str(SCRIPT), str(config)], env=env, capture_output=True, text=True)

    def test_the_run_number_is_the_third_part(self):
        self.assertEqual(self.version("0.3.0", run="57").stdout, "0.3.57\n")

    def test_a_later_run_is_a_newer_version(self):
        parts = [tuple(map(int, self.version("1.2.3", run=run).stdout.split("."))) for run in ("9", "10")]
        self.assertLess(parts[0], parts[1])

    def test_a_local_build_is_older_than_any_published_one(self):
        self.assertEqual(self.version("0.3.0").stdout, "0.3.0\n")

    def test_a_version_without_major_and_minor_is_refused(self):
        self.assertNotEqual(self.version("", run="1").returncode, 0)


if __name__ == "__main__":
    unittest.main()
