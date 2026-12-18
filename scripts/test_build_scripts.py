"""Host tests for the Root module control contract and Unified release package."""

from __future__ import annotations

import gzip
import json
import os
import re
import shlex
import shutil
import signal
import socket
import stat
import subprocess
import sys
import tempfile
import time
import unittest
import zipfile
from collections import Counter
from pathlib import Path
from unittest.mock import patch
from xml.etree import ElementTree

if __package__:
    from . import build_ctl, package_two_in_one as packaging, toolchain, verify_release as verifier
else:
    import build_ctl
    import package_two_in_one as packaging
    import toolchain
    import verify_release as verifier

ROOT = toolchain.repo_root()
MODULE = ROOT / "module"
TEMPLATE = (MODULE / "module.prop.in").read_text(encoding="utf-8")
DEFAULTS = {
    "AUTO_START": "true",
    "TUN_MODE": "kernel",
    "DNS_MODE": "kernel",
    "TUN_NAME": "tailscale0",
    "PORT": "41641",
    "PROXY_LISTEN": "",
    "DNS_LISTEN": "",
    "TAILDROP_DIR": "/sdcard/Download/Taildrop",
    "TAILDROP_AUTO_RECEIVE": "true",
    "VERBOSE": "0",
    "EXTRA_DAEMON_FLAGS": "",
    "WAKE_MODE": "off",
    "APP_SPLIT_MODE": "off",
    "APP_SPLIT_PACKAGES": "",
}


class TempTest(unittest.TestCase):
    def setUp(self) -> None:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)


class ToolchainTests(TempTest):
    def test_artifact_paths(self) -> None:
        self.assertEqual(toolchain.tailscaled_output(self.root), self.root / "build/tailscale/arm64-v8a/tailscaled")
        self.assertEqual(toolchain.ctl_output(self.root), self.root / "build/ctl/arm64-v8a/taildroid-ctl")
        self.assertEqual(toolchain.app_apk(self.root, "release"), self.root / "app/build/outputs/apk/release/app-release.apk")
        self.assertEqual(toolchain.two_in_one_apk(self.root, "release", "1.0.0"), self.root / "dist/TailDroid-1.0.0-arm64-v8a.apk")

    def test_find_cargo_preserves_rustup_proxy_name(self) -> None:
        rustup = self.root / "rustup"
        rustup.touch(0o755)
        cargo = self.root / "cargo"
        cargo.symlink_to(rustup)
        with patch.dict(os.environ, {"PATH": str(self.root)}):
            self.assertEqual(toolchain.find_cargo(), cargo)
        with patch.object(toolchain.shutil, "which", return_value=None):
            with self.assertRaisesRegex(RuntimeError, "Cargo toolchain not found on PATH."):
                toolchain.find_cargo()

    def test_verify_ctl_requires_static_16kb_arm64_elf(self) -> None:
        binary = toolchain.ctl_output(self.root)
        with self.assertRaises(FileNotFoundError):
            build_ctl.verify(self.root)
        binary.parent.mkdir(parents=True)
        binary.write_bytes(elf_fixture())
        with patch("builtins.print"):
            build_ctl.verify(self.root)
        for data, error in (
            (elf_fixture(interpreter=True), "must not contain PT_INTERP"),
            (elf_fixture(needed=True), "must not declare DT_NEEDED"),
            (elf_fixture(entry=0), "lacks an entry point"),
            (elf_fixture(alignment=4096), "PT_LOAD alignment"),
            (elf_fixture(machine=62), "AArch64 ELF64"),
        ):
            with self.subTest(error=error), self.assertRaisesRegex(ValueError, error):
                binary.write_bytes(data)
                build_ctl.verify(self.root)

    def test_release_apk_prefers_signed_then_unsigned(self) -> None:
        signed = toolchain.app_apk(self.root, "release")
        signed.parent.mkdir(parents=True)
        unsigned = signed.with_name("app-release-unsigned.apk")
        unsigned.touch()
        self.assertEqual(toolchain.app_apk(self.root, "release"), unsigned)
        signed.touch()
        self.assertEqual(toolchain.app_apk(self.root, "release"), signed)

    def test_debug_and_suffix_naming(self) -> None:
        for profile, version, suffix, expected in (
            ("debug", "1.0.0", None, "TailDroid-1.0.0-debug-arm64-v8a.apk"),
            ("debug", "1.0.0-debug", "", "TailDroid-1.0.0-debug-arm64-v8a.apk"),
            ("release", "1.0.0", " --ci.42 ", "TailDroid-1.0.0-ci.42-arm64-v8a.apk"),
        ):
            with self.subTest(profile=profile, version=version, suffix=suffix):
                self.assertEqual(toolchain.two_in_one_apk_name(profile, version, suffix), expected)
        for abi in ("arm64-v8a", "x86_64", "armeabi-v7a"):
            self.assertEqual(toolchain.two_in_one_apk_name("release", "1.1.0", abi=abi), f"TailDroid-1.1.0-{abi}.apk")
        with self.assertRaises(ValueError):
            toolchain.two_in_one_apk_name("release", "1.1.0", abi="armv7")

    def test_invalid_apk_name_parts(self) -> None:
        for suffix in ("../bad", "x/y", "a..b", "--", "foo bar", '$(id)', "\\path"):
            with self.subTest(suffix=suffix), self.assertRaises(ValueError):
                toolchain.two_in_one_apk_name("release", "1.0.0", suffix)
        for profile, version in (("bad", "1.0.0"), ("release", "../bad"), ("debug", "1.0.0\nid=x")):
            with self.subTest(profile=profile, version=version), self.assertRaises(ValueError):
                toolchain.two_in_one_apk_name(profile, version)

    def test_sdk_and_java_properties(self) -> None:
        local_sdk = self.root / "sdk with spaces"
        home_sdk = self.root / "home-sdk"
        for sdk in (local_sdk, home_sdk):
            sdk.mkdir()
        (self.root / "local.properties").write_text(
            f"sdk.dir={local_sdk}\nkey\\ alias : test\\u0020\\\n  name\n", encoding="utf-8",
        )
        for version in ("36.0.0", "36.1.0-rc1", "36.1.0"):
            tool = local_sdk / "build-tools" / version / "zipalign"
            tool.parent.mkdir(parents=True)
            tool.touch(0o755)
        with patch.dict(os.environ, {"ANDROID_HOME": str(home_sdk)}):
            self.assertEqual(toolchain.android_sdk_dir(self.root), local_sdk.resolve())
            self.assertEqual(toolchain.find_build_tool(self.root, "zipalign").parent.name, "36.1.0")
        self.assertEqual(toolchain.read_java_properties(self.root / "local.properties")["key alias"], "test name")

    def test_publish_replaces_artifacts_and_optional_idsig(self) -> None:
        out = self.root / "dist/TailDroid-1.0.0-arm64-v8a.apk"
        for apk, tag, idsig in (
            (self.root / "first.apk", b"first", True),
            (self.root / "second.apk", b"second", False),
        ):
            apk.write_bytes(tag)
            toolchain.apk_sha256(apk).write_bytes(tag + b" digest")
            if idsig:
                toolchain.apk_idsig(apk).write_bytes(tag + b" signature")
            toolchain.publish_apk(apk, out)
            self.assertEqual(out.read_bytes(), tag)
            self.assertEqual(toolchain.apk_sha256(out).read_bytes(), tag + b" digest")
            self.assertEqual(toolchain.apk_idsig(out).exists(), idsig)

    def test_publish_rolls_back_sidecars_if_apk_replace_fails(self) -> None:
        out = self.root / "dist/TailDroid-1.0.0-arm64-v8a.apk"
        out.parent.mkdir()
        staged = self.root / "signed.apk"
        for apk, contents in ((out, b"old"), (staged, b"new")):
            apk.write_bytes(contents)
            toolchain.apk_sha256(apk).write_bytes(contents)
            toolchain.apk_idsig(apk).write_bytes(contents)

        def fail_apk_replace(source: Path, target: Path) -> None:
            if source == staged:
                raise OSError("injected APK publication failure")
            replace(source, target)

        replace = os.replace
        with patch.object(toolchain.os, "replace", side_effect=fail_apk_replace), self.assertRaises(OSError):
            toolchain.publish_apk(staged, out)
        for artifact in (out, toolchain.apk_sha256(out), toolchain.apk_idsig(out)):
            self.assertEqual(artifact.read_bytes(), b"old")


