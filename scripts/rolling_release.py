"""Git-backed publication transactions. Only the serialized publisher may write."""

from __future__ import annotations

import hashlib
import json
import re
import subprocess
import zipfile
from dataclasses import asdict
from pathlib import Path

from . import package_two_in_one as packaging, toolchain, verify_release
from .release_version import PREVIEW, STABLE, choose, git, reserve

STATE = "refs/heads/release-state"
MARK = "<!-- taildroid-generation: "


def check(condition: bool, reason: str) -> None:
    if not condition:
        raise ValueError(reason)


def validate(state: dict) -> None:
    current = state["current"]
    check(state["schema"] == 1 and bool(state["bases"]), "Missing verified baseline")
    check(0 < current["app"] <= state["app_floor"] <= 2_100_000_000 and
          0 < current["module"] <= state["module_floor"] < 2**31, "Invalid release floors")
    check(toolchain.valid_version(current["module_name"]), "Invalid module baseline")
    for key in ("snapshot", "runtime", "signer"):
        check(bool(re.fullmatch("[0-9a-f]{64}", current[key])), f"Invalid {key} baseline")
    for record in [current, *state["published"].values()]:
        check(record["signer"] == current["signer"] and 0 < record["app"] <= state["app_floor"]
              and 0 < record["module"] <= state["module_floor"] and record["release_id"] > 0
              and valid_inventory(record), "Incomplete release inventory")
    if pending := state.get("pending"):
        check(pending["app"] == state["app_floor"] and pending["app"] > current["app"]
              and pending["module"] <= state["module_floor"] and pending["signer"] == current["signer"],
              "Invalid reservation")
        if "assets" in pending:
            check(valid_inventory(pending), "Incomplete release inventory")
    check(all(tag in state["published"] and state["published"][tag]["source"] == source
              for tag, source in state["bases"].items()), "Unverified stable base")


class Ledger:
    def __init__(self, root: Path, branch: str):
        self.root = root
        self.branch = branch
        self.rev = ""

    def refresh(self) -> str:
        ref = f"refs/heads/{self.branch}"
        git(self.root, "fetch", "--quiet", "--force", "--prune", "origin", f"{ref}:refs/release/tip",
            f"{STATE}:refs/release/state", "+refs/tags/*:refs/tags/*")
        remote = git(self.root, "rev-parse", "refs/release/state")
        check(not self.rev or remote == self.rev, "Another writer changed the ledger")
        self.rev = remote
        return git(self.root, "rev-parse", "refs/release/tip")

    def read(self) -> dict:
        state = json.loads(git(self.root, "show", f"{self.rev}:state.json"))
        validate(state)
        # Schema 1 used to include verification files. Keep only the original APK evidence.
        for record in [state["current"], *state["published"].values(), state.get("pending")]:
            if record and "assets" in record:
                record["assets"] = {k: v for k, v in record["assets"].items() if k.endswith(".apk")}
        return state

    def save(self, state: dict, message: str) -> None:
        validate(state)
        blob = git(self.root, "hash-object", "-w", "--stdin", data=json.dumps(state, indent=2).encode())
        tree = git(self.root, "mktree", data=f"100644 blob {blob}\tstate.json\n".encode())
        commit = git(self.root, "-c", "user.name=TailDroid Release", "-c", "user.email=release@users.noreply.github.com",
                     "commit-tree", tree, "-p", self.rev, "-m", message)
        git(self.root, "push", "--quiet", f"--force-with-lease={STATE}:{self.rev}", "origin", f"{commit}:{STATE}")
        self.rev = commit


