#!/usr/bin/env python3
"""Build and verify the pinned TailDroid Android tailscaled port."""

import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import sys
import tarfile
import tempfile
import urllib.request


if __package__:
    from . import toolchain, verify_release
else:
    import toolchain
    import verify_release

ROOT = Path(__file__).resolve().parents[1]
PORT = ROOT / "tailscaled"
CACHE = ROOT / ".cache" / "tailscale"
WORK = ROOT / "build"
SOURCE = WORK / "tailscale-src"
OUTPUT = WORK / "tailscale"
PREPARED = ".taildroid-port-inputs"
METADATA = "metadata.json"
PATCHES = (
    "01-android-paths-and-hostinfo.patch",
    "02-android-netmon-and-netns.patch",
    "03-android-routing-and-iptables.patch",
    "04-android-dns-and-netstack.patch",
    "05-android-ssh-and-osuser.patch",
    "06-disable-self-update.patch",
    "07-android-taildroid-extension.patch",
    "08-android-mobile-sleep-and-handoff.patch",
    "09-android-dns-portal-tethering-and-464xlat.patch",
)
ANDROID_TARGETS = {
    "arm64-v8a": ("arm64", None),
    "x86_64": ("amd64", "x86_64-linux-android"),
    "armeabi-v7a": ("arm", "armv7a-linux-androideabi"),
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def load_manifest(path=PORT / "manifest.json"):
    manifest = json.loads(path.read_text(encoding="utf-8"))
    require(isinstance(manifest, dict), "manifest must be an object")
    require(manifest.get("module") == "tailscale.com", "manifest.module must be tailscale.com")

    def field(obj, key, pattern, prefix="manifest"):
        value = obj.get(key)
        require(isinstance(value, str) and re.fullmatch(pattern, value),
                f"invalid {prefix}.{key}")
        return value

    version = field(manifest, "version", r"[0-9]+\.[0-9]+\.[0-9]+")
    tag = field(manifest, "tag", f"v{re.escape(version)}")
    commit = field(manifest, "gitCommit", r"[0-9a-f]{40}")
    field(manifest, "sha256", r"[0-9a-f]{64}")
    archive = "https://github.com/tailscale/tailscale/archive/"
    require(manifest.get("archiveURL") in (archive + f"refs/tags/{tag}.tar.gz",
                                          archive + f"{commit}.tar.gz"),
            "manifest.archiveURL must reference the pinned upstream tag or commit")
    anet = manifest.get("anet")
    require(isinstance(anet, dict), "manifest.anet must be an object")
    for key in ("module", "replace"):
        field(anet, key, r"github\.com/[\w.-]+/[\w.-]+", "manifest.anet")
    for key in ("version", "replaceVersion"):
        field(anet, key, r"v[0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.-]+)?", "manifest.anet")
    for key in ("removedFeatureTags", "addedFeatureTags"):
        tags = manifest.get(key)
        require(isinstance(tags, list) and bool(tags) and
                all(isinstance(tag, str) and re.fullmatch(r"[a-z][a-z0-9_]*", tag) for tag in tags)
                and len(tags) == len(set(tags)), f"invalid manifest.{key}")
    require("cli" in manifest["addedFeatureTags"], "manifest.addedFeatureTags must include cli")
    require(not set(manifest["addedFeatureTags"]) & set(manifest["removedFeatureTags"]),
            "manifest feature tag lists overlap")
    return manifest


def literal_offsets(text, literal):
    offset = text.find(literal)
    while offset != -1:
        yield offset
        offset = text.find(literal, offset + 1)


def apply_transforms(root, transforms):
    require(isinstance(transforms, list) and bool(transforms), "transforms must be a non-empty list")
    pending = {}
    changed = 0
    for index, entry in enumerate(transforms, 1):
        require(isinstance(entry, dict) and all(
            isinstance(entry.get(key), str) and entry[key]
            for key in ("file", "old", "new", "reason")), f"invalid transform {index}")
        name, old, new = (entry[key] for key in ("file", "old", "new"))
        relative = PurePosixPath(name)
        require(relative.parts and not relative.is_absolute() and ".." not in relative.parts,
                f"transform {index}: invalid source path {name!r}")
        require(old != new and new not in old, f"{name}: invalid old/new transform literals")
        path = root / relative
        require(path.resolve().is_relative_to(root.resolve()) and path.is_file(),
                f"{name}: transform source file missing or outside source tree")
        text = pending[path] if path in pending else path.read_bytes().decode("utf-8")
        new_offsets = list(literal_offsets(text, new))
        # An old literal entirely inside a replacement counts only as new.
        old_offsets = [start for start in literal_offsets(text, old)
                       if not any(pos <= start <= pos + len(new) - len(old) for pos in new_offsets)]
        matches = len(old_offsets) + len(new_offsets)
        require(matches != 0, f"{name}: transform {index} not found: {old!r}")
        require(matches == 1, f"{name}: transform {index} ambiguous ({matches} matches): {old!r}")
        if old_offsets:
            start = old_offsets[0]
            pending[path] = text[:start] + new + text[start + len(old):]
            changed += 1
    for path, text in pending.items():
        path.write_bytes(text.encode("utf-8"))
    return changed


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def check_archive(path, manifest):
    actual = sha256(path)
    require(actual == manifest["sha256"],
            f"{path}: SHA-256 mismatch (expected {manifest['sha256']}, got {actual})")
    return actual


def archive_path(manifest):
    return CACHE / f"{manifest['tag']}.tar.gz"


def fetch(manifest):
    archive = archive_path(manifest)
    archive.parent.mkdir(parents=True, exist_ok=True)
    if not archive.exists():
        print(f"Downloading {manifest['archiveURL']}", flush=True)
        with tempfile.TemporaryDirectory(dir=CACHE) as directory:
            download = Path(directory) / archive.name
            with urllib.request.urlopen(manifest["archiveURL"], timeout=120) as response:
                with download.open("wb") as out:
                    shutil.copyfileobj(response, out)
            check_archive(download, manifest)
            download.replace(archive)
    actual = check_archive(archive, manifest)
    print(f"Archive {archive.relative_to(ROOT)} SHA-256 {actual}", flush=True)


def run(*args, cwd, env, capture=False):
    return subprocess.run(args, cwd=cwd, env=env, check=True,
                          stdout=subprocess.PIPE if capture else None, text=True).stdout


def go_env(**overrides):
    return dict(os.environ, GOWORK="off", GOFLAGS="", **overrides)


def input_fingerprint(manifest):
    port_files = [PORT / "transforms.json", *(PORT / "patches" / name for name in PATCHES)]
    inputs = [manifest, *(sha256(path) for path in port_files)]
    return hashlib.sha256(json.dumps(inputs, sort_keys=True).encode("utf-8")).hexdigest()


def prepare(manifest):
    archive = archive_path(manifest)
    check_archive(archive, manifest)
    WORK.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=WORK) as directory:
        stage = Path(directory)
        with tarfile.open(archive, "r:gz") as tar:
            tar.extractall(stage, filter="data")
        roots = list(stage.iterdir())
        require(len(roots) == 1 and (roots[0] / "go.mod").is_file(),
                f"{archive}: expected a single upstream Go source tree")
        source = roots[0]
        require((source / "VERSION.txt").read_text(encoding="utf-8").strip() == manifest["version"],
                f"{archive}: VERSION.txt disagrees with manifest.version")
        fingerprint = input_fingerprint(manifest)
        transforms = json.loads((PORT / "transforms.json").read_text(encoding="utf-8"))
        print(f"Applied {apply_transforms(source, transforms)} literal transforms", flush=True)

        git_env = {key: value for key, value in os.environ.items() if not key.startswith("GIT_")}
        git_env["GIT_CEILING_DIRECTORIES"] = str(stage)
        for name in PATCHES:
            patch = str(PORT / "patches" / name)
            run("git", "apply", "--no-index", "--check", patch, cwd=source, env=git_env)
            run("git", "apply", "--no-index", patch, cwd=source, env=git_env)
            print(f"Applied {name}", flush=True)

        anet = manifest["anet"]
        module = anet["module"]
        env = go_env(GOOS="", GOARCH="")
        run("go", "mod", "edit", f"-require={module}@{anet['version']}",
            f"-replace={module}={anet['replace']}@{anet['replaceVersion']}", cwd=source, env=env)
        run("go", "mod", "download", module, cwd=source, env=env)
        print(f"Pinned {module}@{anet['version']} => {anet['replace']}@{anet['replaceVersion']}",
              flush=True)
        (source / PREPARED).write_text(fingerprint + "\n", encoding="ascii")
        if SOURCE.exists():
            SOURCE.rename(stage / "previous")
        source.rename(SOURCE)
    print(f"Prepared {SOURCE.relative_to(ROOT)}", flush=True)