class PackagingTests(TempTest):
    def test_badging_parses_only_the_package_line(self) -> None:
        badging = (
            "package: name='moe.kmou424.taildroid' versionCode='42' versionName='1.2.3-debug'\n"
            "application-label:'TailDroid'\n"
        )
        self.assertEqual(packaging.parse_aapt2_badging(badging), (42, "1.2.3-debug"))
        for output in (
            "",
            "package: name='moe.kmou424.taildroid' versionCode='x' versionName='1'",
            "package: name='moe.kmou424.taildroid' versionCode='42'",
            "package: versionCode='42' versionName='1'",
            "package: name='wrong.app' versionCode='42' versionName='1'",
            "other: name='moe.kmou424.taildroid' versionCode='42' versionName='1'",
        ):
            with self.subTest(output=output), self.assertRaises(ValueError):
                packaging.parse_aapt2_badging(output)

    @staticmethod
    def xmltree_metadata(key: str, value: str, indent: str = "      ") -> str:
        name = f'"{packaging.APPLICATION_ID}.{key}"'
        return (
            f"{indent}E: meta-data (line=14)\n"
            f"{indent}  A: http://schemas.android.com/apk/res/android:name(0x01010003)={name} (Raw: {name})\n"
            f"{indent}  A: http://schemas.android.com/apk/res/android:value(0x01010024)={value}\n"
        )

    def test_manifest_module_version_accepts_decimal_and_hex(self) -> None:
        for code, expected in (("1042", 1042), ("0x412", 1042), ("0x7fffffff", 2**31 - 1)):
            with self.subTest(code=code):
                output = (
                    "N: android=http://schemas.android.com/apk/res/android (line=2)\n"
                    "  E: manifest (line=2)\n    E: application (line=10)\n"
                    + self.xmltree_metadata("MODULE_VERSION_CODE", code)
                    + self.xmltree_metadata("MODULE_VERSION_NAME", '"1.2.3-dirty" (Raw: "1.2.3-dirty")')
                )
                self.assertEqual(packaging.parse_aapt2_manifest_module_version(output), (expected, "1.2.3-dirty"))

    def test_manifest_module_version_rejects_missing_duplicate_and_misplaced_metadata(self) -> None:
        manifest = "  E: manifest (line=2)\n"
        app = manifest + "    E: application (line=10)\n"
        code = self.xmltree_metadata("MODULE_VERSION_CODE", "1042")
        name = self.xmltree_metadata("MODULE_VERSION_NAME", '"1.2.3"')
        for output, error in (
            (app + code, "Missing.*MODULE_VERSION_NAME"),
            (app + name, "Missing.*MODULE_VERSION_CODE"),
            (app + code + name + code, "Duplicate.*MODULE_VERSION_CODE"),
            (app + code + name + name, "Duplicate.*MODULE_VERSION_NAME"),
            (app + code + name.replace("android:value", "android:resource"), "MODULE_VERSION_NAME.*android:value"),
            (app + name + "      E: activity (line=12)\n"
             + self.xmltree_metadata("MODULE_VERSION_CODE", "1042", "        "), "direct application metadata"),
            (manifest + self.xmltree_metadata("MODULE_VERSION_CODE", "1042", "    ")
             + "    E: application (line=10)\n" + name, "direct application metadata"),
            (app + code + name + "      E: service (line=24)\n"
             + self.xmltree_metadata("MODULE_VERSION_NAME", '"unrelated"', "        "), "direct application metadata"),
        ):
            with self.subTest(output=output), self.assertRaisesRegex(ValueError, error):
                packaging.parse_aapt2_manifest_module_version(output)

    def test_manifest_module_version_rejects_invalid_values(self) -> None:
        app = "  E: manifest (line=2)\n    E: application (line=10)\n"
        for code in ("0", "-1", "2147483648", "0x80000000", "0x", '"1042"', "@0x7f010001"):
            with self.subTest(code=code), self.assertRaisesRegex(ValueError, "Invalid.*MODULE_VERSION_CODE"):
                packaging.parse_aapt2_manifest_module_version(
                    app + self.xmltree_metadata("MODULE_VERSION_CODE", code)
                    + self.xmltree_metadata("MODULE_VERSION_NAME", '"1.2.3"'),
                )
        for name in ('""', '"1.2.3 bad"', '"1..2"', "@0x7f010001"):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "Invalid.*MODULE_VERSION_NAME"):
                packaging.parse_aapt2_manifest_module_version(
                    app + self.xmltree_metadata("MODULE_VERSION_CODE", "1042")
                    + self.xmltree_metadata("MODULE_VERSION_NAME", name),
                )

    def test_read_apk_module_version_dumps_compiled_manifest(self) -> None:
        apk = self.root / "source.apk"
        output = (
            "  E: manifest (line=2)\n    E: application (line=10)\n"
            + self.xmltree_metadata("MODULE_VERSION_CODE", "1042")
            + self.xmltree_metadata("MODULE_VERSION_NAME", '"1.2.3"')
        )
        with (
            patch.object(toolchain, "find_build_tool", return_value="aapt2") as find,
            patch.object(toolchain, "run_checked", return_value=output) as run,
        ):
            self.assertEqual(packaging.read_apk_module_version(self.root, apk), (1042, "1.2.3"))
        find.assert_called_once_with(self.root, "aapt2")
        run.assert_called_once_with(["aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", apk], capture=True)

    def test_render_module_prop(self) -> None:
        self.assertEqual(packaging.render_module_prop(TEMPLATE, "1.2.3", 1042, 42).decode(), (
            "id=taildroid\nname=TailDroid\nversion=1.2.3\nversionCode=1042\nappVersionCode=42\nauthor=kmou424\n"
            "description=Tailscale root module and Companion app for Android\n"
        ))
        self.assertIn(b"\nversionCode=42\nappVersionCode=42\n", packaging.render_module_prop(TEMPLATE, "1.2.3", 42))
        with self.assertRaises(ValueError):
            packaging.render_module_prop(TEMPLATE, "1\nid=other", 42)
        for code in (-1, True, 1.5, "42"):
            with self.subTest(code=code):
                with self.assertRaisesRegex(ValueError, "Invalid module version"):
                    packaging.render_module_prop(TEMPLATE, "1.2.3", code)
                with self.assertRaisesRegex(ValueError, "Invalid Companion app version"):
                    packaging.render_module_prop(TEMPLATE, "1.2.3", 1042, code)

    def test_signing_entry_scope(self) -> None:
        for name in ("meta-inf/cert.sf", "META-INF/MANIFEST.MF", "META-INF/CERT.RSA", "META-INF/SIG-TEST"):
            self.assertTrue(packaging.is_signing_entry(name), name)
        for name in ("CERT.RSA", "META-INF/CERT.RSA.txt", "META-INF/nested/CERT.RSA", "META-INF/LICENSE"):
            self.assertFalse(packaging.is_signing_entry(name), name)

    def test_inject_payload_preserves_app_entries_and_rejects_collisions(self) -> None:
        source, output = self.root / "source.apk", self.root / "out.apk"
        with zipfile.ZipFile(source, "w") as archive:
            archive.writestr("classes.dex", b"dex", compress_type=zipfile.ZIP_STORED)
            archive.writestr("META-INF/com/example/metadata", b"metadata")
            archive.writestr("META-INF/OLD.RSA", b"old")
        payload = {"module.prop": b"module", "bin/taildroid-ctl": elf_fixture()}
        packaging.inject_payload(source, output, payload)
        with zipfile.ZipFile(output) as archive:
            self.assertEqual(archive.namelist(), ["classes.dex", "META-INF/com/example/metadata", *payload])
            self.assertEqual(archive.read("classes.dex"), b"dex")
            self.assertEqual(archive.getinfo("classes.dex").compress_type, zipfile.ZIP_STORED)
            for name, data in payload.items():
                self.assertEqual(archive.read(name), data)
                self.assertEqual(archive.getinfo(name).date_time, (1980, 1, 1, 0, 0, 0))
            self.assertEqual(archive.getinfo("bin/taildroid-ctl").external_attr >> 16 & 0o777, 0o755)
        with self.assertRaisesRegex(ValueError, "payload collision"):
            packaging.inject_payload(source, output, {"classes.dex": b"collision"})

    def test_payload_inventory(self) -> None:
        port = toolchain.tailscaled_output(self.root)
        port.parent.mkdir(parents=True)
        port.write_bytes(b"arm64")
        ctl = toolchain.ctl_output(self.root)
        ctl.parent.mkdir(parents=True)
        ctl.write_bytes(elf_fixture())
        (self.root / "module").symlink_to(MODULE, target_is_directory=True)
        (self.root / "THIRD_PARTY_NOTICES.md").write_bytes(b"notice")
        payload = packaging.payload_files(self.root, 1042, "1.2.3", 42)
        self.assertEqual(tuple(payload), packaging.PAYLOAD_ENTRIES)
        self.assertEqual(verifier.read_module_version(payload["module.prop"]), (1042, "1.2.3", 42))
        self.assertEqual(payload["bin/tailscaled"], b"arm64")
        self.assertEqual(payload["bin/taildroid-ctl"], elf_fixture())
        self.assertEqual(payload["THIRD_PARTY_NOTICES.txt"], b"notice")
        self.assertEqual(payload["META-INF/com/google/android/updater-script"], b"#MAGISK\n")
        self.assertNotIn("bin/tailscale", payload)
        self.assertNotIn("scripts/inotify-handler.sh", payload)

    def test_packager_rejects_wrong_application_id_before_signing(self) -> None:
        apk = self.root / "source.apk"
        apk.touch()
        with (
            patch.object(toolchain, "find_build_tool", return_value="aapt2"),
            patch.object(toolchain, "run_checked", return_value="package: name='wrong.app' versionCode='1' versionName='1.0.0'"),
            patch.object(packaging, "signing_credentials") as signing,
            self.assertRaisesRegex(ValueError, "application ID"),
        ):
            packaging.package_two_in_one(self.root, profile="debug", app_apk=apk)
        signing.assert_not_called()

    def test_audit_blocks_malformed_apk_before_publish(self) -> None:
        source = self.root / "source.apk"
        for binary in (toolchain.tailscaled_output(self.root), toolchain.ctl_output(self.root)):
            binary.parent.mkdir(parents=True)
            binary.write_bytes(elf_fixture())
        (self.root / "module").symlink_to(MODULE, target_is_directory=True)
        (self.root / "THIRD_PARTY_NOTICES.md").write_bytes(b"notice")
        output = toolchain.two_in_one_apk(self.root, "debug", "1.0.0")

        def copy_apk(command, **kwargs):
            if command[0] == "zipalign":
                shutil.copyfile(command[-2], command[-1])
            else:
                shutil.copyfile(command[-1], command[-2])
                toolchain.apk_idsig(command[-2]).touch()

        with (
            patch.object(packaging, "read_apk_version", return_value=(42, "1.0.0")),
            patch.object(packaging, "read_apk_module_version", return_value=(1042, "1.2.3")),
            patch.object(packaging, "signing_credentials", return_value=(source, "", "", "")),
            patch.object(packaging, "verify_alignment_and_signature"),
            patch.object(verifier, "verify_locales") as verify_locales,
            patch.object(toolchain, "find_build_tool", side_effect=lambda root, name: name),
            patch.object(toolchain, "run_checked", side_effect=copy_apk),
        ):
            for contents in (b"valid", b"\xcf\xfa\xed\xfe"):
                with zipfile.ZipFile(source, "w") as archive:
                    archive.writestr("assets/fixture", contents)
                    archive.writestr("lib/arm64-v8a/libtest.so", elf_fixture())
                if contents == b"valid":
                    self.assertEqual(packaging.package_two_in_one(self.root, profile="debug", app_apk=source), output)
                    self.assertEqual(verifier.audit_zip(output), (1042, "1.2.3", 42))
                    published = output.read_bytes()
                    verify_locales.side_effect = ValueError("missing APK string configurations: zh")
                    with self.assertRaisesRegex(ValueError, "missing APK string configurations: zh"):
                        packaging.package_two_in_one(self.root, profile="debug", app_apk=source)
                    self.assertEqual(output.read_bytes(), published)
                    verify_locales.side_effect = None
                else:
                    with self.assertRaisesRegex(ValueError, "unexpected binary payload"):
                        packaging.package_two_in_one(self.root, profile="debug", app_apk=source)
                    self.assertEqual(output.read_bytes(), published)
            with zipfile.ZipFile(source, "w") as archive:
                archive.writestr("classes.dex", b"dex")
            toolchain.ctl_output(self.root).write_bytes(elf_fixture(alignment=4096))
            with self.assertRaisesRegex(ValueError, "bin/taildroid-ctl: invalid PT_LOAD alignment"):
                packaging.package_two_in_one(self.root, profile="debug", app_apk=source)
            self.assertEqual(output.read_bytes(), published)


