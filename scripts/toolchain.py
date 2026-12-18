"""Shared SDK discovery, artifact paths, and publishing."""

from __future__ import annotations

import fcntl
import hashlib
import os
import re
import shutil
import subprocess
import tempfile
from collections.abc import Mapping, Sequence
from pathlib import Path

if __package__:
    from .release_version import ROLLING
else:
    from release_version import ROLLING

PROFILES = ("debug", "release")
ABIS = ("arm64-v8a", "x86_64", "armeabi-v7a")
NDK = "30.0.16248370"


def apk_abi(apk: Path) -> str:
    for abi in ABIS:
        if apk.name.endswith(f"-{abi}.apk"):
            return abi
    raise ValueError(f"Missing or unsupported Android ABI in {apk.name}")


def repo_root() -> Path:
    return Path(__file__).resolve().parent.parent


def read_java_properties(path: Path) -> dict[str, str]:
    """Read Java property separators, continuations, and escape sequences."""
    properties: dict[str, str] = {}
    if not path.is_file():
        return properties

    def unescape(value: str) -> str:
        replacements = {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}
        return re.sub(
            r"\\(u[0-9a-fA-F]{4}|.)",
            lambda m: chr(int(m[1][1:], 16)) if len(m[1]) == 5 else replacements.get(m[1], m[1]),
            value,
        )

    pending = None
    for raw in path.read_text(encoding="utf-8").splitlines() + [""]:
        line = raw.lstrip(" \t\f")
        if pending is not None:
            line = pending + line
            pending = None
        elif not line or line.startswith(("#", "!")):
            continue
        if (len(line) - len(line.rstrip("\\"))) % 2:
            pending = line[:-1]
            continue
        match = re.fullmatch(r"((?:\\.|[^\\:= \t\f])*)(?:[ \t\f]*[=:]?[ \t\f]*(.*))", line)
        if match is not None:
            properties[unescape(match[1])] = unescape(match[2])
    return properties


def android_sdk_dir(root: Path) -> Path:
    candidates = (
        read_java_properties(root / "local.properties").get("sdk.dir"),
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        str(Path.home() / "Android" / "sdk"),
    )
    for candidate in candidates:
        if candidate and (path := Path(candidate).expanduser()).is_dir():
            return path.resolve()
    raise RuntimeError("Android SDK not found; configure sdk.dir, ANDROID_HOME, or ANDROID_SDK_ROOT.")


def find_build_tool(root: Path, name: str) -> Path:
    build_tools = android_sdk_dir(root) / "build-tools"

    def version_key(path: Path) -> tuple[tuple[int, ...], bool, int, str]:
        version, separator, preview = path.name.partition("-")
        numbers = tuple(int(part) for part in version.split(".") if part.isdecimal())
        revision = re.search(r"\d+$", preview)
        return numbers, not separator, int(revision[0]) if revision else 0, path.name

    if build_tools.is_dir():
        for version in sorted(build_tools.iterdir(), key=version_key, reverse=True):
            candidate = version / name
            if candidate.is_file() and os.access(candidate, os.X_OK):
                return candidate
    raise RuntimeError(f"{name} not found under {build_tools}.")


def find_go() -> Path:
    go = shutil.which("go")
    if go is None:
        raise RuntimeError("Go toolchain not found on PATH.")
    return Path(go).resolve()


def find_cargo() -> Path:
    cargo = shutil.which("cargo")
    if cargo is None:
        raise RuntimeError("Cargo toolchain not found on PATH.")
    return Path(cargo).absolute()


def run_checked(
    cmd: Sequence[str | Path],
    *,
    cwd: Path | None = None,
    env: Mapping[str, str] | None = None,
    capture: bool = False,
) -> str:
    result = subprocess.run(cmd, cwd=cwd, env=env, capture_output=capture, text=True)
    if result.returncode:
        message = f"{cmd[0]} {cmd[1]} failed (exit {result.returncode})" if len(cmd) > 1 else str(cmd[0])
        if capture:
            message += f":\n{result.stdout}{result.stderr}".rstrip()
        raise RuntimeError(message)
    return result.stdout if capture else ""