def version_metadata(manifest):
    return {key: manifest[key] for key in ("version", "tag", "gitCommit")} | {
        "longVersion": f"{manifest['version']}-t{manifest['gitCommit'][:9]}",
    }


def artifact_metadata(binary, manifest, fingerprint):
    return version_metadata(manifest) | {
        "sha256": sha256(binary),
        "sizeBytes": binary.stat().st_size,
        "inputFingerprint": fingerprint,
    }


def build(manifest, abi):
    stamp = SOURCE / PREPARED
    fingerprint = input_fingerprint(manifest)
    require(stamp.is_file() and stamp.read_text(encoding="ascii").strip() == fingerprint,
            "prepared source is missing or stale; run prepare or all")
    tags = run("go", "run", "./cmd/featuretags", "--remove",
               ",".join(manifest["removedFeatureTags"]), "--add",
               ",".join(manifest["addedFeatureTags"]), cwd=SOURCE,
               env=go_env(GOOS="", GOARCH=""), capture=True).strip()
    stamps = version_metadata(manifest)
    ldflags = " ".join(f"-X tailscale.com/version.{symbol}={stamps[key]}"
                       for symbol, key in (("longStamp", "longVersion"), ("shortStamp", "version"),
                                           ("gitCommitStamp", "gitCommit"))) + " -w -s"
    arch, triple = ANDROID_TARGETS[abi]
    env = go_env(GOOS="android", GOARCH=arch, CGO_ENABLED="1" if triple else "0")
    if triple:
        ndk = toolchain.android_sdk_dir(ROOT) / "ndk" / toolchain.NDK
        env["CC"] = str(ndk / "toolchains/llvm/prebuilt/linux-x86_64/bin" / f"{triple}31-clang")
        require(Path(env["CC"]).is_file(), f"Install ndk;{toolchain.NDK} for {abi}")
        ldflags += " -extldflags=-Wl,-z,max-page-size=16384"
    if arch == "arm":
        env["GOARM"] = "7"
    print(f"Building {stamps['longVersion']} for {abi} with tags {tags}", flush=True)
    output = OUTPUT / abi
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output) as directory:
        binary = Path(directory) / "tailscaled"
        run("go", "build", "-buildvcs=false", f"-tags={tags}", f"-ldflags={ldflags}",
            "-trimpath", "-o", str(binary), "./cmd/tailscaled", cwd=SOURCE,
            env=env)
        metadata = artifact_metadata(binary, manifest, fingerprint)
        metadata_path = binary.with_name(METADATA)
        metadata_path.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
        binary.replace(output / binary.name)
        metadata_path.replace(output / metadata_path.name)
    print(f"Built {output.relative_to(ROOT)}/tailscaled: {metadata['sizeBytes']} bytes, "
          f"SHA-256 {metadata['sha256']}", flush=True)