def elf_fixture(
    *, machine: int = 183, alignment: int = 16384, kind: int = 1, vaddr: int = 0,
    interpreter: bool = False, needed: bool = False, entry: int | None = None,
) -> bytes:
    header, segment, dyn = verifier.ELF64_HEADER, verifier.ELF64_PROGRAM_HEADER, verifier.ELF64_DYNAMIC_ENTRY
    phnum = 1 + int(interpreter) + int(needed)
    interp = b"/system/bin/linker64\0" if interpreter else b""
    dynamic = dyn.pack(1, 0) + dyn.pack(0, 0) if needed else b""
    offset = header.size + phnum * segment.size
    size = offset + len(interp) + len(dynamic)
    entry_addr = (vaddr + header.size) if entry is None else entry
    data = header.pack(
        b"\x7fELF\x02\x01\x01".ljust(16, b"\0"), 3, machine, 1, entry_addr, header.size, 0, 0,
        header.size, segment.size, phnum, 0, 0, 0,
    ) + segment.pack(kind, 5, 0, vaddr, 0, size, size, alignment)
    if interpreter:
        data += segment.pack(3, 4, offset, 0, 0, len(interp), len(interp), 1)
    if needed:
        data += segment.pack(2, 6, offset + len(interp), 0, 0, len(dynamic), len(dynamic), 8)
    return data + interp + dynamic


FORMAT_TOKEN = re.compile(r"%(?:(\d+)\$)?([-#+ 0,(]*\d*(?:\.\d+)?[A-Za-z%])")


def format_signature(text: str) -> Counter[tuple[int, str]]:
    signature: Counter[tuple[int, str]] = Counter()
    next_index = 1
    offset = 0
    while (start := text.find("%", offset)) != -1:
        token = FORMAT_TOKEN.match(text, start)
        if token is None:
            raise ValueError(f"Invalid format token in {text!r}")
        index, conversion = token.groups()
        if conversion == "%":
            signature[(0, conversion)] += 1
        else:
            signature[(int(index) if index else next_index, conversion)] += 1
            if index is None:
                next_index += 1
        offset = token.end()
    return signature


def resource_catalog(root: ElementTree.Element) -> dict[tuple[str, str], list[str] | dict[str, str]]:
    catalog: dict[tuple[str, str], list[str] | dict[str, str]] = {}

    def text(element: ElementTree.Element) -> str:
        value = "".join(element.itertext())
        if not value.strip():
            raise ValueError(f"Empty translation in {element.tag}")
        return value

    for entry in root:
        key = (entry.tag, entry.attrib["name"])
        if key in catalog:
            raise ValueError(f"Duplicate resource {key}")
        if entry.tag == "plurals":
            quantities = {item.attrib["quantity"]: text(item) for item in entry}
            if "other" not in quantities or len(quantities) != len(entry):
                raise ValueError(f"Missing other or duplicate plural quantity in {key}")
            catalog[key] = quantities
        elif entry.tag == "string-array":
            catalog[key] = [text(item) for item in entry]
        elif entry.tag == "string":
            catalog[key] = [text(entry)]
        else:
            raise ValueError(f"Unexpected catalog resource {key}")
    return catalog


def verify_catalog_parity(default: ElementTree.Element, localized: ElementTree.Element) -> None:
    expected, actual = resource_catalog(default), resource_catalog(localized)
    if expected.keys() != actual.keys():
        raise ValueError(f"Missing resources: {expected.keys() - actual.keys()}, extra resources: {actual.keys() - expected.keys()}")
    for key, source in expected.items():
        target = actual[key]
        if isinstance(source, dict):
            assert isinstance(target, dict)
            pairs = ((source.get(quantity, source["other"]), value) for quantity, value in target.items())
        else:
            assert isinstance(target, list)
            if len(source) != len(target):
                raise ValueError(f"Array length mismatch in {key}")
            pairs = zip(source, target)
        for original, translation in pairs:
            if format_signature(original) != format_signature(translation):
                raise ValueError(f"Format mismatch in {key}: {original!r} vs {translation!r}")


