#!/usr/bin/env python3
"""Inject the Root module payload, align, sign, and publish the Unified release package."""

from __future__ import annotations

import argparse
import os
import re
import shutil
import sys
import tempfile
import zipfile
from collections.abc import Mapping
from pathlib import Path

if __package__:
    from . import toolchain
else:
    import toolchain

PAYLOAD_ENTRIES = (
    "module.prop",
    "customize.sh",
    "service.sh",
    "uninstall.sh",
    "META-INF/com/google/android/update-binary",
    "META-INF/com/google/android/updater-script",
    "bin/tailscaled",
    "bin/taildroid-ctl",
    "THIRD_PARTY_NOTICES.txt",
)
APPLICATION_ID = "moe.kmou424.taildroid"
DETERMINISTIC_TIMESTAMP = (1980, 1, 1, 0, 0, 0)
EXECUTABLES = frozenset(PAYLOAD_ENTRIES) - {
    "module.prop", "META-INF/com/google/android/updater-script", "THIRD_PARTY_NOTICES.txt",
}


def parse_aapt2_badging(output: str) -> tuple[int, str]:
    package = next((line for line in output.splitlines() if line.startswith("package: ")), "")
    application_id = re.search(r"(?:^|\s)name='([^']+)'", package)
    code = re.search(r"(?:^|\s)versionCode='([0-9]+)'", package)
    name = re.search(r"(?:^|\s)versionName='([^']+)'", package)
    if application_id is None or application_id[1] != APPLICATION_ID:
        raise ValueError(f"aapt2 package badging must declare application ID {APPLICATION_ID}.")
    if code is None or name is None:
        raise ValueError("aapt2 package badging lacks a versionCode or versionName.")
    return int(code[1]), name[1]


def read_apk_version(root: Path, apk: Path) -> tuple[int, str]:
    aapt2 = toolchain.find_build_tool(root, "aapt2")
    return parse_aapt2_badging(toolchain.run_checked([aapt2, "dump", "badging", apk], capture=True))


def render_module_prop(template_text: str, version_name: str, version_code: int) -> bytes:
    if not toolchain.valid_apk_name_part(version_name) or type(version_code) is not int or version_code < 0:
        raise ValueError("Invalid module version metadata.")
    return template_text.replace("@MODULE_VERSION@", version_name).replace(
        "@MODULE_VERSION_CODE@", str(version_code),
    ).encode("utf-8")


def is_signing_entry(name: str) -> bool:
    directory, _, filename = name.upper().rpartition("/")
    return directory == "META-INF" and (
        filename == "MANIFEST.MF" or filename.startswith("SIG-") or
        filename.endswith((".SF", ".RSA", ".DSA", ".EC"))
    )


def inject_payload(source_apk: Path, target_apk: Path, payload: Mapping[str, bytes]) -> None:
    """Copy APK entries without old signatures and add deterministic module entries."""
    if source_apk.resolve() == target_apk.resolve():
        raise ValueError("Source and injected APK paths must differ.")
    target_apk.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(source_apk) as source:
        seen = set(payload)
        inputs = []
        for info in source.infolist():
            if info.is_dir() or is_signing_entry(info.filename):
                continue
            if info.filename in seen:
                raise ValueError(f"Duplicate APK entry or payload collision: {info.filename}")
            seen.add(info.filename)
            inputs.append(info)
        with zipfile.ZipFile(target_apk, "w") as target:
            for info in inputs:
                copied = zipfile.ZipInfo(info.filename, date_time=info.date_time)
                copied.compress_type = info.compress_type
                copied.external_attr = info.external_attr
                copied.create_system = info.create_system
                copied.file_size = info.file_size
                with source.open(info) as reader, target.open(copied, "w") as writer:
                    shutil.copyfileobj(reader, writer)
            for name, data in payload.items():
                entry = zipfile.ZipInfo(name, date_time=DETERMINISTIC_TIMESTAMP)
                entry.compress_type = zipfile.ZIP_DEFLATED
                entry.create_system = 3
                entry.external_attr = (0o100755 if name in EXECUTABLES else 0o100644) << 16
                target.writestr(entry, data)


