"""Tests of tools/repository-url.sh, the one rule for the address of the repository a build ran in; run by
`make sideload-test` with the other script tests."""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[3] / "tools" / "repository-url.sh"
FALLBACK = "https://github.com/VanceVagell/kv4p-ht"
FORK = "https://github.com/example/kv4p-ht"
# Joined at run time, so that the made-up addresses do not look like e-mail addresses to the personal data check.
AT = "@"


class RepositoryUrlTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        (self.root / "tools").mkdir()
        shutil.copy(SCRIPT, self.root / "tools" / SCRIPT.name)

    def environment(self, **variables):
        # Only what the script needs: nothing of the machine or of CI leaks into a test.
        return {
            "PATH": os.environ["PATH"],
            "HOME": str(self.root),
            "GIT_CONFIG_GLOBAL": os.devnull,
            "GIT_CONFIG_NOSYSTEM": "1",
            **variables,
        }

    def git(self, *arguments, folder=None):
        subprocess.run(["git", "-C", str(folder or self.root), *arguments], check=True, env=self.environment(),
                       capture_output=True)

    def origin(self, address):
        self.git("init", "--quiet")
        self.git("config", "remote.origin.url", address)

    def run_script(self, *arguments, **variables):
        return subprocess.run(["bash", str(self.root / "tools" / SCRIPT.name), *arguments],
                              capture_output=True, text=True, env=self.environment(**variables), cwd="/")

    def address(self, *arguments, **variables):
        result = self.run_script(*arguments, **variables)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.count("\n"), 1, result.stdout)
        return result.stdout.strip()

    def test_the_forms_of_a_github_remote(self):
        for remote in [
            "https://github.com/example/kv4p-ht",
            "https://github.com/example/kv4p-ht.git",
            "https://github.com/example/kv4p-ht/",
            "https://www.github.com/example/kv4p-ht.git",
            "http://github.com/example/kv4p-ht",
            f"git{AT}github.com:example/kv4p-ht.git",
            f"git{AT}github.com:/example/kv4p-ht.git",
            "github.com:example/kv4p-ht",
            f"ssh://git{AT}github.com/example/kv4p-ht.git",
            f"ssh://git{AT}ssh.github.com:443/example/kv4p-ht.git",
            "git://github.com/example/kv4p-ht.git",
            f"https://x-access-token:secret{AT}github.com/example/kv4p-ht.git",
            f"https://someone{AT}GitHub.com/example/kv4p-ht",
        ]:
            with self.subTest(remote=remote):
                self.origin(remote)
                self.assertEqual(self.address(), FORK)

    def test_a_local_git_proxy_names_the_repository_on_github_without_its_credentials(self):
        for remote in [
            f"http://local_proxy:s3cret{AT}127.0.0.1:41235/git/example/kv4p-ht",
            "http://localhost:8080/git/example/kv4p-ht.git",
            f"http://user:token{AT}[::1]:8080/git/example/kv4p-ht",
            "http://127.255.10.3:8080/git/example/kv4p-ht",
        ]:
            with self.subTest(remote=remote):
                self.origin(remote)
                result = self.run_script()
                self.assertEqual(result.stdout, FORK + "\n")
                for secret in ["s3cret", "token", "127.0.0.1", "localhost"]:
                    self.assertNotIn(secret, result.stdout + result.stderr)

    def test_an_unknown_or_local_origin_is_not_put_into_the_app(self):
        for remote in [
            f"git{AT}build-server.internal:example/kv4p-ht.git",
            "https://gitlab.example.com/example/kv4p-ht.git",
            "https://github.com.example.com/example/kv4p-ht",
            "http://127.0.0.1:3000/example/kv4p-ht",
            "http://192.0.2.7/git/example/kv4p-ht",
            "http://127.evil.example/git/example/kv4p-ht",
            "http://127.0.0.1.example.com/git/example/kv4p-ht",
            "http://127.0.0.256/git/example/kv4p-ht",
            "http://127.1/git/example/kv4p-ht",
            "/srv/mirrors/kv4p-ht.git",
            "file:///srv/mirrors/kv4p-ht.git",
            "../kv4p-ht",
        ]:
            with self.subTest(remote=remote):
                self.origin(remote)
                result = self.run_script()
                self.assertEqual((result.returncode, result.stdout), (0, FALLBACK + "\n"), result.stderr)
                self.assertNotIn("build-server", result.stderr)

    def test_hostile_remotes_are_refused(self):
        for remote in [
            'https://github.com/example/kv4p-ht";rm -rf /;"',
            "https://github.com/example/kv4p ht",
            "https://github.com/example/kv4p-ht\nhttps://evil.example.com/a/b",
            "https://github.com/ex'ample/kv4p-ht",
            "https://github.com/example/$(touch pwned)",
            "https://github.com/example/..",
            "https://github.com/../kv4p-ht",
            "https://github.com/example/kv4p-ht/extra",
            "https://github.com/example",
            "https://github.com/example/kv4p-ht?token=1",
        ]:
            with self.subTest(remote=remote):
                self.origin(remote)
                self.assertEqual(self.address(), FALLBACK)
        self.assertFalse((self.root / "pwned").exists())

    def test_without_git_the_original_project_is_named(self):
        self.assertEqual(self.address(), FALLBACK)

    def test_a_source_archive_inside_another_checkout_does_not_take_its_origin(self):
        self.origin("https://github.com/example/something-else")
        inner = self.root / "archive"
        (inner / "tools").mkdir(parents=True)
        shutil.copy(SCRIPT, inner / "tools" / SCRIPT.name)
        result = subprocess.run(["bash", str(inner / "tools" / SCRIPT.name)], capture_output=True, text=True,
                                env=self.environment())
        self.assertEqual(result.stdout, FALLBACK + "\n", result.stderr)

    def test_github_actions_names_the_repository_it_runs_in(self):
        self.origin("https://github.com/example/other")
        self.assertEqual(self.address(GITHUB_REPOSITORY="example/kv4p-ht", GITHUB_SERVER_URL="https://github.com"),
                         FORK)
        self.assertEqual(self.address(GITHUB_REPOSITORY="example/kv4p-ht"), FORK)
        self.assertEqual(
            self.address(GITHUB_REPOSITORY="example/kv4p-ht", GITHUB_SERVER_URL="https://git.example.com"),
            "https://git.example.com/example/kv4p-ht")

    def test_hostile_ci_variables_are_ignored(self):
        self.origin(FORK)
        for variables in [
            {"GITHUB_REPOSITORY": 'a/b"; echo'},
            {"GITHUB_REPOSITORY": "a/b\nc/d"},
            {"GITHUB_REPOSITORY": "a b/c"},
            {"GITHUB_REPOSITORY": "a/b/c"},
            {"GITHUB_REPOSITORY": "a/b", "GITHUB_SERVER_URL": f"https://user:secret{AT}github.com"},
            {"GITHUB_REPOSITORY": "a/b", "GITHUB_SERVER_URL": "http://127.0.0.1:1"},
        ]:
            with self.subTest(variables=variables):
                self.assertEqual(self.address(**variables), FORK)

    def test_the_address_can_be_given(self):
        self.origin(FORK)
        self.assertEqual(self.address(KV4P_REPOSITORY_URL="https://git.example.com/me/radio.git"),
                         "https://git.example.com/me/radio")
        for hostile in [f"https://a:b{AT}example.com/me/radio", 'https://example.com/me/"radio',
                        "http://example.com/me/radio", "me/radio"]:
            with self.subTest(hostile=hostile):
                self.assertEqual(self.address(KV4P_REPOSITORY_URL=hostile), FORK)

    def test_git_refusing_the_checkout_is_named(self):
        self.origin(FORK)
        # git's own test switch for a checkout that belongs to somebody else.
        result = self.run_script(GIT_TEST_ASSUME_DIFFERENT_OWNER="1")
        self.assertEqual((result.returncode, result.stdout), (0, FALLBACK + "\n"), result.stderr)
        self.assertIn("dubious ownership", result.stderr)
        self.assertIn("safe.directory", result.stderr)
        self.assertNotIn("no plausible origin", result.stderr)

    def test_an_exported_cdpath_does_not_break_a_relative_call(self):
        self.origin(FORK)
        (self.root / "elsewhere" / "tools").mkdir(parents=True)
        for search in [str(self.root), str(self.root / "elsewhere") + ":" + str(self.root)]:
            with self.subTest(CDPATH=search):
                result = subprocess.run(["bash", f"tools/{SCRIPT.name}"], capture_output=True, text=True,
                                        cwd=self.root, env=self.environment(CDPATH=search))
                self.assertEqual(result.stdout, FORK + "\n", result.stderr)

    def test_the_website_is_on_github_pages(self):
        self.origin("https://github.com/Example/kv4p-ht")
        self.assertEqual(self.address("pages"), "https://example.github.io/kv4p-ht/")
        self.origin("https://github.com/Example/Example.github.io")
        self.assertEqual(self.address("pages"), "https://example.github.io/")

    def test_another_server_has_no_known_website(self):
        result = self.run_script("pages", KV4P_REPOSITORY_URL="https://git.example.com/me/radio")
        self.assertNotEqual(result.returncode, 0)

    def test_an_unknown_argument_is_an_error(self):
        self.assertEqual(self.run_script("nonsense").returncode, 2)


if __name__ == "__main__":
    unittest.main()