class VerifierTests(TempTest):
    def test_resource_catalogs_have_identical_keys_array_lengths_and_formats(self) -> None:
        resources = ROOT / "app/src/main/res"
        default = ElementTree.parse(resources / "values/strings.xml").getroot()
        for qualifier in ("values-b+zh+Hans", "values-b+zh+Hant"):
            with self.subTest(qualifier=qualifier):
                verify_catalog_parity(default, ElementTree.parse(resources / qualifier / "strings.xml").getroot())
        self.assertEqual(len(resource_catalog(default)["string-array", "refresh_texts"]), 4)
        self.assertFalse((resources / "values-zh").exists())

    def test_catalog_parity_rejects_missing_duplicate_empty_and_incompatible_resources(self) -> None:
        string = '<string name="label">%1$s %2$.1f %1$s %%</string>'
        array = '<string-array name="array"><item>%d</item><item>Done</item></string-array>'
        plural = '<plurals name="count"><item quantity="one">%d file</item><item quantity="other">%d files</item></plurals>'

        def xml(*entries: str) -> ElementTree.Element:
            return ElementTree.fromstring("<resources>" + "".join(entries) + "</resources>")

        default = xml(string, array, plural)
        translated_plural = '<plurals name="count"><item quantity="other">%d 個檔案</item></plurals>'
        verify_catalog_parity(default, xml(string.replace("%1$s %2$.1f %1$s", "%2$.1f %1$s %1$s"), array, translated_plural))
        for entries, reason in (
            ((array, plural), "Missing resources"),
            ((string, array, plural, '<string name="extra">Extra</string>'), "extra resources"),
            ((string, string, array, plural), "Duplicate resource"),
            ((string.replace("%1$s %2$.1f %1$s %%", ""), array, plural), "Empty translation"),
            ((string.replace("%1$s %2$.1f %1$s", "%1$s %2$.1f"), array, plural), "Format mismatch"),
            ((string.replace("%%", "%3$d %%"), array, plural), "Format mismatch"),
            ((string.replace("%2$.1f", "%2$s"), array, plural), "Format mismatch"),
            ((string.replace(".1f", ".2f"), array, plural), "Format mismatch"),
            ((string.replace("%%", "%"), array, plural), "Invalid format token"),
            ((string, array.replace("<item>Done</item>", ""), plural), "Array length mismatch"),
            ((string, array.replace("%d", "%s"), plural), "Format mismatch"),
            ((string, array, translated_plural.replace('quantity="other"', 'quantity="one"')), "Missing other"),
            ((string, array, translated_plural.replace("</plurals>", '<item quantity="other">%d 個檔案</item></plurals>')), "duplicate plural quantity"),
            ((string, array, translated_plural.replace("%d", "%s")), "Format mismatch"),
        ):
            with self.subTest(reason=reason, entries=entries), self.assertRaisesRegex(ValueError, reason):
                verify_catalog_parity(default, xml(*entries))

    def test_verify_locales_requires_default_and_both_chinese_scripts_on_each_core_string(self) -> None:
        apk = self.write_apk()
        resource_dump = [
            f'  resource 0x7f12000{index} string/{name}\n    () "{name}"\n'
            '    (b+zh+Hans) "概览"\n    (b+zh+Hant) "總覽"\n'
            for index, name in enumerate(verifier.CORE_STRINGS)
        ]
        config = '  resource 0x7f120010 xml/locales_config\n    () (file) res/xml/locales_config.xml type=XML\n'
        locale_xml = "  E: locale-config (line=2)\n" + "".join(
            f'    E: locale (line=3)\n      A: http://schemas.android.com/apk/res/android:name(0x01010003)="{tag}"\n'
            for tag in ("en", "zh-Hans", "zh-Hant")
        )
        complete = "".join(resource_dump) + config
        with (
            patch.object(toolchain, "find_build_tool", return_value="aapt2"),
            patch.object(toolchain, "run_checked", side_effect=[complete, locale_xml]) as run,
        ):
            verifier.verify_locales(self.root, apk)
            self.assertEqual(run.call_count, 2)
            run.side_effect = [complete.replace('() "overview"', '() @string/overview_default'), locale_xml]
            verifier.verify_locales(self.root, apk)
            for before, after, missing in (
                ('    (b+zh+Hant) "總覽"\n', "", "b+zh+Hant"),
                ("(b+zh+Hans)", "(zh)", "b+zh+Hans"),
                ("(b+zh+Hant)", "(zh-rTW)", "b+zh+Hant"),
                ("()", "(en)", "default"),
            ):
                run.side_effect = [resource_dump[0].replace(before, after) + "".join(resource_dump[1:]) + config]
                with self.subTest(missing=missing), self.assertRaisesRegex(ValueError, re.escape(f"string/overview missing APK string configurations: {missing}")):
                    verifier.verify_locales(self.root, apk)
            run.side_effect = [complete, locale_xml.replace('="zh-Hant"', '="zh"')]
            with self.assertRaisesRegex(ValueError, "APK locale configuration must declare"):
                verifier.verify_locales(self.root, apk)
            run.side_effect = ["".join(resource_dump)]
            with self.assertRaisesRegex(ValueError, "APK missing xml/locales_config"):
                verifier.verify_locales(self.root, apk)

    def write_apk(self, extra: dict[str, bytes] | None = None, missing: str | None = None) -> Path:
        apk = self.root / "TailDroid-1.0.0-arm64-v8a.apk"
        data = dict.fromkeys(packaging.PAYLOAD_ENTRIES, b"data")
        data.update({
            "module.prop": packaging.render_module_prop(TEMPLATE, "2.0.0", 1042, 42),
            "lib/arm64-v8a/libtest.so": elf_fixture(),
            "customize.sh": b"package_abi='arm64-v8a'",
            "bin/tailscaled": elf_fixture(interpreter=True), "bin/taildroid-ctl": elf_fixture(),
        })
        data.update(extra or {})
        if missing is not None:
            del data[missing]
        with zipfile.ZipFile(apk, "w") as archive:
            archive.writestr("classes.dex", b"dex")
            for name, contents in data.items():
                archive.writestr(name, contents)
        return apk

    def test_elf_load_alignments(self) -> None:
        self.assertEqual(verifier.elf_load_alignments(elf_fixture()), [16384])
        self.assertEqual(verifier.elf_load_alignments(elf_fixture(alignment=65536)), [65536])
        for data in (
            elf_fixture(machine=62), elf_fixture(alignment=4096), elf_fixture(alignment=24576),
            elf_fixture(vaddr=4096), elf_fixture(kind=0), elf_fixture()[:-1], b"\x7fELF",
        ):
            with self.subTest(data=data), self.assertRaises(ValueError):
                verifier.elf_load_alignments(data)

    def test_arm_eabi32_requires_soft_float_and_16k_load_segments(self) -> None:
        header, program = verifier.ELF32_HEADER, verifier.ELF32_PROGRAM_HEADER
        size = header.size + program.size
        for flags, align in ((0x05000200, 16384), (0x05000400, 16384), (0x05000200, 4096)):
            data = header.pack(b"\x7fELF\x01\x01\x01".ljust(16, b"\0"), 3, 40, 1, 32, header.size, 0,
                               flags, header.size, program.size, 1, 0, 0, 0)
            data += program.pack(1, 0, 0, 0, size, size, 5, align)
            if flags == 0x05000200 and align == 16384:
                self.assertEqual(verifier.elf_load_alignments(data, abi="armeabi-v7a", require_static=True), [16384])
            else:
                with self.assertRaises(ValueError):
                    verifier.elf_load_alignments(data, abi="armeabi-v7a")

    def test_missing_jni_and_mismatched_installer(self) -> None:
        with self.assertRaisesRegex(ValueError, "missing JNI"):
            verifier.audit_zip(self.write_apk(missing="lib/arm64-v8a/libtest.so"))
        with self.assertRaisesRegex(ValueError, "installer ABI"):
            verifier.audit_zip(self.write_apk({"customize.sh": b"package_abi='x86_64'"}))

    def test_zip_audits_arm64_libraries(self) -> None:
        self.assertEqual(
            verifier.audit_zip(self.write_apk({"lib/arm64-v8a/libtest.so": elf_fixture()})), (1042, "2.0.0", 42),
        )
        for extra, error in (
            ({"lib/x86_64/libhost.so": elf_fixture(machine=62)}, "path or ABI"),
            ({"lib/arm64-v8a/libtest.so": elf_fixture(alignment=4096)}, "PT_LOAD alignment"),
            ({"bin/tailscaled": elf_fixture(machine=62)}, "AArch64 ELF64"),
            ({"bin/taildroid-ctl": b"#!/bin/sh\n"}, "bin/taildroid-ctl: truncated ELF64"),
            ({"bin/taildroid-ctl": elf_fixture(alignment=4096)}, "bin/taildroid-ctl: invalid PT_LOAD alignment"),
            ({"bin/taildroid-ctl": elf_fixture(machine=62)}, "bin/taildroid-ctl: expected .*AArch64 ELF64"),
            ({"bin/taildroid-ctl": elf_fixture(interpreter=True)}, "bin/taildroid-ctl: .*PT_INTERP"),
            ({"bin/extra": b"junk"}, "unexpected Root module entry"),
            ({"scripts/inotify-handler.sh": b"stale"}, "unexpected Root module entry: scripts/inotify-handler.sh"),
            ({"assets/host": b"\xcf\xfa\xed\xfe"}, "unexpected binary payload"),
            ({"assets/../host": b"junk"}, "unsafe ZIP entry"),
        ):
            with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, error):
                verifier.audit_zip(self.write_apk(extra))

    def test_zip_distinguishes_universal_mach_o_from_java_classes(self) -> None:
        for header in (b"\xca\xfe\xba\xbe\x00\x00\x00\x2d", b"\xca\xfe\xba\xbe\xff\xff\x00\x41"):
            with self.subTest(header=header):
                self.assertEqual(verifier.audit_zip(self.write_apk({"assets/fixture": header})), (1042, "2.0.0", 42))
        for magic, count in (
            (b"\xca\xfe\xba\xbe", b"\x00\x00\x00\x01"),
            (b"\xbe\xba\xfe\xca", b"\x00\x00\x00\x10"),
            (b"\xbe\xba\xfe\xca", b"\x02\x00\x00\x00"),
        ):
            with self.subTest(magic=magic, count=count), self.assertRaisesRegex(ValueError, "unexpected binary payload"):
                verifier.audit_zip(self.write_apk({"assets/fixture": magic + count}))

    def test_zip_rejects_missing_and_duplicate_entries(self) -> None:
        apk = self.write_apk(missing="bin/taildroid-ctl")
        with self.assertRaisesRegex(ValueError, "missing Root module entries: bin/taildroid-ctl"):
            verifier.audit_zip(apk)
        apk = self.write_apk()
        with zipfile.ZipFile(apk, "a") as archive, self.assertWarns(UserWarning):
            archive.writestr("module.prop", b"duplicate")
        with self.assertRaisesRegex(ValueError, "duplicate ZIP entry"):
            verifier.audit_zip(apk)

    def test_module_prop_and_zip_audit_reject_invalid_versions(self) -> None:
        prop = packaging.render_module_prop(TEMPLATE, "2.0.0", 1042, 42)
        for field, replacement, error in (
            (b"appVersionCode=42\n", b"", "appVersionCode"),
            (b"appVersionCode=42\n", b"appVersionCode=-1\n", "appVersionCode"),
            (b"appVersionCode=42\n", b"appVersionCode=foo\n", "appVersionCode"),
            (b"appVersionCode=42\n", b"appVersionCode=42\nappVersionCode=42\n", "duplicate.*appVersionCode"),
            (b"versionCode=1042\n", b"versionCode=-1\n", "versionCode"),
            (b"version=2.0.0\n", b"version=\n", "version"),
        ):
            with self.subTest(replacement=replacement):
                invalid = prop.replace(field, replacement)
                with self.assertRaisesRegex(ValueError, error):
                    verifier.read_module_version(invalid)
                with self.assertRaisesRegex(ValueError, error):
                    verifier.audit_zip(self.write_apk({"module.prop": invalid}))

    def test_verify_compares_module_and_app_versions_independently(self) -> None:
        apk = self.write_apk()
        sidecar = toolchain.apk_sha256(apk)
        sidecar.write_text(f"{toolchain.sha256_digest(apk)}  {apk.name}\n", encoding="ascii")
        with (
            patch.object(packaging, "read_apk_version", return_value=(42, "1.0.0")),
            patch.object(packaging, "read_apk_module_version", return_value=(1042, "2.0.0")),
            patch.object(packaging, "verify_alignment_and_signature") as tools,
            patch.object(verifier, "verify_locales") as locales,
            patch("builtins.print") as report,
        ):
            verifier.verify(self.root, apk)
            tools.assert_called_once_with(self.root, apk)
            locales.assert_called_once_with(self.root, apk, legacy=False)
            report.assert_called_once_with(
                f"Verified {apk} ({apk.stat().st_size} bytes, app 1.0.0 (42), module 2.0.0 (1042))",
            )
            for code, name, app_code, error in (
                (1043, "2.0.0", 42, "differs from APK manifest metadata"),
                (1042, "2.1.0", 42, "differs from APK manifest metadata"),
                (1042, "2.0.0", 43, "appVersionCode 43 differs from APK versionCode 42"),
            ):
                with self.subTest(code=code, name=name, app_code=app_code), self.assertRaisesRegex(ValueError, error):
                    prop = packaging.render_module_prop(TEMPLATE, name, code, app_code)
                    self.write_apk({"module.prop": prop})
                    sidecar.write_text(f"{toolchain.sha256_digest(apk)}  {apk.name}\n", encoding="ascii")
                    verifier.verify(self.root, apk)
        sidecar.write_text(f"{'0' * 64}  {apk.name}\n", encoding="ascii")
        with self.assertRaisesRegex(ValueError, "SHA-256 sidecar does not match"):
            verifier.verify_sha256(apk)

    def test_verifier_rejects_wrong_application_id(self) -> None:
        apk = self.write_apk()
        toolchain.apk_sha256(apk).write_text(f"{toolchain.sha256_digest(apk)}  {apk.name}\n", encoding="ascii")
        with (
            patch.object(toolchain, "find_build_tool", return_value="aapt2"),
            patch.object(toolchain, "run_checked", return_value="package: name='wrong.app' versionCode='1' versionName='1.0.0'"),
            self.assertRaisesRegex(ValueError, "application ID"),
        ):
            verifier.verify(self.root, apk)

    def test_verify_requires_successful_v4_sidecar_verification(self) -> None:
        apk = self.write_apk()
        idsig = toolchain.apk_idsig(apk)
        with self.assertRaisesRegex(FileNotFoundError, "v4 signature sidecar missing"):
            packaging.verify_alignment_and_signature(self.root, apk)
        idsig.touch()
        report = "Verified using v4 scheme (APK Signature Scheme v4): "
        with (
            patch.object(toolchain, "find_build_tool", side_effect=lambda root, name: name),
            patch.object(toolchain, "run_checked", return_value=report + "false") as run,
        ):
            with self.assertRaisesRegex(ValueError, "v4 signature did not verify"):
                packaging.verify_alignment_and_signature(self.root, apk)
            self.assertEqual(
                run.call_args.args, (["apksigner", "verify", "--verbose", "--v4-signature-file", idsig, apk],),
            )
            run.return_value = report + "true"
            packaging.verify_alignment_and_signature(self.root, apk)