def payload_files(root: Path, code: int, name: str) -> dict[str, bytes]:
    module = root / "module"
    inputs = {
        "bin/tailscaled": toolchain.tailscaled_output(root),
        "bin/taildroid-ctl": toolchain.ctl_output(root),
        "THIRD_PARTY_NOTICES.txt": root / "THIRD_PARTY_NOTICES.md",
    }
    payload = {"module.prop": render_module_prop((module / "module.prop.in").read_text(), name, code)}
    for entry in PAYLOAD_ENTRIES[1:]:
        payload[entry] = inputs.get(entry, module / entry).read_bytes()
    return payload


def signing_credentials(root: Path, profile: str) -> tuple[Path, str, str, str]:
    if profile == "debug":
        keystore = Path.home() / ".android" / "debug.keystore"
        if not keystore.is_file():
            raise FileNotFoundError(f"Debug keystore missing at {keystore}; assemble the debug app first.")
        return keystore, "android", "androiddebugkey", "android"

    path = root / "app" / "keystore.properties"
    props = toolchain.read_java_properties(path)
    keys = ("keystore.path", "keystore.password", "key.alias", "key.password")
    missing = [key for key in keys if not props.get(key)]
    if missing:
        raise ValueError(f"{path} requires {', '.join(missing)}.")
    keystore = path.parent / props["keystore.path"]
    if not keystore.is_file():
        raise FileNotFoundError(f"Release keystore not found: {keystore}")
    return keystore, props["keystore.password"], props["key.alias"], props["key.password"]


def verify_alignment_and_signature(root: Path, apk: Path) -> None:
    idsig = toolchain.apk_idsig(apk)
    if not idsig.is_file():
        raise FileNotFoundError(f"APK v4 signature sidecar missing: {idsig}")
    zipalign = toolchain.find_build_tool(root, "zipalign")
    signer = toolchain.find_build_tool(root, "apksigner")
    toolchain.run_checked([zipalign, "-c", "-P", "16", "-v", "4", apk])
    result = toolchain.run_checked(
        [signer, "verify", "--verbose", "--v4-signature-file", idsig, apk], capture=True,
    )
    if "Verified using v4 scheme (APK Signature Scheme v4): true" not in result.splitlines():
        raise ValueError(f"APK v4 signature did not verify: {idsig}")


def package_two_in_one(
    root: Path,
    *,
    profile: str,
    suffix: str | None = None,
    app_apk: Path | None = None,
) -> Path:
    if __package__:
        from . import verify_release
    else:
        import verify_release

    source = app_apk or toolchain.app_apk(root, profile)
    if not source.is_file():
        raise FileNotFoundError(f"Companion APK not found: {source}")
    code, name = read_apk_version(root, source)
    output = toolchain.two_in_one_apk(root, profile, name, suffix)
    payload = payload_files(root, code, name)
    keystore, store_password, alias, key_password = signing_credentials(root, profile)
    zipalign = toolchain.find_build_tool(root, "zipalign")
    signer = toolchain.find_build_tool(root, "apksigner")

    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=".package-", dir=output.parent) as temporary:
        work = Path(temporary)
        unsigned, aligned, signed = work / "unsigned.apk", work / "aligned.apk", work / "signed.apk"
        inject_payload(source, unsigned, payload)
        toolchain.run_checked([zipalign, "-P", "16", "-f", "4", unsigned, aligned])
        toolchain.run_checked(
            [
                signer, "sign", "--ks", keystore, "--ks-key-alias", alias,
                "--ks-pass", "env:TAILDROID_APK_STORE_PASSWORD",
                "--key-pass", "env:TAILDROID_APK_KEY_PASSWORD",
                "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
                "--v4-signing-enabled", "true", "--out", signed, aligned,
            ],
            env={
                **os.environ,
                "TAILDROID_APK_STORE_PASSWORD": store_password,
                "TAILDROID_APK_KEY_PASSWORD": key_password,
            },
        )
        verify_alignment_and_signature(root, signed)
        verify_release.audit_zip(signed)
        verify_release.verify_locales(root, signed)
        toolchain.apk_sha256(signed).write_text(
            f"{toolchain.sha256_digest(signed)}  {output.name}\n", encoding="ascii",
        )
        toolchain.publish_apk(signed, output)
    return output


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", choices=toolchain.PROFILES, default="release")
    parser.add_argument("--suffix")
    parser.add_argument("--app-apk", type=Path)
    args = parser.parse_args()
    try:
        print(package_two_in_one(toolchain.repo_root(), profile=args.profile, suffix=args.suffix, app_apk=args.app_apk))
    except (OSError, RuntimeError, ValueError, zipfile.BadZipFile) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
