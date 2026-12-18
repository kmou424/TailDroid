"""Run the actual publisher against local bare Git and a fault-injecting Release service."""

import copy
import hashlib
import json
import subprocess
import zipfile
from pathlib import Path
from unittest.mock import patch

from . import package_two_in_one as packaging, toolchain
from .release_ci import release_route, seed
from .rolling_release import (Ledger, Publisher, artifact_name, inspect, inspect_set, inventory, notes,
                              publish_tag, selected, validate)
from .test_release_version import Repo


class RouteTest(Repo):
    def setUp(self):
        super().setUp()
        self.source = self.change("app/src/main/Example.kt")
        self.git("tag", "-a", "v1.1.0", "-m", "stable")
        self.git("push", "-q", "origin", "main", "--tags")
        self.branch = dict(DEFAULT_BRANCH="main", GITHUB_REF_TYPE="branch", GITHUB_REF="refs/heads/main",
                           GITHUB_EVENT_NAME="push", GITHUB_REF_PROTECTED="true")
        self.tag = dict(self.branch, GITHUB_REF_TYPE="tag", GITHUB_REF="refs/tags/v1.1.0",
                        GITHUB_REF_NAME="v1.1.0", GITHUB_SHA=self.source, GITHUB_REF_PROTECTED="false")
        self.manual = dict(self.branch, GITHUB_EVENT_NAME="workflow_dispatch", REQUEST_TAG="v1.1.0")

    def test_unmigrated_tag_and_dispatch(self):
        for event in (self.tag, self.manual):
            self.assertEqual(release_route(self.root, event), ("legacy", self.source))
        self.assertEqual(release_route(self.root, self.branch), ("skip", ""))
        with self.assertRaisesRegex(ValueError, "default branch"):
            release_route(self.root, dict(self.manual, GITHUB_REF="refs/heads/topic"))
        with self.assertRaisesRegex(ValueError, "moved"):
            release_route(self.root, dict(self.tag, GITHUB_SHA=self.base))

    def test_disabled_or_uncertain_never_falls_back(self):
        for event in (self.tag, self.manual):
            for overrides in (dict(RELEASE_ENABLED="false"), dict(RELEASE_MIGRATED="true"),
                              dict(RELEASE_ENABLED="true"), dict(RELEASE_ENABLED="unknown")):
                with self.assertRaises(ValueError):
                    release_route(self.root, dict(event, **overrides))
        self.git("push", "-q", "origin", "HEAD:refs/heads/release-state")
        with self.assertRaisesRegex(ValueError, "Migration detected"):
            release_route(self.root, self.tag)
        self.git("push", "-q", "origin", ":refs/heads/release-state", "HEAD:refs/tags/rolling")
        with self.assertRaisesRegex(ValueError, "Migration detected"):
            release_route(self.root, self.manual)

    def test_ledger_only_for_protected_releases(self):
        flags = dict(RELEASE_ENABLED="true", RELEASE_MIGRATED="true")
        for event in (self.branch, self.manual, dict(self.tag, GITHUB_REF_PROTECTED="true")):
            self.assertEqual(release_route(self.root, dict(event, **flags)), ("ledger", ""))
        with self.assertRaisesRegex(ValueError, "protected"):
            release_route(self.root, dict(self.tag, **flags))
        topic = dict(self.branch, GITHUB_REF="refs/heads/topic", **flags)
        self.assertEqual(release_route(self.root, topic), ("skip", ""))