class ControlTests(TempTest):
    @classmethod
    def setUpClass(cls) -> None:
        target_dir = ROOT / "ctl/target"
        subprocess.run(
            [toolchain.find_cargo(), "build", "--manifest-path", "ctl/Cargo.toml", "--target-dir", str(target_dir)],
            cwd=ROOT, check=True,
        )
        cls.control = target_dir / "debug/taildroid-ctl"

    def setUp(self) -> None:
        super().setUp()
        self.mod = self.root / 'module "quoted"\\path'
        self.data = self.root / "data"
        self.bin = self.mod / "bin"
        self.run_dir = self.data / "run"
        self.proc = self.root / "proc"
        self.storage = self.root / "storage"
        self.bin.mkdir(parents=True)
        self.run_dir.mkdir(parents=True)
        self.storage.mkdir(parents=True)
        self.prop = self.mod / "module.prop"
        self.prop.write_bytes(packaging.render_module_prop(TEMPLATE, "1.2.3", 42))
        self.env = {
            "PATH": os.environ.get("PATH", os.defpath),
            "TAILDROID_MODDIR": str(self.mod), "TAILDROID_DATA_DIR": str(self.data),
            "TAILDROID_PROC_DIR": str(self.proc),
            "TAILDROID_STORAGE_ROOT": str(self.storage),
            "TAILDROID_IP_BIN": str(self.bin / "ip"), "TAILDROID_SKIP_DUMPSYS": "1",
        }

    def ctl(self, *args: str, ok: bool = True) -> subprocess.CompletedProcess[str]:
        result = subprocess.run(
            [self.control, *args],
            env=self.env, capture_output=True, text=True, timeout=10,
        )
        if ok:
            self.assertEqual(result.returncode, 0, result.stderr)
        else:
            self.assertNotEqual(result.returncode, 0)
        return result

    def stub(self, name: str, body: str) -> None:
        exe = self.bin / name
        fd, temp = tempfile.mkstemp(prefix=f".{name}.", dir=self.bin)
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as handle:
                handle.write("#!/bin/sh\n" + body)
            os.chmod(temp, 0o755)
            os.replace(temp, exe)
        except BaseException:
            if os.path.exists(temp):
                os.unlink(temp)
            raise

    def test_config_defaults_and_valid_updates(self) -> None:
        self.assertEqual(dict(line.split("=", 1) for line in self.ctl("config", "get").stdout.splitlines()), DEFAULTS)
        self.assertFalse((self.data / "runtime.conf").exists())
        for key, value in {
            "AUTO_START": "false", "TUN_MODE": "userspace", "TUN_NAME": "ab_AB-123",
            "PORT": "65535",
            "PROXY_LISTEN": "127.0.0.1:1055", "DNS_LISTEN": "[::1]:1053",
            "TAILDROP_AUTO_RECEIVE": "false",
            "VERBOSE": "2", "EXTRA_DAEMON_FLAGS": "--no-logs-no-support --debug=127.0.0.1:4000",
            "WAKE_MODE": "off",
            "APP_SPLIT_MODE": "include", "APP_SPLIT_PACKAGES": "Com_.0_a,org.example.foo",
        }.items():
            self.ctl("config", "set", key, value)
            self.assertEqual(self.ctl("config", "get", key).stdout, value + "\n")
        self.ctl("config", "set", "PORT", "00000")
        self.assertEqual(self.ctl("config", "get", "PORT").stdout, "0\n")
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "a." + "x" * 8190)
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "")
        self.assertEqual((self.data / "runtime.conf").stat().st_mode & 0o777, 0o600)

    def test_config_rejects_invalid_keys_and_injection(self) -> None:
        self.ctl("config", "set", "PORT", "4096")
        config = self.data / "runtime.conf"
        before = config.read_bytes()
        payload_file = self.root / "injected"
        for key, value in (
            ("UNKNOWN", "x"), ("AUTO_START", "yes"), ("TAILDROP_AUTO_RECEIVE", "yes"), ("TUN_MODE", "auto"),
            ("TUN_NAME", "z" * 16), ("TUN_NAME", "bad/name"), ("PORT", "65536"), ("PORT", "-1"),
            ("TAILDROP_DIR", "relative"), ("TAILDROP_DIR", "/a\nPORT=99"),
            ("TAILDROP_DIR", "/data/local/Download"), ("TAILDROP_DIR", "/storage/emulated/10/Download"),
            ("TAILDROP_DIR", "/sdcard/"), ("TAILDROP_DIR", "/storage/emulated/0/"),
            ("TAILDROP_DIR", "/sdcard/../data"), ("TAILDROP_DIR", "/storage/emulated/0/Download/.."),
            ("TAILDROP_DIR", "/sdcard/./"), ("TAILDROP_DIR", "/storage/emulated/0//"),
            ("TAILDROP_DIR", f"/a; touch {payload_file}"), ("VERBOSE", "3"), ("WAKE_MODE", "on"),
            ("APP_SPLIT_MODE", "all"), ("APP_SPLIT_PACKAGES", "com"),
            ("APP_SPLIT_PACKAGES", "com.example,"), ("APP_SPLIT_PACKAGES", "com..example"),
            ("APP_SPLIT_PACKAGES", "com.example, test.app"), ("APP_SPLIT_PACKAGES", "a.例"),
            ("APP_SPLIT_PACKAGES", "a." + "x" * 8191),
            ("EXTRA_DAEMON_FLAGS", f"$(touch {payload_file})"), ("EXTRA_DAEMON_FLAGS", "`id`"),
            ("EXTRA_DAEMON_FLAGS", "--x|id"), ("EXTRA_DAEMON_FLAGS", "--x & id"),
            ("EXTRA_DAEMON_FLAGS", "--x > /tmp/y"), ("EXTRA_DAEMON_FLAGS", "--socket=/tmp/x"),
        ):
            with self.subTest(key=key, value=value):
                self.ctl("config", "set", key, value, ok=False)
                self.assertEqual(config.read_bytes(), before)
        self.ctl("config", "get", "UNKNOWN", ok=False)
        config.write_text(f'PORT=12\nEXTRA_DAEMON_FLAGS="$(touch {payload_file})"\n', encoding="utf-8")
        self.ctl("config", "get", ok=False)
        self.assertFalse(payload_file.exists())

    def test_status_json_exact_schema_and_socket(self) -> None:
        self.stub("tailscaled", r"""printf '1.2.3 "nightly"\\dev\tbuild\nother metadata\n'""")
        status = json.loads(self.ctl("status", "--json").stdout)
        tun = Path("/dev/net/tun")
        self.assertEqual(status, {
            "moduleVersion": "1.2.3", "moduleVersionCode": 42, "daemonRunning": False, "daemonPid": None,
            "daemonWanted": "stopped", "socketReady": False, "tailscaleVersion": '1.2.3 "nightly"\\dev\tbuild',
            "taildropAutoReceiveRunning": False, "wakeMode": "off", "config": DEFAULTS,
            "splitTunnelActive": False,
            "capabilities": {
                "kernelTun": tun.exists() and stat.S_ISCHR(tun.stat().st_mode),
                "uidSplitTunnel": False, "liveHotReload": False, "ipv6Global": False,
            },
        })
        cache = self.run_dir / "capabilities.cache"
        self.assertEqual(cache.read_text().splitlines(), ["host", "false"])
        with socket.socket(socket.AF_UNIX) as sock:
            sock.bind(str(self.run_dir / "tailscaled.sock"))
            self.assertTrue(json.loads(self.ctl("status", "--json").stdout)["socketReady"])

    def test_capabilities_cache_is_per_boot_but_ipv6_is_live(self) -> None:
        boot = self.proc / "sys/kernel/random/boot_id"
        boot.parent.mkdir(parents=True)
        boot.write_text("boot-1\n")
        inet6 = self.proc / "net/if_inet6"
        inet6.parent.mkdir()
        inet6.write_text("20010000000000000000000000000001 01 40 00 80 tailscale0\n")
        self.stub("ip", 'printf "%s\\n" "$*" >>"$0.calls"\n'
                        '[ "$*" = "-4 rule show uidrange 0-0" ] || [ "$*" = "-6 rule show uidrange 0-0" ]\n')
        calls = (self.bin / "ip").with_suffix(".calls")
        probes = ["-4 rule show uidrange 0-0", "-6 rule show uidrange 0-0"]

        def capabilities() -> dict:
            return json.loads(self.ctl("status", "--json").stdout)["capabilities"]

        first = capabilities()
        self.assertTrue(first["uidSplitTunnel"])
        self.assertFalse(first["ipv6Global"])
        self.assertNotIn("kernelWireGuard", first)
        self.assertNotIn("socketKeepaliveOffload", first)

        self.stub("ip", 'printf "%s\\n" "$*" >>"$0.calls"\n[ "$1" = "-4" ]\n')
        inet6.write_text("20010000000000000000000000000001 01 40 00 80 wlan0\n")
        self.assertEqual(capabilities(), {**first, "ipv6Global": True})
        self.assertEqual(calls.read_text().splitlines(), probes)

        boot.write_text("boot-2\n")
        self.assertEqual(capabilities(), {
            **first, "uidSplitTunnel": False, "ipv6Global": True,
        })
        self.assertEqual(calls.read_text().splitlines(), probes * 2)

    def test_doctor_json_escapes_details(self) -> None:
        checks = json.loads(self.ctl("doctor", "--json").stdout)["checks"]
        self.assertEqual([check["id"] for check in checks],
                         ["root", "module", "binary", "iptables", "socket"])
        self.assertEqual(checks[1]["detail"], str(self.mod))
        self.assertEqual(checks[2]["status"], "fail")
        for check in checks:
            self.assertEqual(set(check), {"id", "title", "status", "detail"})
            self.assertIn(check["status"], {"pass", "warn", "fail"})

    def test_doctor_does_not_probe_device_capabilities(self) -> None:
        self.stub("ip", 'printf "%s\\n" "$*" >>"$0.calls"\n')
        self.ctl("doctor", "--json")
        self.assertFalse((self.bin / "ip.calls").exists())
        self.assertFalse((self.run_dir / "capabilities.cache").exists())

    def test_stop_ignores_non_daemon_pid_and_updates_description(self) -> None:
        pid_file = self.run_dir / "tailscaled.pid"
        with subprocess.Popen(["sleep", "20"]) as unrelated:
            try:
                process = self.proc / str(unrelated.pid)
                process.mkdir(parents=True)
                (process / "comm").write_text("sleep\n")
                pid_file.write_text(f"{unrelated.pid}\n", encoding="ascii")
                self.prop.write_text(self.prop.read_text().replace(
                    "description=", "description=[Running] [Active | 100.64.0.1] [Starting] [Needs Login] ",
                ))
                self.ctl("stop")
                self.ctl("stop")
                self.assertIsNone(unrelated.poll())
            finally:
                unrelated.terminate()
        self.assertFalse(pid_file.exists())
        self.assertIn("description=[Stopped] Tailscale root module", self.prop.read_text())
        self.assertEqual(self.prop.stat().st_mode & 0o777, 0o644)
        self.assertEqual((self.run_dir / "daemon.wanted").read_text(), "stopped\n")

    def test_daemon_pid_requires_an_exact_socket_argument(self) -> None:
        pid = 12345
        process = self.proc / str(pid)
        process.mkdir(parents=True)
        (self.run_dir / "tailscaled.pid").write_text(f"{pid}\n")
        (process / "comm").write_text("tailscaled\n")
        (process / "stat").write_text(f"{pid} (tailscaled) S 1\n")
        socket_arg = f"--socket={self.run_dir / 'tailscaled.sock'}"
        for candidate, expected in (
            (socket_arg, pid), (socket_arg + ".other", None),
            ("--other=prefix" + socket_arg, None), ("--socket=/another/tailscaled.sock", None),
        ):
            with self.subTest(candidate=candidate):
                (process / "cmdline").write_bytes(f"tailscaled\0{candidate}\0".encode())
                self.assertEqual(json.loads(self.ctl("status", "--json").stdout)["daemonPid"], expected)

    def test_stop_cleans_stale_daemon_state_using_configured_tun(self) -> None:
        pid_file = self.run_dir / "tailscaled.pid"
        cleanup = self.root / "cleanup"
        self.env["CLEANUP"] = str(cleanup)
        self.stub("tailscaled", 'printf "%s\\n" "$@" >>"$CLEANUP"\nexit 1\n')
        self.ctl("config", "set", "TUN_NAME", "tailtest")
        for mode, tun in (("kernel", "tailtest"), ("userspace", "userspace-networking")):
            with self.subTest(mode=mode):
                self.ctl("config", "set", "TUN_MODE", mode)
                cleanup.write_text("")
                pid_file.write_text("invalid\n")
                self.ctl("stop")
                self.ctl("stop")
                self.assertFalse(pid_file.exists())
                self.assertEqual(cleanup.read_text().splitlines(), [
                    "--cleanup", f"--state={self.data}/state/tailscaled.state", f"--tun={tun}",
                ])

    def test_disabled_start_and_failed_start_intent(self) -> None:
        disable = self.mod / "disable"
        disable.touch()
        self.ctl("start", ok=False)
        self.assertFalse((self.run_dir / "daemon.wanted").exists())
        disable.unlink()
        self.ctl("start", ok=False)
        self.assertEqual(json.loads(self.ctl("status", "--json").stdout)["daemonWanted"], "running")

    def test_start_fails_when_daemon_exits_before_creating_socket(self) -> None:
        pidfile = self.run_dir / "tailscaled.pid"
        log = self.run_dir / "tailscaled.log"
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false")
        self.stub("tailscaled", r'''
            process="$TAILDROID_PROC_DIR/$$"
            run="$TAILDROID_DATA_DIR/run"
            mkdir -p "$process" || exit 1
            printf 'tailscaled\n' > "$process/comm"
            printf '%s (tailscaled) S 1\n' "$$" > "$process/stat"
            printf '%s\0' "$@" > "$process/.cmdline"
            mv "$process/.cmdline" "$process/cmdline" || exit 1
            attempts=0
            until [ -f "$run/tailscaled.pid" ]; do
                attempts=$((attempts + 1))
                [ "$attempts" -lt 60 ] || exit 1
                sleep 0.05
            done
            sleep 0.1
            echo "exiting after PID registration"
            exit 1
        ''')

        result = self.ctl("start", ok=False)
        self.assertIn(f"tailscaled failed to start; see {log}", result.stderr)
        self.assertIn("exiting after PID registration", log.read_text())
        self.assertFalse(pidfile.exists())
        self.assertFalse((self.run_dir / "tailscaled.sock").exists())
        self.assertIn("description=[Stopped] Tailscale root module", self.prop.read_text())

    def test_logs_bounds(self) -> None:
        (self.run_dir / "tailscaled.log").write_text("".join(f"{i}\n" for i in range(250)), encoding="ascii")
        self.assertEqual(self.ctl("logs", "daemon", "--lines", "2").stdout, "248\n249\n")
        self.assertEqual(len(self.ctl("logs", "daemon").stdout.splitlines()), 200)
        self.assertEqual(self.ctl("logs", "service").stdout, "")
        self.ctl("logs", "daemon", "--lines", "2001", ok=False)

    def fake_daemon(self, localapi: str) -> tuple[Path, Path]:
        lifecycle = self.root / "lifecycle"
        requests = self.root / "requests"
        self.env.update(LIFECYCLE=str(lifecycle), LOCALAPI=localapi, REQUESTS=str(requests))
        helper = self.root / "fake-tailscaled.py"
        helper.write_text(r"""
import json, os, shutil, signal, socket, sys
from pathlib import Path

pid = os.getpid()
process = Path(os.environ["TAILDROID_PROC_DIR"]) / str(pid)
socket_path = next(arg.split("=", 1)[1] for arg in sys.argv if arg.startswith("--socket="))
sock = socket.socket(socket.AF_UNIX)
sock.bind(socket_path)
sock.listen()

def record(action):
    with open(os.environ["LIFECYCLE"], "a") as log:
        log.write(f"{action} {pid}\n")

def stop(*_):
    sock.close()
    record("stop")
    shutil.rmtree(process)
    sys.exit(0)

signal.signal(signal.SIGTERM, stop)
process.mkdir(parents=True)
(process / "comm").write_text("tailscaled\n")
(process / "stat").write_text(f"{pid} (tailscaled) S 1\n")
(process / "environ").write_bytes(b"".join(os.fsencode(f"{k}={v}") + b"\0" for k, v in os.environ.items()))
record("start")
cmdline = process / ".cmdline"
cmdline.write_bytes(b"".join(os.fsencode(arg) + b"\0" for arg in sys.argv[1:]))
cmdline.rename(process / "cmdline")
root = os.environ.get("TAILDROID_TAILDROP_DIR", "")
while True:
    conn, _ = sock.accept()
    with conn, conn.makefile("rb") as request:
        method, path, version = request.readline().decode().split()
        assert version == "HTTP/1.1"
        headers = {}
        while (line := request.readline()) != b"\r\n":
            key, value = line.decode().split(":", 1)
            headers[key.lower()] = value.strip()
        assert headers["host"] == "local-tailscaled.sock"
        assert headers["connection"] == "close"
        assert not {"origin", "referer"}.intersection(headers)
        body = request.read(int(headers.get("content-length", 0)))
        with open(os.environ["REQUESTS"], "a") as log:
            print(method, path, body.decode(), file=log)
        if os.environ["LOCALAPI"] == "legacy":
            response, status = {}, "404 Not Found"
        elif method == "GET":
            assert path == "/localapi/v0/taildroid/runtime"
            response, status = {
                "extensionVersion": 1, "directFileRoot": root, "directFileModeActive": bool(root),
            }, "200 OK"
            if "TAILDROID_DNS_LISTEN" in os.environ:
                response["dnsListen"] = os.environ["TAILDROID_DNS_LISTEN"]
        else:
            assert method == "POST" and path == "/localapi/v0/taildroid/taildrop"
            assert headers["content-type"] == "application/json"
            if os.environ["LOCALAPI"] == "reject":
                response, status = {"error": "Taildrop unavailable"}, "503 Service Unavailable"
            else:
                root = json.loads(body)["directFileRoot"]
                response, status = {}, "200 OK"
        payload = json.dumps(response).encode()
        conn.sendall(f"HTTP/1.1 {status}\r\nContent-Length: {len(payload)}\r\n\r\n".encode() + payload)
""", encoding="utf-8")
        self.stub("tailscaled", f'''
            case "$1" in --version) echo 1.104.7; exit ;; --cleanup) exit ;; esac
            exec {shlex.quote(sys.executable)} {shlex.quote(str(helper))} "$0" "$@"
        ''')
        def cleanup() -> None:
            for process in self.proc.glob("*/cmdline"):
                try:
                    os.kill(int(process.parent.name), signal.SIGTERM)
                except ProcessLookupError:
                    pass

        self.addCleanup(cleanup)
        return lifecycle, requests

    def test_start_applies_loopback_listeners_only_on_launch(self) -> None:
        lifecycle, _ = self.fake_daemon("live")
        self.env["TAILDROID_DNS_LISTEN"] = "127.0.0.1:9999"
        pidfile = self.run_dir / "tailscaled.pid"

        def launch_settings(pid: int) -> tuple[list[bytes], list[bytes]]:
            process = self.proc / str(pid)
            args = (process / "cmdline").read_bytes().split(b"\0")
            env = (process / "environ").read_bytes().split(b"\0")
            return (
                [arg for arg in args if arg.startswith((b"--socks5-server=", b"--outbound-http-proxy-listen="))],
                [entry for entry in env if entry.startswith(b"TAILDROID_DNS_LISTEN=")],
            )

        self.ctl("start")
        pid = int(pidfile.read_text())
        self.assertEqual(launch_settings(pid), ([], []))

        pending = {
            "TUN_MODE": "userspace", "PROXY_LISTEN": "127.0.0.1:1055", "DNS_LISTEN": "127.0.0.1:1053",
        }
        for key, value in pending.items():
            self.ctl("config", "set", key, value)
        status = json.loads(self.ctl("status", "--json").stdout)
        self.assertEqual(status["config"], {**DEFAULTS, **pending})
        self.assertEqual(status["daemonPid"], pid)
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}"])
        self.assertEqual(launch_settings(pid), ([], []))

        self.ctl("stop")
        self.ctl("start")
        new_pid = int(pidfile.read_text())
        self.assertEqual(launch_settings(new_pid), ([
            b"--socks5-server=127.0.0.1:1055",
            b"--outbound-http-proxy-listen=127.0.0.1:1055",
        ], [b"TAILDROID_DNS_LISTEN=127.0.0.1:1053"]))
        self.assertTrue(json.loads(self.ctl("status", "--json").stdout)["capabilities"]["liveHotReload"])
        self.ctl("stop")

    @unittest.skipUnless(sys.platform == "linux", "supervise requires Linux inotify")
    def test_supervise_starts_when_boot_completes_after_logcat_eof(self) -> None:
        lifecycle, _ = self.fake_daemon("live")
        boot_completed = self.root / "boot-completed"
        boot_checks = self.root / "boot-checks"
        logcat_started = self.root / "logcat-started"
        boot_checks.touch()
        self.env.update(
            PATH=str(self.bin), TAILDROID_BOOT_TIMEOUT_SECS="180",
            BOOT_COMPLETED=str(boot_completed), BOOT_CHECKS=str(boot_checks), LOGCAT_STARTED=str(logcat_started),
        )
        self.stub("getprop", """
            [ "$1" = sys.boot_completed ] || exit 1
            if [ -e "$BOOT_COMPLETED" ]; then echo 1; else echo 0; fi
            printf '.\\n' >> "$BOOT_CHECKS"
        """)
        self.stub("logcat", ': > "$LOGCAT_STARTED"\nexit 0\n')

        pidfile = self.run_dir / "tailscaled.pid"
        with subprocess.Popen([self.control, "supervise"], env=self.env) as supervisor:
            def wait_for(check, failure: str) -> None:
                deadline = time.monotonic() + 10
                while not check():
                    self.assertIsNone(supervisor.poll(), failure)
                    if time.monotonic() >= deadline:
                        self.fail(failure)
                    time.sleep(0.02)

            try:
                # The third property check follows the poll that observes logcat's EOF.
                wait_for(lambda: len(boot_checks.read_text().splitlines()) >= 3, "logcat EOF was not observed")
                self.assertTrue(logcat_started.exists())
                self.assertFalse(pidfile.exists())
                boot_completed.touch()
                wait_for(pidfile.exists, "tailscaled did not start within 10 seconds of boot completion")
                pid = int(pidfile.read_text())
                self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}"])
                self.ctl("stop")
            finally:
                if supervisor.poll() is None:
                    supervisor.terminate()
                    try:
                        supervisor.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        supervisor.kill()
                        raise
            self.assertEqual(supervisor.returncode, 0)

    def test_direct_file_mode_restarts_daemon_on_legacy_toggle(self) -> None:
        lifecycle, _ = self.fake_daemon("legacy")
        cli_calls = self.root / "cli-calls"
        self.env["CLI_CALLS"] = str(cli_calls)
        self.stub("tailscale", 'printf "%s\\n" "$*" >>"$CLI_CALLS"\nexit 1\n')

        def daemon_pid(*, receiving: bool) -> int:
            status = json.loads(self.ctl("status", "--json").stdout)
            self.assertTrue(status["daemonRunning"])
            self.assertTrue(status["socketReady"])
            self.assertIs(status["taildropAutoReceiveRunning"], receiving)
            self.assertFalse(status["capabilities"]["liveHotReload"])
            pid = status["daemonPid"]
            entries = (self.proc / str(pid) / "environ").read_bytes().split(b"\0")
            self.assertEqual(
                [entry for entry in entries if entry.startswith(b"TAILDROID_TAILDROP_DIR=")],
                [b"TAILDROID_TAILDROP_DIR=/sdcard/Download/Taildrop"] if receiving else [],
            )
            return pid

        self.ctl("start")
        first = daemon_pid(receiving=True)
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false")
        second = daemon_pid(receiving=False)
        self.assertNotEqual(second, first)
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "true")
        third = daemon_pid(receiving=True)
        self.assertNotEqual(third, second)
        self.ctl("stop")
        status = json.loads(self.ctl("status", "--json").stdout)
        self.assertFalse(status["daemonRunning"])
        self.assertFalse(status["socketReady"])
        self.assertFalse(status["taildropAutoReceiveRunning"])
        self.assertEqual(lifecycle.read_text().splitlines(), [
            f"{event} {pid}" for pid in (first, second, third) for event in ("start", "stop")
        ])
        self.assertEqual(list(self.proc.iterdir()), [])
        self.assertFalse(cli_calls.exists())

    def test_live_taildrop_uses_single_runtime_request_and_keeps_pid(self) -> None:
        lifecycle, requests = self.fake_daemon("live")
        self.ctl("start")
        first = json.loads(self.ctl("status", "--json").stdout)
        self.assertTrue(first["taildropAutoReceiveRunning"])
        self.assertTrue(first["capabilities"]["liveHotReload"])
        pid = first["daemonPid"]
        environ = (self.proc / str(pid) / "environ").read_bytes()
        for enabled in (False, True):
            self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", str(enabled).lower())
            status = json.loads(self.ctl("status", "--json").stdout)
            self.assertEqual(status["daemonPid"], pid)
            self.assertIs(status["taildropAutoReceiveRunning"], enabled)
            self.assertTrue(status["capabilities"]["liveHotReload"])
            self.assertEqual((self.proc / str(pid) / "environ").read_bytes(), environ)
        self.ctl("stop")
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}", f"stop {pid}"])
        self.assertEqual(requests.read_text().splitlines(), [
            "GET /localapi/v0/taildroid/runtime ",
            "GET /localapi/v0/taildroid/runtime ",
            'POST /localapi/v0/taildroid/taildrop {"directFileRoot":""}',
            "GET /localapi/v0/taildroid/runtime ",
            'POST /localapi/v0/taildroid/taildrop {"directFileRoot":"/sdcard/Download/Taildrop"}',
            "GET /localapi/v0/taildroid/runtime ",
        ])

    def test_live_taildrop_rejection_does_not_restart_daemon(self) -> None:
        lifecycle, _ = self.fake_daemon("reject")
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "true")
        config = self.data / "runtime.conf"
        before = config.read_bytes()
        self.ctl("start")
        first = json.loads(self.ctl("status", "--json").stdout)
        result = self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false", ok=False)
        self.assertIn("Taildrop unavailable", result.stderr)
        after = json.loads(self.ctl("status", "--json").stdout)
        pid = first["daemonPid"]
        self.assertEqual(after["daemonPid"], pid)
        self.assertTrue(after["taildropAutoReceiveRunning"])
        self.assertEqual(config.read_bytes(), before)
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}"])
        self.ctl("stop")

    def test_taildrop_connect_failure_rolls_back_without_restarting_daemon(self) -> None:
        lifecycle, _ = self.fake_daemon("live")
        self.ctl("start")
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false")
        pid_file = self.run_dir / "tailscaled.pid"
        pid = int(pid_file.read_text())
        self.assertIn(b"TAILDROID_TAILDROP_DIR=", (self.proc / str(pid) / "environ").read_bytes())
        config = self.data / "runtime.conf"
        before = config.read_bytes()
        (self.run_dir / "tailscaled.sock").unlink()

        result = self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "true", ok=False)
        self.assertIn("Cannot reach LocalAPI:", result.stderr)
        self.assertEqual(config.read_bytes(), before)
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}"])
        status = json.loads(self.ctl("status", "--json").stdout)
        self.assertEqual(status["daemonPid"], pid)
        self.assertFalse(status["socketReady"])
        self.assertFalse(status["capabilities"]["liveHotReload"])
        self.assertFalse(status["taildropAutoReceiveRunning"])
        self.ctl("stop")

    def test_start_preserves_go_description_when_runtime_api_is_live(self) -> None:
        lifecycle, _ = self.fake_daemon("live")
        starting = self.prop.read_bytes().replace(b"description=", b"description=[Starting] ")
        self.prop.write_bytes(starting)
        self.ctl("start")
        self.assertEqual(self.prop.read_bytes(), starting)
        active = starting.replace(b"[Starting]", b"[Active | 100.64.0.1]")
        self.prop.write_bytes(active)
        self.ctl("start")
        self.assertEqual(self.prop.read_bytes(), active)
        pid = int((self.run_dir / "tailscaled.pid").read_text())
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}"])
        self.ctl("stop")
        self.assertIn(b"description=[Stopped] Tailscale root module", self.prop.read_bytes())

    def fake_ip(self) -> tuple[Path, Path]:
        packages = self.root / "packages.list"
        packages.write_text("com.first\t10001 extra\ncom.shared 10001\ncom.next 10002\n"
                            "com.other 10004\ncom.invalid 100000\ncom.first 1010001\n")
        self.env["TAILDROID_PACKAGES_LIST"] = str(packages)
        helper = self.root / "fake-ip.py"
        helper.write_text(r"""
import os, sys
from pathlib import Path

family, rule, *args = sys.argv[1:]
state = Path(__file__).with_suffix(f".{family}")
with state.with_suffix(".calls").open("a") as log:
    print(" ".join(sys.argv[1:]), file=log)
rules = state.read_text().splitlines() if state.exists() else []
assert rule == "rule"
if args == ["show", "uidrange", "0-0"]:
    sys.exit(0)
if args == ["list"]:
    print("12500: from all lookup 52")
    print("18500: from all lookup 52")
    print("22000: from all lookup rmnet0")
    if family == "-4":
        print("31000: from all lookup wlan0")
    for line in rules:
        if family == "-6" and line.startswith(os.getenv("UNRESOLVED_IPV6", "missing") + ":") and " goto " in line:
            line += " [unresolved]"
        print(line.replace("0x06000000/", "0x6000000/"))
    sys.exit(0)

action, pref, slot, selector, value, verb, target = args
assert pref == "pref"
assert (selector, verb) in {("uidrange", "goto"), ("fwmark", "lookup")}
line = f"{slot}: from all {selector} {value} {verb} {target}"
if action == "add":
    if family == "-6" and os.getenv("FAIL_IPV6") == slot:
        sys.exit("unsupported rule")
    rules.append(line)
elif action == "del":
    if family == "-4" and os.getenv("FAIL_DELETE_IPV4") == slot:
        sys.exit("RTNETLINK answers: Operation not permitted")
    if line not in rules:
        sys.exit("RTNETLINK answers: No such file or directory")
    rules.remove(line)
else:
    sys.exit("unknown action")
state.write_text("\n".join(rules))
""", encoding="utf-8")
        self.stub("ip", f'exec {shlex.quote(sys.executable)} {shlex.quote(str(helper))} "$@"\n')
        return helper, packages

    def ip_rules(self, family: str) -> list[str]:
        state = (self.root / "fake-ip.py").with_suffix(f".{family}")
        return state.read_text().splitlines() if state.exists() else []

    def assert_split_rules(self, slot: int, anchor: int, *spans: str, foreign: dict | None = None) -> None:
        for family in ("-4", "-6"):
            self.assertCountEqual(self.ip_rules(family), [
                *(foreign or {}).get(family, []),
                f"{anchor}: from all fwmark 0x06000000/0x1e000000 lookup local",
                *(f"{slot}: from all uidrange {span} goto {anchor}" for span in spans),
            ])

    def test_split_tunnel_syncs_both_families_without_restarts(self) -> None:
        lifecycle, _ = self.fake_daemon("legacy")
        helper, _ = self.fake_ip()
        calls = helper.with_suffix(".calls")
        marker = self.run_dir / "split-tunnel.active"
        recorded = self.run_dir / "split-tunnel.rules"

        def status() -> dict:
            return json.loads(self.ctl("status", "--json").stdout)

        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first,com.shared,com.next,com.invalid,com.missing")
        self.assertFalse(calls.exists())
        self.ctl("start")
        first = status()
        pid = first["daemonPid"]
        self.assertTrue(first["splitTunnelActive"])
        self.assertEqual(marker.read_text(), "1\n")
        self.assert_split_rules(18000, 18600, "10001-10002")
        self.assertEqual(recorded.read_text(), "slot=18000\nanchor=18600\nrange=10001-10002\n")
        self.assertEqual(recorded.stat().st_mode & 0o777, 0o600)
        before = calls.read_text()
        self.assertTrue(status()["splitTunnelActive"])
        self.assertEqual(calls.read_text(), before)

        self.ctl("config", "set", "APP_SPLIT_MODE", "include")
        self.assert_split_rules(18001, 18600, "0-10000", "10003-99999")
        switch = calls.read_text()[len(before):].splitlines()
        self.assertEqual(switch, [
            "-4 rule list", "-6 rule list",
            "-4 rule add pref 18001 uidrange 0-10000 goto 18600",
            "-4 rule add pref 18001 uidrange 10003-99999 goto 18600",
            "-6 rule add pref 18001 uidrange 0-10000 goto 18600",
            "-6 rule add pref 18001 uidrange 10003-99999 goto 18600",
            "-4 rule list", "-6 rule list",
            "-6 rule del pref 18000 uidrange 10001-10002 goto 18600",
            "-4 rule del pref 18000 uidrange 10001-10002 goto 18600",
        ])
        self.ctl("split-tunnel", "sync")
        self.assert_split_rules(18000, 18600, "0-10000", "10003-99999")
        self.assertEqual(status()["daemonPid"], pid)

        self.ctl("config", "set", "APP_SPLIT_MODE", "off")
        self.assertFalse(marker.exists())
        self.assertFalse(recorded.exists())
        self.assertEqual(self.ip_rules("-4") + self.ip_rules("-6"), [])
        self.ctl("config", "set", "APP_SPLIT_MODE", "include")
        self.assertTrue(marker.exists())
        self.ctl("stop")
        self.assertFalse(marker.exists())
        self.assertFalse(recorded.exists())
        self.assertEqual(self.ip_rules("-4") + self.ip_rules("-6"), [])
        marker.write_text("1\n")
        self.assertFalse(status()["splitTunnelActive"])
        self.assertEqual(lifecycle.read_text().splitlines(), [f"start {pid}", f"stop {pid}"])

    def test_split_tunnel_preserves_foreign_rules_on_start_switch_off_and_stop(self) -> None:
        self.fake_daemon("legacy")
        helper, _ = self.fake_ip()
        foreign = {
            "-4": ["18000: from all uidrange 11000-11000 lookup 123"],
            "-6": ["18600: from all fwmark 0x90000/0xff0000 lookup 124"],
        }
        for family, rules in foreign.items():
            helper.with_suffix(f".{family}").write_text("\n".join(rules))
        self.ctl("start")
        self.ctl("split-tunnel", "sync")
        self.ctl("stop")
        self.assertFalse(helper.with_suffix(".calls").exists())
        for family, rules in foreign.items():
            self.assertEqual(self.ip_rules(family), rules)

        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first")
        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("start")
        self.assert_split_rules(18001, 18601, "10001-10001", foreign=foreign)
        self.ctl("config", "set", "APP_SPLIT_MODE", "include")
        self.assert_split_rules(18002, 18601, "0-10000", "10002-99999", foreign=foreign)
        self.ctl("config", "set", "APP_SPLIT_MODE", "off")
        for family, rules in foreign.items():
            self.assertEqual(self.ip_rules(family), rules)
        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("stop")
        for family, rules in foreign.items():
            self.assertEqual(self.ip_rules(family), rules)

    def test_split_tunnel_failed_update_preserves_active_policy_and_config(self) -> None:
        self.fake_daemon("legacy")
        self.fake_ip()
        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first")
        self.ctl("start")
        self.assert_split_rules(18000, 18600, "10001-10001")
        tracked = [self.data / "runtime.conf", self.run_dir / "split-tunnel.rules",
                   self.run_dir / "split-tunnel.active"]
        before = [path.read_bytes() for path in tracked]
        self.assertEqual(before[-1], b"1\n")
        for key, value, changed_key, changed_value, error in (
            ("FAIL_IPV6", "18001", "APP_SPLIT_PACKAGES", "com.other", "unsupported rule"),
            ("UNRESOLVED_IPV6", "18001", "APP_SPLIT_PACKAGES", "com.other", "unresolved goto"),
            ("FAIL_DELETE_IPV4", "18000", "APP_SPLIT_PACKAGES", "com.other", "Operation not permitted"),
            ("FAIL_DELETE_IPV4", "18000", "APP_SPLIT_MODE", "off", "Operation not permitted"),
        ):
            with self.subTest(failure=key, changed_key=changed_key):
                self.env[key] = value
                try:
                    result = self.ctl("config", "set", changed_key, changed_value, ok=False)
                finally:
                    del self.env[key]
                self.assertIn(error, result.stderr)
                self.assertEqual([path.read_bytes() for path in tracked], before)
                self.assert_split_rules(18000, 18600, "10001-10001")
                self.assertTrue(json.loads(self.ctl("status", "--json").stdout)["splitTunnelActive"])
        self.ctl("stop")

    def test_split_tunnel_replaces_missing_anchor_and_preserves_foreign_rule_at_old_slot(self) -> None:
        self.fake_daemon("legacy")
        helper, _ = self.fake_ip()
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first")
        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("start")
        self.assert_split_rules(18000, 18600, "10001-10001")
        foreign = {"-6": ["18000: from all uidrange 10001-10001 goto 20000"]}
        helper.with_suffix(".-6").write_text("\n".join(foreign["-6"]))

        self.ctl("split-tunnel", "sync")
        self.assert_split_rules(18001, 18601, "10001-10001", foreign=foreign)
        self.ctl("stop")
        self.assertEqual(self.ip_rules("-4"), [])
        self.assertEqual(self.ip_rules("-6"), foreign["-6"])
        self.assertFalse((self.run_dir / "split-tunnel.rules").exists())

    def test_split_tunnel_unresolved_initial_install_removes_new_anchor(self) -> None:
        self.fake_daemon("legacy")
        self.fake_ip()
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first")
        self.ctl("start")
        self.env["UNRESOLVED_IPV6"] = "18000"
        result = self.ctl("config", "set", "APP_SPLIT_MODE", "exclude", ok=False)
        self.assertIn("unresolved goto", result.stderr)
        self.assertEqual(self.ctl("config", "get", "APP_SPLIT_MODE").stdout, "off\n")
        self.assertEqual(self.ip_rules("-4") + self.ip_rules("-6"), [])
        self.assertFalse((self.run_dir / "split-tunnel.rules").exists())
        self.assertFalse((self.run_dir / "split-tunnel.active").exists())
        self.ctl("stop")

    def test_split_tunnel_userspace_clears_owned_rules_and_never_installs(self) -> None:
        self.fake_daemon("legacy")
        helper, packages = self.fake_ip()
        self.ctl("config", "set", "APP_SPLIT_PACKAGES", "com.first")
        self.ctl("config", "set", "APP_SPLIT_MODE", "exclude")
        self.ctl("start")
        self.assert_split_rules(18000, 18600, "10001-10001")
        self.ctl("config", "set", "TUN_MODE", "userspace")
        packages.unlink()
        self.assertFalse(json.loads(self.ctl("status", "--json").stdout)["splitTunnelActive"])
        self.ctl("split-tunnel", "sync")
        self.assertEqual(self.ip_rules("-4") + self.ip_rules("-6"), [])
        self.assertFalse((self.run_dir / "split-tunnel.rules").exists())
        self.assertFalse((self.run_dir / "split-tunnel.active").exists())

        self.ctl("stop")
        calls = helper.with_suffix(".calls")
        before = calls.read_bytes()
        self.ctl("start")
        self.ctl("config", "set", "APP_SPLIT_MODE", "include")
        self.assertFalse(json.loads(self.ctl("status", "--json").stdout)["splitTunnelActive"])
        self.assertEqual(calls.read_bytes(), before)
        self.assertFalse((self.run_dir / "split-tunnel.active").exists())
        self.ctl("stop")


