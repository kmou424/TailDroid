#!/usr/bin/env python3
"""Build, test, and verify TailDroid from the repository root."""

from __future__ import annotations

import argparse
import subprocess
import sys
import time
import zipfile
from pathlib import Path

if __package__:
    from . import package_two_in_one, toolchain, verify_release
else:
    import package_two_in_one
    import toolchain
    import verify_release

JVM_TASKS = (":app:testDebugUnitTest", ":app:ktlintCheck")


def run(root: Path, *command: str) -> None:
    print(f"+ {' '.join(command)}", flush=True)
    subprocess.run(command, cwd=root, check=True)


def tailscale(root: Path, abis: tuple[str, ...]) -> None:
    toolchain.find_go()
    for action in ("fetch", "prepare"):
        run(root, sys.executable, "scripts/build_tailscale.py", action)
    for abi in abis:
        for action in ("build", "verify"):
            run(root, sys.executable, "scripts/build_tailscale.py", action, "--abi", abi)


def ctl(root: Path, abis: tuple[str, ...]) -> None:
    toolchain.find_cargo()
    for abi in abis:
        run(root, sys.executable, "scripts/build_ctl.py", "all", "--abi", abi)


def test_ctl(root: Path) -> None:
    cargo = str(toolchain.find_cargo())
    crate = root / "ctl"
    run(crate, cargo, "fmt", "--check")
    run(crate, cargo, "clippy", "--all-targets", "--", "-D", "warnings")
    run(crate, cargo, "test")


def test_scripts(root: Path) -> None:
    run(
        root, sys.executable, "-m", "unittest", "-v",
        "scripts/test_build_scripts.py", "scripts/test_build_tailscale.py",
        "scripts/test_release_version.py", "scripts/test_rolling_release.py",
    )


def gradle(root: Path, *tasks: str) -> None:
    run(root, "./gradlew", *tasks)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("tailscale", "ctl"):
        commands.add_parser(name).add_argument("--abi", choices=toolchain.ABIS)
    commands.add_parser("test")
    commands.add_parser("test-ctl")
    commands.add_parser("test-scripts")
    for name, default in (("package", "release"), ("verify", "debug")):
        command = commands.add_parser(name)
        command.add_argument("--profile", choices=toolchain.PROFILES, default=default)
        command.add_argument("--suffix")
        command.add_argument("--abi", choices=toolchain.ABIS)
    args = parser.parse_args()
    abis = (args.abi,) if getattr(args, "abi", None) else toolchain.ABIS
    root = toolchain.repo_root()
    start = time.monotonic()
    try:
        if args.command in ("package", "verify") and args.profile == "release":
            shallow = subprocess.check_output(("git", "rev-parse", "--is-shallow-repository"), cwd=root, text=True).strip()
            if shallow == "true":
                raise ValueError("Shallow Git repository cannot compute release versionCode; run `git fetch --unshallow`.")
        if args.command == "tailscale":
            tailscale(root, abis)
        if args.command == "ctl":
            ctl(root, abis)
        if args.command in ("test", "test-ctl", "verify"):
            test_ctl(root)
        if args.command in ("test", "test-scripts", "verify"):
            test_scripts(root)
        if args.command == "test":
            gradle(root, *JVM_TASKS)
        if args.command in ("package", "verify"):
            suffix = toolchain.normalize_apk_suffix(args.suffix)
            tailscale(root, abis)
            ctl(root, abis)
            checks = (*JVM_TASKS, ":app:verifyRuntimeDependencies") if args.command == "verify" else ()
            gradle(root, *checks, f":app:assemble{args.profile.capitalize()}")
            for abi in abis:
                apk = package_two_in_one.package_two_in_one(root, profile=args.profile, suffix=suffix, abi=abi)
                print(f"Packaged {apk}")
                if args.command == "verify":
                    verify_release.verify(root, apk)
    except subprocess.CalledProcessError as error:
        print(f"error: {error}", file=sys.stderr)
        return error.returncode if error.returncode > 0 else 128 - error.returncode
    except (OSError, RuntimeError, ValueError, zipfile.BadZipFile) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    print(f"{args.command}: {time.monotonic() - start:.2f}s")
    return 0


if __name__ == "__main__":
    sys.exit(main())