class MigrationTest(Repo):
    def test_apks_and_original_archives_produce_the_same_ledger(self):
        tip = self.change("module/first")
        self.git("tag", "v1.1.0")
        directory = self.root.parent / "packages"
        directory.mkdir()
        legacy = directory / "TailDroid-1.0.0.apk"
        manifest = directory / "inventory.json"
        manifest.write_text(json.dumps(dict(tip=tip, signer="b" * 64, app_floor=121, module_floor=1053, releases={
            "v1.0.0": dict(id=1, native="native", apk=legacy.name),
            "v1.1.0": dict(id=2, native="native", directory="."),
        })))
        apks = [legacy, *(directory / toolchain.two_in_one_apk_name("release", "1.1.0", abi=abi)
                          for abi in toolchain.ABIS)]
        for apk in apks:
            with zipfile.ZipFile(apk, "w") as archive:
                for entry in packaging.PAYLOAD_ENTRIES:
                    archive.writestr(entry, apk.name)
        path = directory / "state.json"
        with (patch.object(packaging, "read_apk_version", side_effect=lambda _, p: (113, "1.0.0") if p == legacy else (121, "1.1.0")),
              patch.object(packaging, "read_apk_module_version", side_effect=lambda _, p: (1050, "1.0.0") if p == legacy else (1053, "1.1.0")),
              patch("scripts.verify_release.verify_contents", side_effect=lambda root, apk, **_: (
                  *packaging.read_apk_version(root, apk), *packaging.read_apk_module_version(root, apk))),
              patch.object(toolchain, "find_build_tool", side_effect=lambda _, name: name),
              patch.object(toolchain, "run_checked", return_value="Verified using v4 scheme (APK Signature Scheme v4): true"),
              patch("scripts.rolling_release.certificate", return_value="b" * 64) as cert):
            cert.return_value = "c" * 64
            with self.assertRaisesRegex(ValueError, "certificate"):
                seed(self.root, manifest)
            cert.return_value = "b" * 64
            seed(self.root, manifest)
            state = json.loads(path.read_text())
            path.unlink()
            baseline = state["published"]["v1.0.0"]
            self.assertEqual((baseline["app"], baseline["module"]), (113, 1050))
            self.assertEqual(set(baseline["assets"]), {legacy.name})
            self.assertEqual(baseline["assets"][legacy.name]["digest"], "sha256:" + toolchain.sha256_digest(legacy))
            current = state["current"]
            self.assertEqual(set(current["assets"]), {apk.name for apk in apks[1:]})
            for apk in apks[1:]:
                self.assertEqual(current["assets"][apk.name]["digest"], "sha256:" + toolchain.sha256_digest(apk))
            with self.assertRaises(FileNotFoundError):
                inspect_set(self.root, directory, current)
            for apk in apks:
                toolchain.apk_sha256(apk).write_text(f"{toolchain.sha256_digest(apk)}  {apk.name}\n")
                toolchain.apk_idsig(apk).touch()
            seed(self.root, manifest)
            self.assertEqual(json.loads(path.read_text()), state)
            path.unlink()
            toolchain.apk_idsig(apks[-1]).unlink()
            with self.assertRaisesRegex(FileNotFoundError, "v4 signature sidecar missing"):
                seed(self.root, manifest)
            toolchain.apk_sha256(legacy).write_text("corrupt")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                seed(self.root, manifest)
            self.assertFalse(path.exists())


class Releases:
    repo = "fixture/repo"

    def __init__(self):
        self.releases = {}
        self.events = []
        self.interrupt = None

    def event(self, name):
        self.events.append(name)
        if self.interrupt == name:
            self.interrupt = None
            raise ConnectionError(name)

    def view(self, tag):
        return copy.deepcopy(self.releases.get(tag))

    def draft(self, record):
        tag = record["channel"]
        self.releases[tag] = dict(id=len(self.releases) + 2, draft=True, body="TailDroid staging", tag_name=tag, assets=[])
        self.event("draft")
        return self.view(tag)

    def upload(self, release, path):
        self.event("before" + path.suffix)
        target = self.releases[release["tag_name"]]
        assert not any(item["name"] == path.name for item in target["assets"])
        target["assets"].append(dict(name=path.name, state="uploaded", size=path.stat().st_size,
                                     digest="sha256:" + hashlib.sha256(path.read_bytes()).hexdigest()))
        self.event("after" + path.suffix)

    def edit(self, release, title, body, stable):
        self.event("before edit")
        self.releases[release["tag_name"]].update(name=title, body=body, draft=False, prerelease=not stable)
        self.event("after edit")

    def remove(self, asset):
        self.event("cleanup")
        for release in self.releases.values():
            if asset in release["assets"]:
                release["assets"].remove(asset)
                return
        raise AssertionError("Unknown asset")