class ServiceTests(TempTest):
    def test_execs_supervisor_from_full_path_and_bare_name(self) -> None:
        module = (self.root / "module with spaces").resolve()
        control = module / "bin/taildroid-ctl"
        control.parent.mkdir(parents=True)
        control.write_text(
            '#!/bin/sh\nprintf "%s\\n" "$$" "$0" "$TAILDROID_MODDIR" "$PWD" "$@"\nexit 23\n',
            encoding="utf-8",
        )
        control.chmod(0o755)
        alias = self.root / "module link"
        alias.symlink_to(module, target_is_directory=True)
        service = alias / "service.sh"
        shutil.copy2(MODULE / "service.sh", service)
        for path, cwd in ((str(service), self.root), (service.name, alias)):
            with self.subTest(path=path):
                with subprocess.Popen(
                    ["sh", path], cwd=cwd, env={**os.environ, "TAILDROID_MODDIR": "stale"},
                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
                ) as child:
                    try:
                        stdout, stderr = child.communicate(timeout=10)
                    except subprocess.TimeoutExpired:
                        child.kill()
                        child.communicate()
                        raise
                    self.assertEqual(child.returncode, 23, stderr)
                    self.assertEqual(stdout.splitlines(), [
                        str(child.pid), str(control), str(module), str(module), "supervise",
                    ])


