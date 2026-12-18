#!/usr/bin/env python3
"""Build and verify the static TailDroid Root module control binary."""

from __future__ import annotations

import argparse
import os
import shutil
import tempfile
from pathlib import Path

if __package__:
    from . import toolchain, verify_release
else:
    import toolchain
    import verify_release

TARGETS = {
    "arm64-v8a": "aarch64-unknown-linux-musl",
    "x86_64": "x86_64-unknown-linux-musl",
    "armeabi-v7a": "armv7-unknown-linux-musleabi",
}


def build(root: Path, abi: str) -> None:
    target = TARGETS[abi]
    crate = root / "ctl"
    target_dir = crate / "target"
    toolchain.run_checked(
        [toolchain.find_cargo(), "build", "--release", "--target", target, "--target-dir", str(target_dir)],
        cwd=crate,
    )
    source = target_dir / target / "release" / "taildroid-ctl"
    output = toolchain.ctl_output(root, abi)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=".ctl-", dir=output.parent) as temporary:
        staged = Path(temporary) / output.name
        shutil.copyfile(source, staged)
        os.chmod(staged, 0o755)
        os.replace(staged, output)


def verify(root: Path, abi: str = toolchain.ABIS[0]) -> None:
    binary = toolchain.ctl_output(root, abi)
    try:
        alignments = verify_release.elf_load_alignments(binary.read_bytes(), abi=abi, require_static=True)
    except ValueError as error:
        raise ValueError(f"{binary}: {error}") from error
    print(f"Verified static {abi} ELF {binary}; PT_LOAD p_align (bytes): "
          f"{', '.join(map(str, alignments))}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    steps = {step.__name__: step for step in (build, verify)}
    parser.add_argument("command", choices=(*steps, "all"), default="all", nargs="?")
    parser.add_argument("--abi", choices=toolchain.ABIS, default=toolchain.ABIS[0])
    args = parser.parse_args()
    try:
        for step in steps.values() if args.command == "all" else (steps[args.command],):
            step(toolchain.repo_root(), args.abi)
    except (OSError, RuntimeError, ValueError) as error:
        parser.exit(1, f"error: {error}\n")


if __name__ == "__main__":
    main()