class PublicationTest(Repo):
    def setUp(self):
        super().setUp()
        self.service = Releases()
        self.directory = self.root.parent / "artifacts"
        self.directory.mkdir()
        path = self.root / "state.json"
        path.write_text(json.dumps(self.state))
        seed = self.change()
        self.git("push", "-q", "origin", f"{seed}:refs/heads/release-state")
        self.git("reset", "--hard", self.base)
        self.push()

    def push(self):
        self.git("push", "-q", "--force", "origin", "main", "--tags")

    def worker(self, **kwargs):
        return Publisher(Ledger(self.root, "main"), self.service, "native", **kwargs)

    def evidence(self, record):
        assets = {}
        for name in sorted(inventory(record)):
            data = (name + record["source"]).encode()
            (self.directory / name).write_bytes(data)
            assets[name] = dict(size=len(data), digest="sha256:" + hashlib.sha256(data).hexdigest())
        return dict(runtime="a" * 64, assets=assets)

    def publish(self, **kwargs):
        worker = self.worker(**kwargs)
        record = worker.plan()
        if record:
            worker.promote(worker.ledger.rev, self.directory, self.evidence(record))
        return record

    def test_stable_and_rolling(self):
        self.assertIsNone(self.publish())
        self.assertEqual(self.service.events, [])
        source = self.change("module/runtime")
        self.change("docs/after")
        self.push()
        first = self.publish()
        self.assertEqual((first["source"], first["app"], first["module"]), (source, 114, 1051))
        self.assertTrue(self.service.view("rolling")["prerelease"])
        events = self.service.events.copy()
        self.assertIsNone(self.publish())
        self.assertEqual(self.service.events, events)
        self.change("app/src/main/resource")
        self.push()
        second = self.publish()
        self.assertEqual((second["app"], second["module"], second["module_name"]), (115, 1051, first["name"]))
        self.assert_downloads(second)
        self.git("tag", "v1.1.0")
        self.push()
        stable = self.publish()
        self.assertEqual((stable["app"], stable["module"], stable["name"]), (116, 1051, "1.1.0"))
        self.assertFalse(self.service.view("v1.1.0")["prerelease"])
        self.assert_downloads(stable)
        self.assertIsNone(self.publish())
        anchor = self.service.view("rolling")
        self.assertEqual(anchor["assets"], [])
        self.assertIn("v1.1.0", anchor["body"])
        self.change("module/b")
        self.push()
        self.assertIn("1.1.0+1.", self.publish()["name"])
        self.assertEqual(self.service.view("rolling")["id"], anchor["id"])
        self.assertIsNone(self.publish(requested="v1.1.0"))

    def assert_downloads(self, record):
        release = self.service.view(record["channel"])
        self.assertEqual({a["name"] for a in release["assets"]}, {artifact_name(record, abi) for abi in toolchain.ABIS})
        body = release["body"]
        self.assertTrue(selected(release, record))
        self.assertIn("adb shell getprop ro.product.cpu.abi", body)
        self.assertIn(record["signer"], body)
        self.assertNotRegex(body, r"\.(idsig|sha256)")
        for name, data in record["assets"].items():
            self.assertIn(f"/releases/download/{record['channel']}/{name}) | `{data['digest'][7:]}`", body)

    def test_tag_is_private_until_all_apks_match(self):
        self.change("module/first")
        self.git("tag", "v1.1.0")
        self.push()
        record = self.worker().plan()
        record.update(self.evidence(record))
        body = notes(self.root, self.service.repo, record)
        self.service.interrupt = "after.apk"
        with self.assertRaises(ConnectionError):
            publish_tag(self.service, self.directory, record, body)
        self.assertTrue(self.service.view("v1.1.0")["draft"])
        self.service.releases["v1.1.0"]["assets"].append(dict(name=artifact_name(record) + ".idsig"))
        publish_tag(self.service, self.directory, record, body)
        release = self.service.view("v1.1.0")
        self.assertFalse(release["draft"])
        self.assert_downloads(record)
        publish_tag(self.service, self.directory, record, body)
        self.assertEqual(self.service.view("v1.1.0"), release)
        record["assets"][artifact_name(record)]["size"] += 1
        with self.assertRaisesRegex(ValueError, "mismatched"):
            publish_tag(self.service, self.directory, record, body)
        self.assertEqual(self.service.view("v1.1.0"), release)

    def test_single_package_history_never_allows_partial_new_publication(self):
        validate(self.state)
        self.change("module/new")
        self.push()
        worker = self.worker()
        record = worker.plan()
        evidence = self.evidence(record)
        del evidence["assets"][artifact_name(record, "x86_64")]
        with self.assertRaisesRegex(ValueError, "Incomplete release inventory"):
            worker.promote(worker.ledger.rev, self.directory, evidence)
        self.assertIsNone(self.service.view("rolling"))
        self.publish()
        state = self.worker().state
        validate(state)
        del state["published"]["rolling"]["assets"][artifact_name(record, "armeabi-v7a")]
        with self.assertRaisesRegex(ValueError, "Incomplete release inventory"):
            validate(state)

    def test_recovery_at_every_public_write(self):
        self.change("module/first")
        self.push()
        self.service.interrupt = "draft"
        with self.assertRaises(ConnectionError):
            self.publish()
        self.publish()
        for fault in ("before.apk", "after.apk", "before edit", "after edit", "cleanup"):
            with self.subTest(fault=fault):
                before = self.service.view("rolling")
                self.change("module/next")
                self.push()
                self.service.interrupt = fault
                with self.assertRaises(ConnectionError):
                    self.publish()
                if fault not in ("after edit", "cleanup"):
                    self.assertEqual(self.service.view("rolling")["body"], before["body"])
                self.publish()
                current = self.worker().state["current"]
                release = self.service.view("rolling")
                self.assertTrue(selected(release, current))
                self.assertEqual(set(current["assets"]), {a["name"] for a in release["assets"]})
                self.assertEqual(current["source"], self.git("rev-parse", "HEAD"))

    def test_historical_ledger_and_rolling_cleanup(self):
        self.assertEqual(set(self.worker().state["current"]["assets"]), {"TailDroid-1.0.0.apk"})
        self.change("module/first")
        self.push()
        prior = self.publish()
        release = self.service.releases["rolling"]
        extras = [dict(name="TailDroid-guide.apk"), dict(name="TailDroid-manual.apk.sha256")]
        release["assets"].extend(extras)
        release["assets"].append(dict(name=artifact_name(prior) + ".sha256"))
        self.change("module/next")
        self.push()
        new = self.publish()
        self.assertEqual({a["name"] for a in release["assets"]}, inventory(new) | {a["name"] for a in extras})
        self.git("tag", "v1.1.0")
        self.push()
        self.publish()
        self.publish()
        self.assertEqual(release["assets"], extras)

    def test_single_apk_ledger_replay_is_read_only(self):
        record = self.worker().state["published"]["v1.0.0"]
        apk = "TailDroid-1.0.0.apk"
        asset = dict(name=apk, state="uploaded", **record["assets"][apk])
        self.service.releases["v1.0.0"] = dict(id=record["release_id"], draft=False, assets=[asset])
        self.assertIsNone(self.publish(requested="v1.0.0"))
        asset["digest"] = "sha256:" + "f" * 64
        with self.assertRaisesRegex(ValueError, "mismatched"):
            self.publish(requested="v1.0.0")
        self.assertEqual(self.service.events, [])

    def test_rolling_anchor_retry_preserves_foreign_files_before_any_mutation(self):
        self.change("module/first")
        self.push()
        self.service.interrupt = "after.apk"
        with self.assertRaises(ConnectionError):
            self.publish()
        state = self.worker().state
        release = self.service.releases["rolling"]
        self.assertEqual(state["anchor"], release["id"])
        pending = state["pending"]
        release["assets"].append(dict(name=artifact_name(pending) + ".idsig"))
        old = dict(pending, app=pending["app"] - 1)
        for name in ("manual.txt", artifact_name(old) + ".idsig"):
            with self.subTest(name=name):
                release["assets"].append(dict(name=name))
                before = self.service.view("rolling")
                events = self.service.events.copy()
                with self.assertRaisesRegex(ValueError, "Unexpected draft assets"):
                    self.publish()
                self.assertEqual(self.service.view("rolling"), before)
                self.assertEqual(self.service.events, events)
                release["assets"].pop()
        release["id"] += 1
        with self.assertRaisesRegex(ValueError, "Lost rolling anchor"):
            self.publish()
        release["id"] = state["anchor"]
        release["body"] = "Editor-owned draft"
        with self.assertRaisesRegex(ValueError, "Unmanaged release draft"):
            self.publish()
        release["body"] = "TailDroid staging"
        self.assertEqual(self.publish()["app"], pending["app"])
        self.assert_downloads(pending)

    def check_draft_upload_race(self, channel):
        self.change("module/first")
        if channel != "rolling":
            self.git("tag", channel)
        self.push()
        upload = self.service.upload

        def inject(release, path):
            upload(release, path)
            assets = self.service.releases[channel]["assets"]
            if len(assets) == len(toolchain.ABIS):
                assets.append(dict(name="manual.txt"))

        with patch.object(self.service, "upload", side_effect=inject), self.assertRaisesRegex(ValueError, "Unexpected draft assets"):
            self.publish()
        release = self.service.releases[channel]
        self.assertTrue(release["draft"])
        self.assertEqual(release["assets"].pop(), dict(name="manual.txt"))
        self.assert_downloads(self.publish())
        self.assertEqual(self.service.events.count("after.apk"), len(toolchain.ABIS))

    def test_first_rolling_upload_race(self):
        self.check_draft_upload_race("rolling")

    def test_tag_upload_race(self):
        self.check_draft_upload_race("v1.1.0")

    def test_unrelated_draft_asset_blocks_tag(self):
        self.change("module/first")
        self.git("tag", "v1.1.0")
        self.push()
        record = self.worker().plan()
        self.service.draft(record)
        release = self.service.releases["v1.1.0"]
        release["assets"].append(dict(name="manual.txt"))
        with self.assertRaisesRegex(ValueError, "Unexpected draft assets"):
            self.publish()
        self.assertTrue(release["draft"])
        self.assertEqual(release["assets"], [dict(name="manual.txt")])

    def test_stale_writers_and_late_docs(self):
        self.change("module/a")
        self.push()
        first, conflict = self.worker(), self.worker()
        old = first.plan()
        with self.assertRaises(subprocess.CalledProcessError):
            conflict.ledger.save(conflict.state, "racing writer")
        self.change("module/b")
        self.push()
        with self.assertRaisesRegex(ValueError, "Superseded"):
            first.promote(first.ledger.rev, self.directory, self.evidence(old))
        latest = self.worker()
        new = latest.plan()
        self.change("README.md")
        self.push()
        latest.promote(latest.ledger.rev, self.directory, self.evidence(new))
        with self.assertRaisesRegex(ValueError, "writer"):
            first.promote(first.ledger.rev, self.directory, self.evidence(old))
        self.assertTrue(selected(self.service.view("rolling"), new))

    def test_tag_race(self):
        self.change("app/src/main/item")
        self.push()
        worker = self.worker()
        record = worker.plan()
        self.git("tag", "v1.2.0")
        self.push()
        with self.assertRaisesRegex(ValueError, "Superseded"):
            worker.promote(worker.ledger.rev, self.directory, self.evidence(record))
        self.assertEqual(self.publish()["channel"], "v1.2.0")
        self.assertIsNone(self.publish())

    def test_rewrite_recovery_and_return(self):
        source = self.change("module/a")
        self.push()
        first = self.publish()
        self.change("module/b")
        self.push()
        self.publish()
        for target in (None, source):
            self.git("reset", "--hard", target or self.base)
            if target is None:
                self.change("module/other")
                self.change("module/another")
            self.push()
            worker = self.worker()
            with self.assertRaisesRegex(ValueError, "rewritten"):
                worker.plan()
            with self.assertRaises(ValueError):
                self.publish(recovery=worker.tip + "@wrong")
            recovered = self.publish(recovery=worker.tip + "@" + worker.ledger.rev)
            self.assertGreater(recovered["app"], worker.state["app_floor"])
            self.assertGreater(recovered["module"], worker.state["module_floor"])
        self.assertEqual(recovered["name"], first["name"])
        self.assertIsNone(self.publish())

    def test_corruption_and_changed_rebuild(self):
        self.change("app/src/main/title")
        self.push()
        worker = self.worker()
        record = worker.plan()
        evidence = self.evidence(record)
        with self.assertRaisesRegex(ValueError, "Runtime drift"):
            worker.promote(worker.ledger.rev, self.directory, dict(evidence, runtime="f" * 64))
        (self.directory / artifact_name(record)).write_bytes(b"corrupt")
        with self.assertRaisesRegex(ValueError, "mismatched"):
            worker.promote(worker.ledger.rev, self.directory, evidence)
        self.assertTrue(self.service.view("rolling")["draft"])
        evidence = copy.deepcopy(evidence)
        evidence["assets"][artifact_name(record)]["size"] += 1
        with self.assertRaisesRegex(ValueError, "Rebuilt bytes differ"):
            worker.promote(worker.ledger.rev, self.directory, evidence)
        before = self.service.view("rolling")
        with self.assertRaisesRegex(ValueError, "Unexpected draft assets"):
            self.publish()
        self.assertEqual(self.service.view("rolling"), before)
        # The operator archives the quarantined files before retrying the new reservation.
        self.service.releases["rolling"]["assets"].clear()
        self.assertGreater(self.publish()["app"], record["app"])

    def test_numeric_order_and_short_hash_collision(self):
        for _ in range(9):
            self.change("app/src/main/res/data")
        self.push()
        first = self.publish()
        self.change("app/src/main/res/data")
        self.push()
        second = self.publish()
        self.assertIn("+9.", first["name"])
        self.assertIn("+10.", second["name"])
        self.assertGreater(second["app"], first["app"])
        self.assertEqual(second["module"], first["module"])
        worker = self.worker()
        source = worker.candidate().source
        worker.state["published"]["rolling"]["source"] = source[:7] + "1" * 33
        self.assertEqual(worker.plan()["source"], source)

    def test_wrong_certificate(self):
        self.change("module/a")
        self.push()
        record = self.worker().plan()
        result = "\n".join(f"Verified using v{n} scheme (APK Signature Scheme v{n}): true" for n in (2, 3))
        result += "\nNumber of signers: 1"
        with (patch("scripts.rolling_release.verify_release.verify"),
              patch("scripts.rolling_release.packaging.read_apk_version", return_value=(114, record["name"])),
              patch("scripts.rolling_release.packaging.read_apk_module_version", return_value=(1051, record["name"])),
              patch("scripts.rolling_release.toolchain.find_build_tool", return_value="apksigner"),
              patch("scripts.rolling_release.toolchain.run_checked", return_value=result + "\nSigner #1 certificate SHA-256 digest: " + "c" * 64),
              self.assertRaisesRegex(ValueError, "certificate")):
            inspect(self.root, Path(artifact_name(record)), record)