def tailscaled_output(root: Path, abi: str = ABIS[0]) -> Path:
    return root / "build" / "tailscale" / abi / "tailscaled"


def ctl_output(root: Path, abi: str = ABIS[0]) -> Path:
    return root / "build" / "ctl" / abi / "taildroid-ctl"


def app_apk(root: Path, profile: str) -> Path:
    if profile not in PROFILES:
        raise ValueError(f"Invalid profile: {profile!r}")
    apk = root / "app" / "build" / "outputs" / "apk" / profile / f"app-{profile}.apk"
    if profile == "release" and not apk.is_file():
        unsigned = apk.with_name("app-release-unsigned.apk")
        if unsigned.is_file():
            return unsigned
    return apk


def valid_apk_name_part(value: str) -> bool:
    return ".." not in value and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", value) is not None


def valid_version(value: str) -> bool:
    return valid_apk_name_part(value) or ROLLING.fullmatch(value) is not None


def normalize_apk_suffix(suffix: str | None) -> str | None:
    if suffix is None or not suffix.strip():
        return None
    normalized = suffix.strip().lstrip("-")
    if not valid_apk_name_part(normalized):
        raise ValueError(f"Invalid APK suffix: {suffix!r}")
    return normalized


def two_in_one_apk_name(profile: str, version_name: str, suffix: str | None = None, *, abi: str = ABIS[0]) -> str:
    if profile not in PROFILES:
        raise ValueError(f"Invalid profile: {profile!r}")
    if abi not in ABIS:
        raise ValueError(f"Unsupported ABI: {abi}")
    if not valid_version(version_name):
        raise ValueError(f"Invalid APK versionName: {version_name!r}")
    version_name = version_name.replace("+", "-plus-")
    if profile == "debug" and not version_name.endswith("-debug"):
        version_name += "-debug"
    suffix = normalize_apk_suffix(suffix)
    return f"TailDroid-{version_name}{'-' + suffix if suffix else ''}-{abi}.apk"


def two_in_one_apk(root: Path, profile: str, version_name: str, suffix: str | None = None, *, abi: str = ABIS[0]) -> Path:
    return root / "dist" / two_in_one_apk_name(profile, version_name, suffix, abi=abi)


def apk_idsig(apk: Path) -> Path:
    return apk.with_name(f"{apk.name}.idsig")


def apk_sha256(apk: Path) -> Path:
    return apk.with_name(f"{apk.name}.sha256")


def sha256_digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def publish_apk(staged: Path, output: Path) -> None:
    """Replace each file atomically, committing the APK last and rolling back on error."""
    if not staged.is_file() or not apk_sha256(staged).is_file():
        raise FileNotFoundError(f"Staged APK and SHA-256 sidecar are required: {staged}")
    output.parent.mkdir(parents=True, exist_ok=True)
    directory = os.open(output.parent, os.O_RDONLY)
    try:
        fcntl.flock(directory, fcntl.LOCK_EX)
        _publish_locked(staged, output)
    finally:
        os.close(directory)


def _publish_locked(staged: Path, output: Path) -> None:
    pairs = (
        (apk_idsig(staged), apk_idsig(output)),
        (apk_sha256(staged), apk_sha256(output)),
        (staged, output),
    )
    with tempfile.TemporaryDirectory(prefix=".publish-", dir=output.parent) as temporary:
        backups = Path(temporary)
        for _, target in pairs:
            if target.exists():
                os.link(target, backups / target.name)
        changed = []
        try:
            for source, target in pairs:
                if source.is_file():
                    os.replace(source, target)
                else:
                    target.unlink(missing_ok=True)
                changed.append(target)
        except OSError:
            for target in reversed(changed):
                backup = backups / target.name
                if backup.is_file():
                    os.replace(backup, target)
                else:
                    target.unlink(missing_ok=True)
            raise