class CustomizeTests(TempTest):
    def setUp(self) -> None:
        super().setUp()
        self.mod = self.root / "module"
        (self.mod / "bin").mkdir(parents=True)
        ctl = self.mod / "bin/taildroid-ctl"
        ctl.write_text("#!/bin/sh\necho AUTO_START=true\n")
        ctl.chmod(0o755)
        self.archive = self.root / "fixture.apk"
        self.archive.touch()
        self.installer = self.root / "customize.sh"
        self.installer.write_text(
            (MODULE / "customize.sh").read_text().replace("/data/adb/taildroid", str(self.root / "data"))
            .replace("@PACKAGE_ABI@", "arm64-v8a"),
        )

    def run_installer(
        self, *, status: str = "0", output: str = "Success", installed: str = "", device: str = "arm64-v8a",
    ) -> subprocess.CompletedProcess[str]:
        wrapper = """
            ui_print() { printf '%s\\n' "$*"; }
            abort() { printf '%s\\n' "$*" >&2; exit 1; }
            getprop() { echo "$DEVICE_ABI"; }
            unzip() { :; }
            set_perm_recursive() { :; }
            set_perm() { :; }
            pidof() { [ -n "$INSTALLED_VERSION" ]; }
            dumpsys() {
                case "$1" in
                    package) printf '    versionCode=%s minSdk=31\\n' "$INSTALLED_VERSION" ;;
                    activity) printf '  topResumedActivity=ActivityRecord{1 u0 moe.kmou424.taildroid/.MainActivity}\\n' ;;
                esac
            }
            pm() { printf '%s\\n' "$PM_OUTPUT"; return "$PM_STATUS"; }
            . "$1"
        """
        return subprocess.run(
            ["sh", "-c", wrapper, "installer", str(self.installer)],
            env={
                **os.environ, "MODPATH": str(self.mod), "ZIPFILE": str(self.archive),
                "BOOTMODE": "true", "DEVICE_ABI": device, "PM_STATUS": status, "PM_OUTPUT": output, "INSTALLED_VERSION": installed,
            },
            capture_output=True, text=True, timeout=10,
        )

    def test_mismatched_primary_abi_stops_before_runtime_setup(self) -> None:
        for device in ("x86_64", "armeabi-v7a", ""):
            result = self.run_installer(device=device)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("requires arm64-v8a", result.stderr)
            self.assertFalse((self.root / "data").exists())

    def test_bootmode_aborts_on_package_manager_failure(self) -> None:
        for status, output, expected in (("0", "Success", 0), ("0", "Failure", 1), ("1", "Success", 1)):
            with self.subTest(status=status, output=output):
                result = self.run_installer(status=status, output=output)
                self.assertEqual(result.returncode, expected, result.stderr)
                if expected:
                    self.assertIn(f"! Companion app install failed: {output}", result.stderr)
                    self.assertNotIn("TailDroid installed", result.stdout)
                else:
                    self.assertIn("Companion app installed", result.stdout)

    def test_foreground_app_self_reinstall_uses_app_version_code_with_legacy_fallback(self) -> None:
        for prop, skips_reinstall in (
            (b"versionCode=1042\nappVersionCode= 42 \r\nappVersionCode=99\n", True),
            (b"versionCode= 42 \r\n", True),
            (b"versionCode=42\nappVersionCode=43\n", False),
            (b"versionCode=42\nappVersionCode=\n", False),
            (b"versionCode=1042\n", False),
        ):
            with self.subTest(prop=prop):
                (self.mod / "module.prop").write_bytes(prop)
                result = self.run_installer(installed="42")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual("at version 42; skipping self-reinstall" in result.stdout, skips_reinstall)
                self.assertEqual("Companion app installed" in result.stdout, not skips_reinstall)


class ShellSyntaxTests(unittest.TestCase):
    def test_all_module_shell_scripts(self) -> None:
        scripts = sorted(
            path for path in MODULE.rglob("*")
            if path.is_file() and (path.suffix == ".sh" or path.read_bytes().startswith(b"#!"))
        )
        self.assertEqual(len(scripts), 4)
        for path in scripts:
            with self.subTest(path=path.relative_to(ROOT)):
                subprocess.run(["sh", "-n", str(path)], check=True)


if __name__ == "__main__":
    unittest.main()