class GitHub:
    def __init__(self, repo: str):
        self.repo = repo
        self.path = f"repos/{repo}/releases"

    def api(self, path: str, method: str = "GET", body: dict | None = None):
        args = ["gh", "api", path, "--method", method]
        if body is not None:
            args.extend(["--input", "-"])
        result = subprocess.check_output(args, input=json.dumps(body).encode() if body is not None else None)
        return json.loads(result) if result else None

    def view(self, tag: str) -> dict | None:
        page = 1
        while True:
            releases = self.api(f"{self.path}?per_page=100&page={page}")
            for release in releases:
                if release["tag_name"] == tag:
                    return self.api(f"{self.path}/{release['id']}")
            if len(releases) < 100:
                return None
            page += 1

    def draft(self, record: dict) -> dict:
        return self.api(self.path, "POST", {"tag_name": record["channel"], "draft": True, "body": "TailDroid staging",
                        "target_commitish": record["source"], "prerelease": record["channel"] == "rolling"
                        or bool(PREVIEW.fullmatch(record["channel"])), "make_latest": "false"})

    def upload(self, release: dict, path: Path) -> None:
        url = f"https://uploads.github.com/{self.path}/{release['id']}/assets?name={path.name}"
        subprocess.run(["gh", "api", url, "-X", "POST", "-H", "Content-Type: application/octet-stream",
                        "--input", str(path), "--silent"], check=True)

    def edit(self, release: dict, title: str, body: str, stable: bool) -> None:
        self.api(f"{self.path}/{release['id']}", "PATCH", {"name": title, "body": body, "draft": False,
                 "prerelease": not stable, "make_latest": "true" if stable else "false"})

    def remove(self, asset: dict) -> None:
        self.api(f"{self.path}/assets/{asset['id']}", "DELETE")


def artifact_name(record: dict, abi: str = toolchain.ABIS[0]) -> str:
    suffix = f"c{record['app']}" if record["channel"] == "rolling" else None
    return toolchain.two_in_one_apk_name("release", record["name"], suffix, abi=abi)


def inventory(record: dict) -> set[str]:
    if "abis" in record:
        check(record["abis"] == list(toolchain.ABIS), "Incomplete ABI set")
        names = [artifact_name(record, abi) for abi in toolchain.ABIS]
    else:
        # Historical single-APK records predate ABI suffixes.
        names = [artifact_name(record).removesuffix("-arm64-v8a.apk") + ".apk"]
    return set(names)


def sidecars(names: set[str]) -> set[str]:
    return {name + ext for name in names for ext in (".sha256", ".idsig")}


def valid_inventory(record: dict) -> bool:
    names = inventory(record)
    return set(record["assets"]) in (names, names | sidecars(names))


def inspect_set(root: Path, directory: Path, record: dict, *, apk_only: bool = False) -> dict:
    check(record.get("abis") == list(toolchain.ABIS), "Incomplete ABI set")
    digest = hashlib.sha256()
    assets = {}
    for abi in toolchain.ABIS:
        evidence = inspect(root, directory / artifact_name(record, abi), record, apk_only=apk_only)
        digest.update(abi.encode() + b"\0" + bytes.fromhex(evidence["runtime"]))
        assets.update(evidence["assets"])
    check(set(assets) == inventory(record), "Incomplete release inventory")
    return {"runtime": digest.hexdigest(), "assets": assets}


def certificate(root: Path, apk: Path) -> str:
    result = toolchain.run_checked([toolchain.find_build_tool(root, "apksigner"), "verify", "--verbose",
                                    "--print-certs", "--min-sdk-version", "24", apk], capture=True)
    for scheme in (2, 3):
        check(f"Verified using v{scheme} scheme (APK Signature Scheme v{scheme}): true" in result,
              f"Missing v{scheme} signature")
    # Build Tools 37 switched from “Signer #1” to “V3.0 Signer:” in verbose output.
    certs = re.findall(r"^(?:Signer #\d+|V\d+\.\d+ Signer:) certificate SHA-256 digest: ([0-9a-f]{64})$", result, re.M)
    check("Number of signers: 1" in result.splitlines() and len(certs) == 1, "Expected one release certificate")
    return certs[0]


def inspect(root: Path, apk: Path, record: dict, *, apk_only: bool = False) -> dict:
    check(apk.name in inventory(record) and apk.suffix == ".apk", "Unexpected APK filename")
    legacy = "abis" not in record
    if apk_only:
        # Historical imports alone can lack detached signatures. certificate() still enforces v2/v3.
        verify_release.verify_contents(root, apk, legacy=legacy)
        toolchain.run_checked([toolchain.find_build_tool(root, "zipalign"), "-c", "-P", "16", "-v", "4", apk])
    else:
        verify_release.verify(root, apk, legacy=legacy)
    check(packaging.read_apk_version(root, apk) == (record["app"], record["name"]) and
          packaging.read_apk_module_version(root, apk) == (record["module"], record["module_name"]),
          "APK differs from reservation")
    check(certificate(root, apk) == record["signer"], "Unexpected release certificate")
    digest = hashlib.sha256()
    with zipfile.ZipFile(apk) as archive:
        for name in sorted(set(packaging.PAYLOAD_ENTRIES) - {"module.prop", "THIRD_PARTY_NOTICES.txt"}):
            digest.update(name.encode() + b"\0" + hashlib.sha256(archive.read(name)).digest())
    return {"runtime": digest.hexdigest(), "assets": {apk.name: {"size": apk.stat().st_size,
            "digest": "sha256:" + toolchain.sha256_digest(apk)}}}


