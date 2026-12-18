"""Exercise the release policy with real, isolated commit graphs."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from . import package_two_in_one, toolchain
from .release_version import Candidate, choose, effective, git, mainline, module_input, module_snapshot, reserve, rolling


class Repo(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name) / "work"
        self.root.mkdir()
        self.remote = self.root.parent / "remote.git"
        env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        env.update(GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_NOSYSTEM="1", GIT_ALLOW_PROTOCOL="file",
                   GIT_AUTHOR_NAME="Fixture", GIT_COMMITTER_NAME="Fixture", GIT_AUTHOR_EMAIL="test@example.org",
                   GIT_COMMITTER_EMAIL="test@example.org", GIT_AUTHOR_DATE="2026-01-01T00:00:00Z",
                   GIT_COMMITTER_DATE="2026-01-01T00:00:00Z")
        isolation = patch.dict(os.environ, env, clear=True)
        isolation.start()
        self.addCleanup(isolation.stop)
        self.git("init", "-q", "-b", "main")
        self.git("init", "-q", "--bare", str(self.remote))
        self.git("remote", "add", "origin", str(self.remote))
        self.base = self.change("CHANGELOG.md", "ctl/src/main.rs")
        self.git("tag", "-a", "v1.0.0", "-m", "baseline")
        baseline = dict(source=self.base, base=self.base, tag="v1.0.0", name="1.0.0", app=113, module=1050,
                        module_name="1.0.0", snapshot=module_snapshot(self.root, self.base, "native"),
                        runtime="a" * 64, signer="b" * 64, channel="v1.0.0", release_id=1,
                        assets={"TailDroid-1.0.0.apk" + ext: {"size": 1, "digest": "sha256:" + "0" * 64}
                                for ext in ("", ".idsig", ".sha256")})
        self.state = dict(schema=1, app_floor=113, module_floor=1050, bases={"v1.0.0": self.base},
                          published={"v1.0.0": baseline}, current=baseline, tip=self.base)

    def git(self, *args):
        return git(self.root, *args)

    def change(self, *paths):
        for name in paths:
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("a") as stream:
                stream.write("change\n")
        self.git("add", "-A")
        self.git("commit", "-qm", "fixture", "--allow-empty")
        return self.git("rev-parse", "HEAD")

    def resolve(self):
        return rolling(self.root, *mainline(self.root, "HEAD"))


class VersionTest(Repo):
    def test_path_contract(self):
        for path in ("app/src/main/res/values-zh/strings.xml", "app/src/release/assets/a", "app/build.gradle.kts",
                     "gradle/libs.versions.toml", "gradlew", "gradlew.bat", "settings.gradle.kts", "gradle.properties",
                     "app/proguard-rules.pro", "app/src/main/AndroidManifest.xml", "build.gradle.kts"):
            self.assertTrue(effective(path), path)
            self.assertFalse(module_input(path), path)
        for path in ("module/customize.sh", "ctl/src/main.rs", "ctl/.cargo/config.toml", "ctl/Cargo.lock",
                     "ctl/Cargo.toml", "tailscaled/patches/x.patch", "tailscaled/manifest.json", "tailscaled/transforms.json",
                     "scripts/build_ctl.py", "scripts/build_tailscale.py", "scripts/orchestrate.py", "scripts/toolchain.py",
                     "scripts/package_two_in_one.py"):
            self.assertTrue(module_input(path), path)
        for path in ("NOTICE", "LICENSE", "THIRD_PARTY_NOTICES.md", "CHANGELOG.md", "app/src/test/Test.kt",
                     "app/src/debug/main.kt", "ctl/src/tests.rs", "scripts/verify_release.py", ".github/workflows/ci.yml",
                     "docs/a.md", "AGENTS.md", "justfile", "scripts/test_build_scripts.py"):
            self.assertFalse(effective(path), path)

    def test_multi_commit_and_non_code_tail(self):
        self.assertIsNone(self.resolve())
        self.change("app/src/main/res/title", "docs/notes")
        self.change("docs/readme")
        source = self.change("tailscaled/patches/new.patch", "ctl/src/main.rs", "app/src/main/res/title")
        self.change("ctl/src/tests.rs", "NOTICE")
        self.assertEqual(self.resolve(), Candidate("v1.0.0", self.base, source, f"1.0.0+2.{source[:7]}"))
        self.git("tag", "v1.0.1", "HEAD~2")
        self.assertEqual(self.resolve().name, "1.0.1+1." + source[:7])
        self.git("tag", "v1.1.0")
        self.assertIsNone(self.resolve())

    def test_moves_modes_deletions_and_revert(self):
        self.git("mv", "ctl/src/main.rs", "outside")
        self.change()
        self.git("mv", "outside", "ctl/src/other.rs")
        self.change()
        (self.root / "ctl/src/other.rs").chmod(0o755)
        self.change()
        self.git("rm", "-q", "ctl/src/other.rs")
        self.change()
        self.git("revert", "--no-edit", "HEAD")
        self.assertIn("+5.", self.resolve().name)

    def test_first_parent(self):
        self.git("switch", "-qc", "topic")
        self.change("module/a")
        self.change("module/b")
        self.git("tag", "v9.0.0")
        self.git("switch", "-q", "main")
        self.git("merge", "-q", "--no-ff", "topic", "-m", "integrate")
        self.assertIn("1.0.0+1.", self.resolve().name)
        self.git("switch", "-qc", "docs")
        self.change("docs/guide")
        self.git("switch", "-q", "main")
        self.git("merge", "-q", "--no-ff", "docs", "-m", "empty")
        self.assertIn("+1.", self.resolve().name)
        self.git("reset", "--hard", self.base)
        self.git("tag", "-d", "v9.0.0")
        self.git("merge", "--squash", "topic")
        self.change()
        self.assertIn("+1.", self.resolve().name)
        self.git("reset", "--hard", self.base)
        self.git("merge", "--ff-only", "topic")
        self.assertIn("+2.", self.resolve().name)

    def test_conflict_resolution(self):
        self.git("switch", "-qc", "topic")
        self.change("CHANGELOG.md")
        self.git("switch", "-q", "main")
        (self.root / "CHANGELOG.md").write_text("different\n")
        self.change()
        with self.assertRaises(subprocess.CalledProcessError):
            self.git("merge", "topic")
        self.change("CHANGELOG.md", "module/resolved")
        self.assertIn("+1.", self.resolve().name)

    def test_tags_and_shallow(self):
        self.change("module/a")
        for tag in ("rolling", "v3.0.0-rc.1", "v4.01.1", "v2"):
            self.git("tag", tag)
        self.assertIn("1.0.0+1.", self.resolve().name)
        self.git("tag", "-d", "v1.0.0")
        self.assertIsNone(self.resolve())
        self.git("tag", "v1.0.0")
        with self.assertRaisesRegex(ValueError, "moved"):
            choose(self.root, "HEAD", self.state)
        self.git("tag", "v2.0.0")
        with self.assertRaisesRegex(ValueError, "Ambiguous"):
            self.resolve()
        clone = self.root.parent / "shallow"
        self.git("clone", "-q", "--depth=1", self.root.as_uri(), str(clone))
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            mainline(clone, "HEAD")

    def test_counters(self):
        self.change("app/src/main/title")
        record = reserve(self.root, self.resolve(), self.state, "native")
        self.assertEqual((record["app"], record["module"], record["module_name"]), (114, 1050, "1.0.0"))
        self.assertEqual(reserve(self.root, self.resolve(), self.state, "new compiler")["module"], 1051)
        self.change("module/src")
        self.state["module_floor"] = 2**31 - 1
        with self.assertRaises(ValueError):
            reserve(self.root, self.resolve(), self.state, "native")
        self.state.update(module_floor=1050, app_floor=2_100_000_000)
        with self.assertRaises(ValueError):
            reserve(self.root, self.resolve(), self.state, "native")

    def test_versions_and_filenames(self):
        version = "1.0.0+10.0000123"
        self.assertEqual(toolchain.two_in_one_apk_name("release", version, "c114"),
                         "TailDroid-1.0.0-plus-10.0000123-c114-arm64-v8a.apk")
        self.assertIn(version.encode(), package_two_in_one.render_module_prop("version=@MODULE_VERSION@", version, 1001))
        for invalid in ("+1.a123456", "1.0.0+0.a123456", "1.0.0+9.ABCDEFG", "1.0.0+01.abc1234", "1.0.0+2../xx"):
            with self.assertRaises(ValueError):
                toolchain.two_in_one_apk_name("release", invalid)
        with self.assertRaises(ValueError):
            toolchain.normalize_apk_suffix(version)
