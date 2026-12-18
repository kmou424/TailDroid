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
MODULE_VERSION_CODE_KEY = f"{APPLICATION_ID}.MODULE_VERSION_CODE"
MODULE_VERSION_NAME_KEY = f"{APPLICATION_ID}.MODULE_VERSION_NAME"
XMLTREE_ANDROID_ATTRIBUTE = re.compile(
    r"A: (?:android|http://schemas\.android\.com/apk/res/android):(name|value)(?:\(0x[0-9a-fA-F]+\))?=(.*)",
)
XMLTREE_STRING = re.compile(r'"([^"]*)"(?: \(Raw: "[^"]*"\))?')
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


def parse_aapt2_manifest_module_version(xmltree_output: str) -> tuple[int, str]:
    """Read the two literal Root module version fields in application metadata."""
    elements: list[tuple[int, str]] = []
    entries: list[tuple[tuple[str, ...], list[tuple[str, str]]]] = []
    attributes = None
    for line in xmltree_output.splitlines():
        content = line.lstrip()
        indent = len(line) - len(content)
        if element := re.match(r"E: (\S+)", content):
            while elements and elements[-1][0] >= indent:
                elements.pop()
            tag = element[1]
            elements.append((indent, tag))
            attributes = [] if tag == "meta-data" else None
            if attributes is not None:
                entries.append((tuple(tag for _, tag in elements), attributes))
        elif attributes is not None and indent > elements[-1][0]:
            if attribute := XMLTREE_ANDROID_ATTRIBUTE.fullmatch(content):
                attributes.append((attribute[1], attribute[2]))

    expected = {MODULE_VERSION_CODE_KEY, MODULE_VERSION_NAME_KEY}
    values: dict[str, str] = {}
    for path, attributes in entries:
        names = [value for key, value in attributes if key == "name"]
        for name in names:
            decoded_name = XMLTREE_STRING.fullmatch(name)
            if decoded_name is None or (key := decoded_name[1]) not in expected:
                continue
            if path != ("manifest", "application", "meta-data"):
                raise ValueError(f"APK manifest {key} must be direct application metadata.")
            if len(names) != 1 or key in values:
                raise ValueError(f"Duplicate APK manifest metadata: {key}.")
            literals = [value for attribute, value in attributes if attribute == "value"]
            if len(literals) != 1:
                raise ValueError(f"APK manifest {key} must declare exactly one android:value.")
            values[key] = literals[0]
    if missing := expected - values.keys():
        raise ValueError(f"Missing APK manifest metadata: {', '.join(sorted(missing))}.")

    code = values[MODULE_VERSION_CODE_KEY]
    if re.fullmatch(r"0x[0-9a-fA-F]+|[0-9]+", code) is None:
        raise ValueError(f"Invalid APK manifest MODULE_VERSION_CODE: {code!r}.")
    version_code = int(code, 16 if code.startswith("0x") else 10)
    if not 0 < version_code <= 2**31 - 1:
        raise ValueError(f"Invalid APK manifest MODULE_VERSION_CODE: {code!r}.")

    name = XMLTREE_STRING.fullmatch(values[MODULE_VERSION_NAME_KEY])
    if name is None or not toolchain.valid_version(name[1]):
        raise ValueError(f"Invalid APK manifest MODULE_VERSION_NAME: {values[MODULE_VERSION_NAME_KEY]!r}.")
    return version_code, name[1]


def read_apk_module_version(root: Path, apk: Path) -> tuple[int, str]:
    aapt2 = toolchain.find_build_tool(root, "aapt2")
    output = toolchain.run_checked([aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", apk], capture=True)
    return parse_aapt2_manifest_module_version(output)


def render_module_prop(
    template_text: str, version_name: str, version_code: int, app_version_code: int | None = None,
) -> bytes:
    if not toolchain.valid_version(version_name) or type(version_code) is not int or version_code < 0:
        raise ValueError("Invalid module version metadata.")
    if app_version_code is None:
        app_version_code = version_code
    if type(app_version_code) is not int or app_version_code < 0:
        raise ValueError("Invalid Companion app version code.")
    return template_text.replace("@MODULE_VERSION@", version_name).replace(
        "@MODULE_VERSION_CODE@", str(version_code),
    ).replace(
        "@APP_VERSION_CODE@", str(app_version_code),
    ).encode("utf-8")


def is_signing_entry(name: str) -> bool:
    directory, _, filename = name.upper().rpartition("/")
    return directory == "META-INF" and (
        filename == "MANIFEST.MF" or filename.startswith("SIG-") or
        filename.endswith((".SF", ".RSA", ".DSA", ".EC"))
    )


def inject_payload(source_apk: Path, target_apk: Path, payload: Mapping[str, bytes], *, abi: str = toolchain.ABIS[0]) -> None:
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
            if info.filename.startswith("lib/") and not info.filename.startswith(f"lib/{abi}/"):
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


def payload_files(root: Path, module_code: int, module_name: str, app_code: int | None = None, *,
                  abi: str = toolchain.ABIS[0]) -> dict[str, bytes]:
    module = root / "module"
    inputs = {
        "bin/tailscaled": toolchain.tailscaled_output(root, abi),
        "bin/taildroid-ctl": toolchain.ctl_output(root, abi),
        "THIRD_PARTY_NOTICES.txt": root / "THIRD_PARTY_NOTICES.md",
    }
    template = (module / "module.prop.in").read_text(encoding="utf-8")
    payload = {"module.prop": render_module_prop(template, module_name, module_code, app_code)}
    for entry in PAYLOAD_ENTRIES[1:]:
        payload[entry] = inputs.get(entry, module / entry).read_bytes()
    payload["customize.sh"] = payload["customize.sh"].replace(b"@PACKAGE_ABI@", abi.encode("ascii"))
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
    abi: str = toolchain.ABIS[0],
    suffix: str | None = None,
    app_apk: Path | None = None,
    credentials: tuple[Path, str, str, str] | None = None,
) -> Path:
    if __package__:
        from . import verify_release
    else:
        import verify_release

    source = app_apk or toolchain.app_apk(root, profile)
    if not source.is_file():
        raise FileNotFoundError(f"Companion APK not found: {source}")
    app_code, app_name = read_apk_version(root, source)
    module_code, module_name = read_apk_module_version(root, source)
    if "+" in app_name:
        if suffix is not None:
            raise ValueError("Rolling APKs use the reserved app code suffix")
        suffix = f"c{app_code}"
    output = toolchain.two_in_one_apk(root, profile, app_name, suffix, abi=abi)
    payload = payload_files(root, module_code, module_name, app_code, abi=abi)
    keystore, store_password, alias, key_password = credentials or signing_credentials(root, profile)
    zipalign = toolchain.find_build_tool(root, "zipalign")
    signer = toolchain.find_build_tool(root, "apksigner")

    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=".package-", dir=output.parent) as temporary:
        work = Path(temporary)
        unsigned, aligned, signed = work / "unsigned.apk", work / "aligned.apk", work / "signed.apk"
        inject_payload(source, unsigned, payload, abi=abi)
        verify_release.audit_zip(unsigned, abi=abi)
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
    parser.add_argument("--abi", choices=toolchain.ABIS, default=toolchain.ABIS[0])
    args = parser.parse_args()
    try:
        print(package_two_in_one(toolchain.repo_root(), profile=args.profile, suffix=args.suffix, app_apk=args.app_apk, abi=args.abi))
    except (OSError, RuntimeError, ValueError, zipfile.BadZipFile) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