def matches(asset: dict, expected: dict) -> bool:
    return asset.get("state") == "uploaded" and all(asset.get(k) == v for k, v in expected.items())


def verify_assets(release: dict, record: dict) -> None:
    assets = {a["name"]: a for a in release["assets"]}
    check(all(name in assets and matches(assets[name], expected) for name, expected in record["assets"].items()),
          "Incomplete or mismatched release assets")


def marker(record: dict) -> str:
    return f"{MARK}{record['app']} {record['source']} -->"


def selected(release: dict | None, record: dict) -> bool:
    return bool(release and not release["draft"] and (release["body"] or "").endswith(marker(record)))


def notes(root: Path, repo: str, record: dict) -> str:
    lines = []
    if record["channel"] == "rolling":
        lines.append("Rolling prerelease. Automatic source archives point to the channel anchor. Use the source link below.")
    else:
        text = git(root, "show", record["source"] + ":CHANGELOG.md")
        match = re.search(rf"^## \[{re.escape(record['name'])}\][^\n]*\n(.*?)(?=^## \[|^\[[^\]]+\]:|\Z)", text, re.M | re.S)
        if match:
            # Old tagged changelogs can still describe the former public sidecars.
            lines.append(re.sub(r"(?<=\. )[^.\n]*`\.sha256` and `\.idsig`[^.\n]*\. ", "", match[1]).strip())
    if "abis" in record and not any("ro.product.cpu.abi" in line for line in lines):
        lines.append("Run `adb shell getprop ro.product.cpu.abi` and download the matching APK.")
    rows = ["| APK | SHA-256 |", "| --- | --- |"]
    for name, data in record["assets"].items():
        if name.endswith(".apk"):
            url = f"https://github.com/{repo}/releases/download/{record['channel']}/{name}"
            rows.append(f"| [{name}]({url}) | `{data['digest'].removeprefix('sha256:')}` |")
    lines.extend(["\n".join(rows), f"Signing certificate SHA-256 `{record['signer']}`",
                  f"[Source `{record['source']}`](https://github.com/{repo}/commit/{record['source']}) · "
                  f"Base `{record['tag']}` at `{record['base']}` · Policy {record['policy']}\n\n"
                  f"Companion app {record['app']} · Root module {record['module_name']} ({record['module']})"])
    return "\n\n".join([*lines, marker(record)])


def verify_selection(release: dict, repo: str, record: dict, body: str, *, historical: bool) -> None:
    verify_assets(release, record)
    if historical and release["body"] != body:
        # A pre-cutover edit may have succeeded before the ledger write, or been manually pruned.
        text = release["body"] or ""
        check(selected(release, record) and f"Signer SHA-256 `{record['signer']}`" in text and all(
            f"[{name}](https://github.com/{repo}/releases/download/{record['channel']}/{name}) `{data['digest']}`" in text
            for name, data in record["assets"].items()), "Release notes differ from reservation")
        return
    check(release["body"] == body, "Release notes differ from reservation")
    obsolete = sidecars(inventory(record))
    check(not any(a["name"] in obsolete for a in release["assets"]), "Unexpected verification files")


def stage(service: GitHub, directory: Path, record: dict, release: dict, previous: dict | None = None) -> dict:
    names = inventory(record)
    check(record["assets"].keys() == names, "Incomplete release inventory")
    staged = {a["name"]: a for a in release["assets"]}
    obsolete = sidecars(names)
    if release["draft"]:
        check(staged.keys() <= names | obsolete, "Unexpected draft assets")
    for name in obsolete & staged.keys():
        service.remove(staged[name])
    for name, expected in record["assets"].items():
        if name in staged:
            if matches(staged[name], expected):
                continue
            check(not previous or name not in previous["assets"], "Cannot replace active asset")
            service.remove(staged[name])
        service.upload(release, directory / name)
    result = service.view(record["channel"])
    check(result and result["id"] == release["id"] and result["body"] == release["body"] and
          result["draft"] == release["draft"], "Release changed")
    verify_assets(result, record)
    check(not any(a["name"] in obsolete for a in result["assets"]), "Unexpected verification files")
    if release["draft"]:
        # verify_assets already matched every required APK. No other files may go public.
        check(len(result["assets"]) == len(names), "Unexpected draft assets")
    if previous:
        verify_assets(result, previous)
    return result


