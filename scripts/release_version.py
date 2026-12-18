"""Resolve official release identities against a complete, trusted Git snapshot."""

from __future__ import annotations

import hashlib
import re
import subprocess
from dataclasses import asdict, dataclass
from pathlib import Path

NUMBER = r"(?:0|[1-9][0-9]*)"
CORE = rf"{NUMBER}\.{NUMBER}\.{NUMBER}"
STABLE = re.compile(rf"v({CORE})")
PREVIEW = re.compile(rf"v{CORE}-[0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*")
ROLLING = re.compile(rf"{CORE}\+[1-9][0-9]*\.[0-9a-f]{{7}}")
POLICY = 1
MODULE_DIRS = ("ctl/src/", "ctl/.cargo/", "module/", "tailscaled/patches/")
MODULE_FILES = {
    "ctl/Cargo.toml", "ctl/Cargo.lock", "tailscaled/manifest.json", "tailscaled/transforms.json",
    "scripts/build_ctl.py", "scripts/build_tailscale.py", "scripts/orchestrate.py",
    "scripts/toolchain.py", "scripts/package_two_in_one.py",
}
APP_DIRS = ("app/src/main/", "app/src/release/", "gradle/")
APP_FILES = {
    "app/build.gradle.kts", "app/proguard-rules.pro", "build.gradle.kts", "settings.gradle.kts",
    "gradle.properties", "gradlew", "gradlew.bat",
}


def module_input(path: str) -> bool:
    return path != "ctl/src/tests.rs" and (path in MODULE_FILES or path.startswith(MODULE_DIRS))


def effective(path: str) -> bool:
    return path in APP_FILES or path.startswith(APP_DIRS) or module_input(path)


def git(root: Path, *args: str, data: bytes | None = None) -> str:
    return subprocess.check_output(["git", *args], cwd=root, input=data).decode(errors="surrogateescape").rstrip("\n")


def module_snapshot(root: Path, source: str, native: str) -> str:
    if not native.strip():
        raise ValueError("Missing native toolchain identity")
    digest = hashlib.sha256(native.encode())
    for row in git(root, "ls-tree", "-rz", source, "--", "ctl", "module", "tailscaled", "scripts").split("\0"):
        if row and module_input(row.split("\t", 1)[1]):
            digest.update(b"\0" + row.encode(errors="surrogateescape"))
    return digest.hexdigest()


@dataclass(frozen=True)
class Candidate:
    tag: str
    base: str
    source: str
    name: str

    @property
    def channel(self) -> str:
        return "rolling" if "+" in self.name else self.tag


def mainline(root: Path, tip: str) -> tuple[list[str], dict[str, str]]:
    if git(root, "rev-parse", "--is-shallow-repository") != "false":
        raise ValueError("Incomplete release history")
    history = git(root, "rev-list", "--first-parent", "--reverse", tip).splitlines()
    tagged = {}
    for line in git(root, "for-each-ref", "--format=%(refname:strip=2)", "refs/tags/v*").splitlines():
        if STABLE.fullmatch(line):
            commit = git(root, "rev-parse", f"refs/tags/{line}^{{commit}}")
            tagged.setdefault(commit, []).append(line)
    bases = {}
    last = ()
    for commit in history:
        if commit in tagged:
            tags = tagged[commit]
            version = tuple(map(int, tags[0][1:].split(".")))
            if len(tags) != 1 or version <= last:
                raise ValueError("Ambiguous or regressing stable tags")
            bases[tags[0]] = commit
            last = version
    return history, bases


def rolling(root: Path, history: list[str], bases: dict[str, str]) -> Candidate | None:
    if not bases:
        return None
    tag = next(reversed(bases))
    base = bases[tag]
    count = 0
    source = base
    for commit in history[history.index(base) + 1:]:
        paths = git(root, "diff-tree", "-r", "--no-renames", "--name-only", "-z", commit + "^1", commit)
        if any(map(effective, paths.split("\0"))):
            count += 1
            source = commit
    if not count:
        return None
    return Candidate(tag, base, source, f"{tag[1:]}+{count}.{source[:7]}")


def choose(root: Path, tip: str, state: dict, requested: str = "", recover: bool = False) -> Candidate | None:
    history, bases = mainline(root, tip)
    known = state["bases"]
    if any(bases.get(tag) != oid for tag, oid in known.items()):
        raise ValueError("Recorded stable base lost or moved")
    if list(bases.items())[:len(known)] != list(known.items()):
        raise ValueError("Backdated stable tag")
    if state["tip"] not in history and not recover:
        raise ValueError("History rewritten, explicit recovery required")
    if requested:
        if PREVIEW.fullmatch(requested):
            source = git(root, "rev-parse", f"refs/tags/{requested}^{{commit}}")
            if source not in history or (requested not in state["published"] and source != history[-1]):
                raise ValueError("Untrusted or stale prerelease")
            return Candidate(requested, source, source, requested[1:])
        if requested not in bases:
            raise ValueError("Not a stable mainline tag")
        if requested in known:
            return Candidate(requested, known[requested], known[requested], requested[1:])
    for tag, source in bases.items():
        if tag not in known:
            prior = state["current"]["source"]
            if prior in history and history.index(prior) > history.index(source) and not recover:
                raise ValueError("Stable source behind published build, review required")
            return Candidate(tag, source, source, tag[1:])
    return rolling(root, history, bases)


def reserve(root: Path, candidate: Candidate, state: dict, native: str) -> dict:
    snapshot = module_snapshot(root, candidate.source, native)
    previous = state["current"]
    changed = snapshot != previous["snapshot"]
    app = max(state["app_floor"] + 1, int(git(root, "rev-list", "--count", candidate.source)))
    module = state["module_floor"] + 1 if changed else previous["module"]
    if not 0 < app <= 2_100_000_000 or not 0 < module < 2**31:
        raise ValueError("Version counter out of range")
    return {**asdict(candidate), "channel": candidate.channel, "policy": POLICY, "native": native,
            "app": app, "module": module, "snapshot": snapshot,
            "module_name": candidate.name if changed else previous["module_name"]}