def elf_load_alignments(binary, abi=toolchain.ABIS[0]):
    info = binary.stat()
    require(stat.S_ISREG(info.st_mode) and info.st_size > 0 and info.st_mode & 0o111,
            f"{binary}: expected a non-empty executable file")
    return verify_release.elf_load_alignments(binary.read_bytes(), abi=abi)


def verify(manifest, abi=toolchain.ABIS[0]):
    binary = OUTPUT / abi / "tailscaled"
    alignments = elf_load_alignments(binary, abi)
    metadata = json.loads(binary.with_name(METADATA).read_text(encoding="utf-8"))
    require(isinstance(metadata, dict), "metadata must be an object")
    fingerprint = input_fingerprint(manifest)
    require(metadata.get("inputFingerprint") == fingerprint, "binary inputs are stale; run all")
    require(metadata == artifact_metadata(binary, manifest, fingerprint),
            "metadata does not match binary or pin")
    contents = binary.read_bytes()
    for key in ("longVersion", "gitCommit"):
        require(metadata[key].encode("ascii") in contents, f"binary is missing the {key} stamp")
    print(f"Verified {abi} ELF; PT_LOAD p_align (bytes): "
          f"{', '.join(map(str, alignments))}; stamps {metadata['longVersion']} / "
          f"{metadata['gitCommit']}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    steps = {step.__name__: step for step in (fetch, prepare, build, verify)}
    parser.add_argument("command", choices=(*steps, "all"), default="all", nargs="?")
    parser.add_argument("--abi", choices=toolchain.ABIS, default=toolchain.ABIS[0])
    args = parser.parse_args()
    try:
        manifest = load_manifest()
        for step in steps.values() if args.command == "all" else (steps[args.command],):
            if step in (build, verify):
                step(manifest, args.abi)
            else:
                step(manifest)
    except (OSError, ValueError, tarfile.TarError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"error: {exc}\n")


if __name__ == "__main__":
    main()