def publish_tag(service: GitHub, directory: Path, record: dict, body: str) -> None:
    """Pre-migration tags only. Keep a partial upload private and never rewrite a live release."""
    tag = record["channel"]
    check(STABLE.fullmatch(tag) or PREVIEW.fullmatch(tag), "Invalid release tag")
    check(record.get("abis") == list(toolchain.ABIS) and set(record["assets"]) == inventory(record),
          "Incomplete release inventory")
    release = service.view(tag) or service.draft(record)
    if release["draft"]:
        check(release["body"] == "TailDroid staging", "Unmanaged release draft")
        staged = stage(service, directory, record, release)
        service.edit(staged, f"TailDroid {tag}", body, bool(STABLE.fullmatch(tag)))
    result = service.view(tag)
    check(result and result["id"] == release["id"] and not result["draft"] and
          result["prerelease"] == bool(PREVIEW.fullmatch(tag)), "Published release differs from tag")
    verify_selection(result, service.repo, record, body, historical=not release["draft"])


class Publisher:
    def __init__(self, ledger: Ledger, service: GitHub, native: str, requested: str = "", recovery: str = ""):
        self.ledger = ledger
        self.service = service
        self.root = ledger.root
        self.native = native
        self.requested = requested
        self.recovery = recovery
        self.tip = ledger.refresh()
        self.state = ledger.read()

    def candidate(self):
        approved = self.recovery == self.tip + "@" + self.ledger.rev or (
            self.state.get("pending", {}).get("reviewed_tip") == self.tip
        )
        return choose(self.root, self.tip, self.state, self.requested, approved)

    def finish(self, record: dict, release: dict, *, recovering: bool = False) -> None:
        check(selected(release, record) and release["id"] == record["release_id"], "Selection changed")
        tag = record["channel"]
        check(release["prerelease"] == (not STABLE.fullmatch(tag)), "Incorrect release channel")
        verify_selection(release, self.service.repo, record, notes(self.root, self.service.repo, record),
                         historical=recovering)
        self.state["published"][tag] = self.state["current"] = record
        if STABLE.fullmatch(tag):
            self.state["bases"][tag] = record["source"]
        self.state.pop("pending")
        self.ledger.save(self.state, f"Publish {record['name']} ({record['app']})")
        if tag == "rolling":
            self.cleanup(release, record["assets"])

    def cleanup(self, release: dict, keep: dict) -> None:
        for asset in release["assets"]:
            if f"/{asset['name']})" in release["body"]:
                continue
            if asset["name"] not in keep and re.fullmatch(
                r"TailDroid-\d+\.\d+\.\d+-plus-[1-9]\d*\.[0-9a-f]{7}-c[1-9]\d*"
                rf"(?:-(?:{'|'.join(toolchain.ABIS)}))?\.apk(?:\.sha256|\.idsig)?", asset["name"]
            ):
                self.service.remove(asset)

    def retire(self) -> None:
        old = self.state["published"].get("rolling")
        if not old:
            return
        stable = next(reversed(self.state["bases"]))
        release = self.service.view("rolling")
        check(release and release["id"] == old["release_id"], "Lost rolling Release")
        target = f"[Install {stable}](https://github.com/{self.service.repo}/releases/tag/{stable})"
        if release["body"] != target:
            check(selected(release, old), "Unknown rolling selection")
            self.service.edit(release, f"TailDroid rolling — {stable}", target, False)
            release = self.service.view("rolling")
        check(release["body"] == target and release["prerelease"], "Failed to retire rolling selection")
        self.cleanup(release, {})
        del self.state["published"]["rolling"]
        self.ledger.save(self.state, "Retire rolling selection")

    def plan(self) -> dict | None:
        state = self.state
        pending = state.get("pending")
        if pending and "assets" in pending:
            release = self.service.view(pending["channel"])
            if selected(release, pending):
                self.finish(pending, release, recovering=True)
                pending = None
        candidate = self.candidate()
        if not candidate:
            if self.recovery == self.tip + "@" + self.ledger.rev:
                state.update(tip=self.tip)
                self.ledger.save(state, "Confirm reviewed history at stable tip")
            if pending:
                state.pop("pending")
                self.ledger.save(state, "Supersede pending reservation")
            self.retire()
            return None
        previous = state["published"].get(candidate.channel)
        if previous and all(previous[k] == v for k, v in asdict(candidate).items()):
            if self.recovery == self.tip + "@" + self.ledger.rev:
                state.update(tip=self.tip)
                state.pop("pending", None)
                self.ledger.save(state, "Confirm reviewed history at current identity")
            release = self.service.view(candidate.channel)
            check(release and not release["draft"] and release["id"] == previous["release_id"], "Release missing")
            verify_assets(release, previous)
            if candidate.channel == "rolling":
                check(selected(release, previous), "Rolling selection changed")
                self.cleanup(release, previous["assets"])
            return None
        if previous and candidate.channel != "rolling":
            raise ValueError("Tag moved")
        if pending and all(pending[k] == v for k, v in asdict(candidate).items()) and pending["native"] == self.native:
            if self.recovery == self.tip + "@" + self.ledger.rev:
                pending["reviewed_tip"] = state["tip"] = self.tip
                self.ledger.save(state, "Confirm reviewed pending generation")
            return pending
        record = reserve(self.root, candidate, state, self.native)
        record["abis"] = list(toolchain.ABIS)
        record["signer"] = state["current"]["signer"]
        if self.recovery == self.tip + "@" + self.ledger.rev:
            record["reviewed_tip"] = self.tip
        state.update(pending=record, tip=self.tip, app_floor=record["app"],
                     module_floor=max(state["module_floor"], record["module"]))
        self.ledger.save(state, f"Reserve {record['name']} ({record['app']})")
        return record

    def promote(self, revision: str, directory: Path, evidence: dict) -> None:
        check(self.ledger.rev == revision, "Stale reservation")
        record = self.state["pending"]
        check(record.get("abis") == list(toolchain.ABIS) and set(evidence["assets"]) == inventory(record),
              "Incomplete release inventory")
        prior = self.state["current"]
        check(record["module"] != prior["module"] or evidence["runtime"] == prior["runtime"], "Runtime drift")
        tag = record["channel"]
        release = self.service.view(tag)
        if selected(release, record):
            self.finish(record, release, recovering=True)
            return
        self.guard(record)
        previous = self.state["published"].get(tag)
        if previous:
            check(selected(release, previous) and release["id"] == previous["release_id"], "Unexpected selection")
            verify_assets(release, previous)
        elif release:
            anchor = self.state.get("anchor") if tag == "rolling" else None
            if anchor is not None:
                check(release["id"] == anchor, "Lost rolling anchor")
            if release["draft"]:
                check(release["body"] == "TailDroid staging", "Unmanaged release draft")
            else:
                check(anchor is not None, "Refusing to replace an unmanaged release")
        if release is None:
            check(tag != "rolling" or not self.state.get("anchor"), "Lost rolling anchor")
            release = self.service.draft(record)
        if "assets" in record and record["assets"] != evidence["assets"]:
            self.state.pop("pending")
            self.ledger.save(self.state, "Quarantine changed staged bytes")
            raise ValueError("Rebuilt bytes differ, rerun for a fresh reservation")
        if tag == "rolling":
            self.state["anchor"] = release["id"]
        record.update(evidence, release_id=release["id"])
        self.ledger.save(self.state, "Stage verified release assets")
        stage(self.service, directory, record, release, previous)
        body = notes(self.root, self.service.repo, record)
        self.guard(record)
        self.service.edit(release, f"TailDroid v{record['name']}", body, bool(STABLE.fullmatch(tag)))
        self.finish(record, self.service.view(tag))

    def guard(self, record: dict) -> None:
        self.tip = self.ledger.refresh()
        candidate = self.candidate()
        check(candidate and all(record[k] == v for k, v in asdict(candidate).items()), "Superseded generation")
