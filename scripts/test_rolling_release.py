"""Run the actual publisher against local bare Git and a fault-injecting Release service."""

import copy
import hashlib
import json
import subprocess
from pathlib import Path
from unittest.mock import patch

from .release_ci import release_route
from .rolling_release import Ledger, Publisher, artifact_name, inspect, inventory, publish_tag, selected, validate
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
        self.assertEqual(len(self.service.view("rolling")["assets"]), 9)
        self.git("tag", "v1.1.0")
        self.push()
        stable = self.publish()
        self.assertEqual((stable["app"], stable["module"], stable["name"]), (116, 1051, "1.1.0"))
        self.assertFalse(self.service.view("v1.1.0")["prerelease"])
        self.assertEqual(len(self.service.view("v1.1.0")["assets"]), 9)
        self.assertIsNone(self.publish())
        anchor = self.service.view("rolling")
        self.assertEqual(anchor["assets"], [])
        self.assertIn("v1.1.0", anchor["body"])
        self.change("module/b")
        self.push()
        self.assertIn("1.1.0+1.", self.publish()["name"])
        self.assertEqual(self.service.view("rolling")["id"], anchor["id"])
        self.assertIsNone(self.publish(requested="v1.1.0"))

    def test_tag_is_private_until_all_nine_assets_match(self):
        self.change("module/first")
        self.git("tag", "v1.1.0")
        self.push()
        record = self.worker().plan()
        record.update(self.evidence(record))
        self.service.interrupt = "after.idsig"
        with self.assertRaises(ConnectionError):
            publish_tag(self.service, self.directory, record, "notes")
        self.assertTrue(self.service.view("v1.1.0")["draft"])
        publish_tag(self.service, self.directory, record, "notes")
        release = self.service.view("v1.1.0")
        self.assertFalse(release["draft"])
        self.assertEqual({a["name"] for a in release["assets"]},
                         {f"TailDroid-1.1.0-{abi}.apk{ext}" for abi in ("arm64-v8a", "x86_64", "armeabi-v7a")
                          for ext in ("", ".sha256", ".idsig")})
        publish_tag(self.service, self.directory, record, "notes")
        self.assertEqual(self.service.view("v1.1.0"), release)
        record["assets"][artifact_name(record)]["size"] += 1
        with self.assertRaisesRegex(ValueError, "mismatched"):
            publish_tag(self.service, self.directory, record, "notes")
        self.assertEqual(self.service.view("v1.1.0"), release)

    def test_single_package_history_never_allows_partial_new_publication(self):
        validate(self.state)
        self.change("module/new")
        self.push()
        worker = self.worker()
        record = worker.plan()
        evidence = self.evidence(record)
        del evidence["assets"][artifact_name(record, "x86_64") + ".idsig"]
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
        for fault in ("before.apk", "after.apk", "before.sha256", "after.sha256", "before.idsig", "after.idsig",
                      "before edit", "after edit", "cleanup"):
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
        (self.directory / (artifact_name(record) + ".idsig")).write_bytes(b"corrupt")
        with self.assertRaisesRegex(ValueError, "mismatched"):
            worker.promote(worker.ledger.rev, self.directory, evidence)
        self.assertTrue(self.service.view("rolling")["draft"])
        evidence = copy.deepcopy(evidence)
        evidence["assets"][artifact_name(record)]["size"] += 1
        with self.assertRaisesRegex(ValueError, "Rebuilt bytes differ"):
            worker.promote(worker.ledger.rev, self.directory, evidence)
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
