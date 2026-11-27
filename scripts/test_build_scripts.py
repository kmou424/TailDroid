"""Host tests for the Root module control contract and Unified release package."""

from __future__ import annotations

import json
import os
import shlex
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch
from xml.etree import ElementTree

if __package__:
    from . import package_two_in_one as packaging, toolchain, verify_release as verifier
else:
    import package_two_in_one as packaging
    import toolchain
    import verify_release as verifier

ROOT = toolchain.repo_root()
MODULE = ROOT / "module"
TEMPLATE = (MODULE / "module.prop.in").read_text(encoding="utf-8")
DEFAULTS = {
    "AUTO_START": "true",
    "TUN_MODE": "kernel",
    "TUN_NAME": "tailscale0",
    "PORT": "41641",
    "TAILDROP_DIR": "/sdcard/Download/Taildrop",
    "TAILDROP_AUTO_RECEIVE": "true",
    "VERBOSE": "0",
    "EXTRA_DAEMON_FLAGS": "",
    "WAKE_MODE": "off",
}


class TempTest(unittest.TestCase):
    def setUp(self) -> None:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)


class ToolchainTests(TempTest):
    def test_artifact_paths(self) -> None:
        self.assertEqual(toolchain.tailscaled_output(self.root), self.root / "build/tailscale/tailscaled")
        self.assertEqual(toolchain.app_apk(self.root, "release"), self.root / "app/build/outputs/apk/release/app-release.apk")
        self.assertEqual(toolchain.two_in_one_apk(self.root, "release", "1.0.0"), self.root / "dist/TailDroid-1.0.0.apk")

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
            ("debug", "1.0.0", None, "TailDroid-1.0.0-debug.apk"),
            ("debug", "1.0.0-debug", "", "TailDroid-1.0.0-debug.apk"),
            ("release", "1.0.0", " --ci.42 ", "TailDroid-1.0.0-ci.42.apk"),
            ("debug", "1.0.0", "arm64", "TailDroid-1.0.0-debug-arm64.apk"),
        ):
            with self.subTest(profile=profile, version=version, suffix=suffix):
                self.assertEqual(toolchain.two_in_one_apk_name(profile, version, suffix), expected)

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
        out = self.root / "dist/TailDroid-1.0.0.apk"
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
        out = self.root / "dist/TailDroid-1.0.0.apk"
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

    def test_render_module_prop(self) -> None:
        self.assertEqual(packaging.render_module_prop(TEMPLATE, "1.2.3", 42).decode(), (
            "id=taildroid\nname=TailDroid\nversion=1.2.3\nversionCode=42\nauthor=kmou424\n"
            "description=Tailscale root module and Companion app for Android\n"
        ))
        with self.assertRaises(ValueError):
            packaging.render_module_prop(TEMPLATE, "1\nid=other", 42)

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
        payload = {"module.prop": b"module", "bin/taildroid-ctl": b"ctl"}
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
        (self.root / "module").symlink_to(MODULE, target_is_directory=True)
        (self.root / "THIRD_PARTY_NOTICES.md").write_bytes(b"notice")
        payload = packaging.payload_files(self.root, 1, "1.0.0")
        self.assertEqual(tuple(payload), packaging.PAYLOAD_ENTRIES)
        self.assertEqual(payload["bin/tailscaled"], b"arm64")
        self.assertEqual(payload["THIRD_PARTY_NOTICES.txt"], b"notice")
        self.assertEqual(payload["META-INF/com/google/android/updater-script"], b"#MAGISK\n")
        self.assertNotIn("bin/tailscale", payload)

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
        payload = dict.fromkeys(packaging.PAYLOAD_ENTRIES, b"data")
        payload.update({"module.prop": packaging.render_module_prop(TEMPLATE, "1.0.0", 1), "bin/tailscaled": elf_fixture()})
        output = toolchain.two_in_one_apk(self.root, "debug", "1.0.0")

        def copy_apk(command, **kwargs):
            if command[0] == "zipalign":
                shutil.copyfile(command[-2], command[-1])
            else:
                shutil.copyfile(command[-1], command[-2])
                toolchain.apk_idsig(command[-2]).touch()

        with (
            patch.object(packaging, "read_apk_version", return_value=(1, "1.0.0")),
            patch.object(packaging, "payload_files", return_value=payload),
            patch.object(packaging, "signing_credentials", return_value=(source, "", "", "")),
            patch.object(packaging, "verify_alignment_and_signature"),
            patch.object(verifier, "verify_locales") as verify_locales,
            patch.object(toolchain, "find_build_tool", side_effect=lambda root, name: name),
            patch.object(toolchain, "run_checked", side_effect=copy_apk),
        ):
            for contents in (b"valid", b"\xcf\xfa\xed\xfe"):
                with zipfile.ZipFile(source, "w") as archive:
                    archive.writestr("assets/fixture", contents)
                if contents == b"valid":
                    self.assertEqual(packaging.package_two_in_one(self.root, profile="debug", app_apk=source), output)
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


def elf_fixture(*, machine: int = 183, alignment: int = 16384, kind: int = 1, vaddr: int = 0) -> bytes:
    size = verifier.ELF64_HEADER.size + verifier.ELF64_PROGRAM_HEADER.size
    return verifier.ELF64_HEADER.pack(
        b"\x7fELF\x02\x01\x01".ljust(16, b"\0"), 3, machine, 1, 0, 64, 0, 0, 64, 56, 1, 0, 0, 0,
    ) + verifier.ELF64_PROGRAM_HEADER.pack(kind, 5, 0, vaddr, 0, size, size, alignment)


class VerifierTests(TempTest):
    def test_resource_catalogs_have_identical_keys_and_array_lengths(self) -> None:
        resources = ROOT / "app/src/main/res"

        def catalog(qualifier: str) -> dict[tuple[str, str], int]:
            entries = ElementTree.parse(resources / qualifier / "strings.xml").getroot()
            keys = {(entry.tag, entry.attrib["name"]): len(entry) for entry in entries}
            self.assertEqual(len(keys), len(entries), qualifier)
            return keys

        default = catalog("values")
        self.assertEqual(default, catalog("values-zh"))
        self.assertEqual(default["string-array", "refresh_texts"], 4)

    def test_verify_locales_requires_default_and_chinese_on_each_core_string(self) -> None:
        apk = self.write_apk()
        resource_dump = [
            f'  resource 0x7f12000{index} string/{name}\n    () "{name}"\n    (zh) "概览"\n'
            for index, name in enumerate(verifier.CORE_STRINGS)
        ]
        self.assertIn('string/overview\n    () "overview"\n    (zh) "概览"', resource_dump[0])
        with (
            patch.object(toolchain, "find_build_tool", return_value="aapt2"),
            patch.object(toolchain, "run_checked", return_value="".join(resource_dump)) as run,
        ):
            verifier.verify_locales(self.root, apk)
            run.assert_called_once_with(["aapt2", "dump", "resources", apk], capture=True)
            run.return_value = "".join(resource_dump).replace('() "overview"', '() @string/overview_default').replace(
                '(zh) "概览"', '(zh) @string/overview_zh',
            )
            verifier.verify_locales(self.root, apk)
            run.return_value = resource_dump[0].replace('    (zh) "概览"\n', "") + "".join(resource_dump[1:])
            with self.assertRaisesRegex(ValueError, "string/overview missing APK string configurations: zh"):
                verifier.verify_locales(self.root, apk)
            run.return_value = resource_dump[0].replace("()", "(en)") + "".join(resource_dump[1:])
            with self.assertRaisesRegex(ValueError, "string/overview missing APK string configurations: default"):
                verifier.verify_locales(self.root, apk)

    def write_apk(self, extra: dict[str, bytes] | None = None, missing: str | None = None) -> Path:
        apk = self.root / "TailDroid-1.0.0.apk"
        data = dict.fromkeys(packaging.PAYLOAD_ENTRIES, b"data")
        data.update({"module.prop": packaging.render_module_prop(TEMPLATE, "1.0.0", 1), "bin/tailscaled": elf_fixture()})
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

    def test_zip_audits_arm64_libraries(self) -> None:
        self.assertEqual(verifier.audit_zip(self.write_apk({"lib/arm64-v8a/libtest.so": elf_fixture()})), (1, "1.0.0"))
        for extra, error in (
            ({"lib/x86_64/libhost.so": elf_fixture(machine=62)}, "path or ABI"),
            ({"lib/arm64-v8a/libtest.so": elf_fixture(alignment=4096)}, "PT_LOAD alignment"),
            ({"bin/tailscaled": elf_fixture(machine=62)}, "AArch64 ELF64"),
            ({"bin/extra": b"junk"}, "unexpected Root module entry"),
            ({"assets/host": b"\xcf\xfa\xed\xfe"}, "unexpected binary payload"),
            ({"assets/../host": b"junk"}, "unsafe ZIP entry"),
        ):
            with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, error):
                verifier.audit_zip(self.write_apk(extra))

    def test_zip_distinguishes_universal_mach_o_from_java_classes(self) -> None:
        for header in (b"\xca\xfe\xba\xbe\x00\x00\x00\x2d", b"\xca\xfe\xba\xbe\xff\xff\x00\x41"):
            with self.subTest(header=header):
                self.assertEqual(verifier.audit_zip(self.write_apk({"assets/fixture": header})), (1, "1.0.0"))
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

    def test_sha256_and_version_consistency(self) -> None:
        apk = self.write_apk()
        sidecar = toolchain.apk_sha256(apk)
        sidecar.write_text(f"{toolchain.sha256_digest(apk)}  {apk.name}\n", encoding="ascii")
        with (
            patch.object(packaging, "read_apk_version", return_value=(1, "1.0.0")) as version,
            patch.object(packaging, "verify_alignment_and_signature") as tools,
            patch.object(verifier, "verify_locales") as locales,
            patch("builtins.print"),
        ):
            verifier.verify(self.root, apk)
            tools.assert_called_once_with(self.root, apk)
            locales.assert_called_once_with(self.root, apk)
            version.return_value = (2, "2.0.0")
            with self.assertRaisesRegex(ValueError, "differs from APK metadata"):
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
    def setUp(self) -> None:
        super().setUp()
        self.mod = self.root / 'module "quoted"\\path'
        self.data = self.root / "data"
        self.bin = self.mod / "bin"
        self.run_dir = self.data / "run"
        self.bin.mkdir(parents=True)
        self.run_dir.mkdir(parents=True)
        self.prop = self.mod / "module.prop"
        self.prop.write_bytes(packaging.render_module_prop(TEMPLATE, "1.2.3", 42))
        self.env = {**os.environ, "TAILDROID_MODDIR": str(self.mod), "TAILDROID_DATA_DIR": str(self.data)}
        self.control = MODULE / "bin/taildroid-ctl"

    def ctl(self, *args: str, ok: bool = True) -> subprocess.CompletedProcess[str]:
        result = subprocess.run(
            ["sh", str(self.control), *args],
            env=self.env, capture_output=True, text=True, timeout=10,
        )
        if ok:
            self.assertEqual(result.returncode, 0, result.stderr)
        else:
            self.assertNotEqual(result.returncode, 0)
        return result

    def stub(self, name: str, body: str) -> None:
        exe = self.bin / name
        exe.write_text("#!/bin/sh\n" + body, encoding="utf-8")
        exe.chmod(0o755)

    def test_config_defaults_and_valid_updates(self) -> None:
        self.env["PATH"] = f"{self.bin}{os.pathsep}{self.env['PATH']}"
        self.stub("mkdir", 'case "$2" in /sdcard/*) exit 0;; *) exec /bin/mkdir "$@";; esac\n')
        self.assertEqual(dict(line.split("=", 1) for line in self.ctl("config", "get").stdout.splitlines()), DEFAULTS)
        self.assertFalse((self.data / "runtime.conf").exists())
        for key, value in {
            "AUTO_START": "false", "TUN_MODE": "userspace", "TUN_NAME": "ab_AB-123",
            "PORT": "65535", "TAILDROP_DIR": "/sdcard/Download/My Files",
            "TAILDROP_AUTO_RECEIVE": "false",
            "VERBOSE": "2", "EXTRA_DAEMON_FLAGS": "--no-logs-no-support --debug=127.0.0.1:4000",
            "WAKE_MODE": "off",
        }.items():
            self.ctl("config", "set", key, value)
            self.assertEqual(self.ctl("config", "get", key).stdout, value + "\n")
        self.ctl("config", "set", "PORT", "00000")
        self.assertEqual(self.ctl("config", "get", "PORT").stdout, "0\n")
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
        self.assertEqual(status, {
            "moduleVersion": "1.2.3", "moduleVersionCode": 42, "daemonRunning": False, "daemonPid": None,
            "daemonWanted": "stopped", "socketReady": False, "tailscaleVersion": '1.2.3 "nightly"\\dev\tbuild',
            "taildropAutoReceiveRunning": False, "wakeMode": "off", "config": DEFAULTS,
        })
        with socket.socket(socket.AF_UNIX) as sock:
            sock.bind(str(self.run_dir / "tailscaled.sock"))
            self.assertTrue(json.loads(self.ctl("status", "--json").stdout)["socketReady"])

    def test_doctor_json_escapes_details(self) -> None:
        checks = json.loads(self.ctl("doctor", "--json").stdout)["checks"]
        self.assertEqual([check["id"] for check in checks],
                         ["root", "module", "binary", "tun", "iptables", "socket", "wireguard"])
        self.assertEqual(checks[1]["detail"], str(self.mod))
        self.assertEqual(checks[2]["status"], "fail")
        for check in checks:
            self.assertEqual(set(check), {"id", "title", "status", "detail"})
            self.assertIn(check["status"], {"pass", "warn", "fail"})

    def test_stop_ignores_non_daemon_pid_and_updates_description(self) -> None:
        pid_file = self.run_dir / "tailscaled.pid"
        with subprocess.Popen(["sleep", "20"]) as unrelated:
            try:
                pid_file.write_text(f"{unrelated.pid}\n", encoding="ascii")
                self.prop.write_text(self.prop.read_text().replace("description=", "description=[Running] "))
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
        proc = self.root / "proc"
        self.control = self.root / "taildroid-ctl"
        self.control.write_text((MODULE / "bin/taildroid-ctl").read_text().replace('"/proc/', f'"{proc}/'))
        pid = 12345
        process = proc / str(pid)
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

    def test_logs_bounds(self) -> None:
        (self.run_dir / "tailscaled.log").write_text("".join(f"{i}\n" for i in range(250)), encoding="ascii")
        self.assertEqual(self.ctl("logs", "daemon", "--lines", "2").stdout, "248\n249\n")
        self.assertEqual(len(self.ctl("logs", "daemon").stdout.splitlines()), 200)
        self.assertEqual(self.ctl("logs", "service").stdout, "")
        self.ctl("logs", "daemon", "--lines", "2001", ok=False)

    def test_taildrop_receives_once_with_explicit_socket(self) -> None:
        self.stub("tailscale", "printf '%s\\n' \"$@\"\n")
        destination = "/storage/emulated/0/download folder"
        created = self.root / "created"
        self.env["CREATED"] = str(created)
        self.env["PATH"] = f"{self.bin}{os.pathsep}{self.env['PATH']}"
        self.stub("mkdir", 'case "$2" in /storage/emulated/0/*) printf "%s\\n" "$2" >"$CREATED";; *) exec /bin/mkdir "$@";; esac\n')
        self.ctl("config", "set", "TAILDROP_DIR", destination)
        self.assertEqual(self.ctl("taildrop", "receive", "--once").stdout.splitlines(), [
            f"--socket={self.run_dir / 'tailscaled.sock'}", "file", "get", "--conflict=rename", destination,
        ])
        self.assertEqual(created.read_text(), destination + "\n")

    def setup_receiver_processes(self) -> None:
        self.proc = self.root / "proc"
        self.lifecycle = self.root / "lifecycle"
        self.storage = self.root / "sdcard"
        self.receiver_pidfile = self.run_dir / "taildrop-receiver.pid"
        self.control = self.root / "taildroid-ctl"
        self.control.write_text((MODULE / "bin/taildroid-ctl").read_text().replace("/proc/", f"{self.proc}/"))
        self.env.update(PROC=str(self.proc), LIFECYCLE=str(self.lifecycle), STORAGE=str(self.storage), RUNDIR=str(self.run_dir))
        self.env["PATH"] = f"{self.bin}{os.pathsep}{self.env['PATH']}"
        self.stub("mkdir", '''
            case "$2" in
                /sdcard/*) exec /bin/mkdir -p "$STORAGE/${2#/sdcard/}" ;;
            esac
            exec /bin/mkdir "$@"
        ''')
        helper = self.root / "process.py"
        helper.write_text("""
import fcntl, os, signal, socket, sys
from pathlib import Path

mode, executable, *arguments = sys.argv[1:]
pid = os.getpid()
process = Path(os.environ["PROC"]) / str(pid)
log = Path(os.environ["LIFECYCLE"])
sock = None
if mode == "daemon" and "SKIP_SOCKET" not in os.environ:
    socket_path = next(arg.split("=", 1)[1] for arg in arguments if arg.startswith("--socket="))
    sock = socket.socket(socket.AF_UNIX)
    sock.bind(socket_path)
    sock.listen()

def record(action):
    with log.open("a") as stream:
        stream.write(f"{action} {mode} {pid}\\n")

if mode == "manual":
    record("start")
    assert arguments[3] == "--conflict=rename"
    run = Path(os.environ["RUNDIR"])
    if not (run / "control.lock.d").is_dir():
        with (run / "control.lock").open("a") as lock:
            try:
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                pass
            else:
                raise AssertionError("manual receive ran without the control lock")
    assert not any(b"--loop" in entry.read_bytes() for entry in Path(os.environ["PROC"]).glob("*/cmdline"))
    record("stop")
    sys.exit(int(os.environ.get("MANUAL_STATUS", "0")))

def stop(*_):
    record("stop")
    (process / "cmdline").unlink(missing_ok=True)
    sys.exit(0)

signal.signal(signal.SIGTERM, stop)
process.mkdir(parents=True)
(process / "comm").write_text("tailscaled\\n")
(process / "stat").write_text(f"{pid} (tailscaled) S 1\\n")
record("start")
(process / "cmdline").write_bytes(("\\0".join([executable, *arguments]) + "\\0").encode())
while True:
    signal.pause()
""".replace("\0", r"\0"))
        python = shlex.quote(sys.executable)
        helper_path = shlex.quote(str(helper))
        self.stub("tailscaled", f'''
            case "$1" in --version) echo 1.104.7; exit ;; --cleanup) exit ;; esac
            exec {python} {helper_path} daemon "$0" "$@"
        ''')
        self.stub("tailscale", f'''
            case "$4" in --loop) mode=receiver ;; *) mode=manual ;; esac
            exec {python} {helper_path} "$mode" "$0" "$@"
        ''')

        def cleanup() -> None:
            if self.lifecycle.exists():
                started = set()
                for event, _, pid in map(str.split, self.lifecycle.read_text().splitlines()):
                    (started.add if event == "start" else started.discard)(int(pid))
                for pid in started:
                    try:
                        os.kill(pid, signal.SIGTERM)
                    except ProcessLookupError:
                        pass

        self.addCleanup(cleanup)

    def lifecycle_events(self) -> list[str]:
        return [line.rsplit(" ", 1)[0] for line in self.lifecycle.read_text().splitlines()]

    def test_taildrop_receiver_start_stop_and_reconcile(self) -> None:
        self.setup_receiver_processes()
        pidfile = self.receiver_pidfile
        self.ctl("config", "set", "TAILDROP_DIR", "/sdcard/Download/First")
        self.assertFalse(self.lifecycle.exists())
        self.ctl("start")
        first = json.loads(self.ctl("status", "--json").stdout)
        self.assertTrue(first["taildropAutoReceiveRunning"])
        receiver = int(pidfile.read_text())
        self.ctl("start")
        self.assertEqual(int(pidfile.read_text()), receiver)

        self.ctl("config", "set", "TAILDROP_DIR", "/sdcard/Download/New files")
        new = int(pidfile.read_text())
        self.assertNotEqual(new, receiver)
        self.assertTrue((self.proc / str(new) / "cmdline").read_bytes().endswith(b"/sdcard/Download/New files\0"))
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false")
        disabled = json.loads(self.ctl("status", "--json").stdout)
        self.assertFalse(disabled["taildropAutoReceiveRunning"])
        self.assertEqual(disabled["daemonPid"], first["daemonPid"])
        self.assertFalse(pidfile.exists())
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "true")
        self.assertTrue(json.loads(self.ctl("status", "--json").stdout)["taildropAutoReceiveRunning"])
        self.ctl("stop")
        self.assertEqual(
            self.lifecycle_events(),
            ["start daemon", "start receiver", "stop receiver", "start receiver", "stop receiver",
             "start receiver", "stop receiver", "stop daemon"],
        )
        self.assertFalse(pidfile.exists())

    def test_stop_cleans_orphan_receiver_before_daemon(self) -> None:
        self.setup_receiver_processes()
        self.ctl("start")
        self.receiver_pidfile.unlink()
        self.ctl("stop")
        self.assertEqual(self.lifecycle_events(), ["start daemon", "start receiver", "stop receiver", "stop daemon"])

    def test_disabled_auto_receive_starts_without_localapi_socket(self) -> None:
        self.setup_receiver_processes()
        self.env["SKIP_SOCKET"] = "1"
        self.ctl("config", "set", "TAILDROP_AUTO_RECEIVE", "false")
        self.assertEqual(self.ctl("start").stderr, "")
        status = json.loads(self.ctl("status", "--json").stdout)
        self.assertTrue(status["daemonRunning"])
        self.assertFalse(status["socketReady"])
        self.assertFalse((self.run_dir / "service.log").exists())
        self.ctl("stop")
        self.assertEqual(self.lifecycle_events(), ["start daemon", "stop daemon"])

    def test_receiver_directory_failure_does_not_fail_daemon_start(self) -> None:
        self.setup_receiver_processes()
        path = self.storage / "Download/Taildrop"
        path.parent.mkdir(parents=True)
        path.touch()
        self.ctl("start")
        self.assertIn("Taildrop auto-receive could not start", (self.run_dir / "service.log").read_text())
        status = json.loads(self.ctl("status", "--json").stdout)
        self.assertTrue(status["daemonRunning"])
        self.assertTrue(status["socketReady"])
        self.assertFalse(status["taildropAutoReceiveRunning"])
        self.assertIn("description=[Running]", self.prop.read_text())
        self.ctl("stop")

    def test_invalid_receive_directory_preserves_running_receiver_and_config(self) -> None:
        self.setup_receiver_processes()
        self.ctl("config", "set", "TAILDROP_DIR", "/sdcard/Download/Valid")
        self.ctl("start")
        active = self.receiver_pidfile.read_text()
        config = (self.data / "runtime.conf").read_bytes()
        (self.storage / "Download" / "Not a folder").touch()
        rejected = self.ctl("config", "set", "TAILDROP_DIR", "/sdcard/Download/Not a folder", ok=False)
        self.assertIn("Cannot create Taildrop directory", rejected.stderr)
        self.assertEqual((self.data / "runtime.conf").read_bytes(), config)
        self.assertEqual(self.receiver_pidfile.read_text(), active)
        self.assertEqual(self.lifecycle_events(), ["start daemon", "start receiver"])
        self.ctl("stop")

    def test_manual_receive_serializes_with_auto_receiver_and_preserves_exit_status(self) -> None:
        self.setup_receiver_processes()
        self.ctl("start")
        for code in (0, 7):
            with self.subTest(code=code):
                active = self.receiver_pidfile.read_text()
                self.env["MANUAL_STATUS"] = str(code)
                self.assertEqual(self.ctl("taildrop", "receive", "--once", ok=code == 0).returncode, code)
                self.assertNotEqual(self.receiver_pidfile.read_text(), active)
                self.assertEqual(self.lifecycle_events()[-4:], ["stop receiver", "start manual", "stop manual", "start receiver"])
        self.ctl("stop")

    def test_taildrop_receiver_pid_requires_exact_arguments(self) -> None:
        proc = self.root / "proc"
        self.control = self.root / "taildroid-ctl"
        self.control.write_text((MODULE / "bin/taildroid-ctl").read_text().replace('"/proc/', f'"{proc}/'))
        pid = 12345
        process = proc / str(pid)
        process.mkdir(parents=True)
        pidfile = self.run_dir / "taildrop-receiver.pid"
        pidfile.write_text(f"{pid}\n")
        expected = [
            str(self.bin / "tailscale"), f"--socket={self.run_dir / 'tailscaled.sock'}", "file", "get",
            "--loop", "--conflict=rename", "/sdcard/Download/Taildrop",
        ]

        def running(*arguments: str) -> bool:
            (process / "cmdline").write_bytes(("\0".join(arguments) + "\0").encode())
            return json.loads(self.ctl("status", "--json").stdout)["taildropAutoReceiveRunning"]

        self.assertTrue(running(*expected))
        for index, spoof in ((0, "/bin/sh"), (1, "--socket=/another/socket"), (4, "--loop=false"), (5, "--conflict=overwrite")):
            with self.subTest(index=index, spoof=spoof):
                candidate = expected.copy()
                candidate[index] = spoof
                self.assertFalse(running(*candidate))

    def test_inotify_handler_only_dispatches_disable_events(self) -> None:
        self.stub("taildroid-ctl", "printf '%s\\n' \"$@\"\n")
        handler = MODULE / "scripts/inotify-handler.sh"
        for event, name, action in (("n", "disable", "stop"), ("d", "disable", "start"), ("n", "remove", "")):
            with self.subTest(event=event, name=name):
                result = subprocess.run(
                    ["sh", str(handler), event, str(self.mod), name], env=self.env,
                    check=True, capture_output=True, text=True, timeout=10,
                )
                self.assertEqual(result.stdout.strip(), action)


class ServiceTests(TempTest):
    def setUp(self) -> None:
        super().setUp()
        self.mod = self.root / "module"
        self.data = self.root / "data"
        self.mocks = self.root / "mocks"
        self.events = self.root / "events"
        self.prop = self.root / "boot.completed"
        (self.mod / "bin").mkdir(parents=True)
        self.mocks.mkdir()
        self.service = self.mod / "service.sh"
        shutil.copy2(MODULE / "service.sh", self.service)
        self.env = {
            **os.environ, "PATH": f"{self.mocks}{os.pathsep}{os.environ['PATH']}",
            "TAILDROID_DATA_DIR": str(self.data), "BOOT_PROP": str(self.prop), "EVENTS": str(self.events),
        }
        self.stub("getprop", 'if [ -e "$BOOT_PROP" ]; then echo 1; else echo 0; fi\n')
        self.stub("logcat", ': >"$BOOT_PROP"\nprintf "%s\\n" "boot log event"\n')
        self.stub("timeout", '[ "$1:$2" = "180:/system/bin/sh" ] || exit 64\nshift 2\nexec sh "$@"\n')
        self.stub("inotifyd", 'printf "watcher:%s:%s\\n" "$1" "$2" >>"$EVENTS"\n')
        self.stub(
            "flock", f"exec {shlex.quote(sys.executable)} -c "
            "'import fcntl; fcntl.flock(9, fcntl.LOCK_EX | fcntl.LOCK_NB)'\n",
        )
        self.stub("taildroid-ctl", (
            'case "$1" in\n'
            '  config) printf "%s\\n" "${AUTO_START:-true}" ;;\n'
            '  start) printf "start\\n" >>"$EVENTS" ;;\n'
            '  *) exit 64 ;;\n'
            'esac\n'
        ), self.mod / "bin")

    def stub(self, name: str, body: str, directory: Path | None = None) -> None:
        path = (directory or self.mocks) / name
        path.write_text("#!/bin/sh\n" + body, encoding="utf-8")
        path.chmod(0o755)

    def boot(self, expected: int = 0, *, bare_name: bool = False) -> list[str]:
        self.events.unlink(missing_ok=True)
        result = subprocess.run(
            ["sh", self.service.name if bare_name else str(self.service)],
            cwd=self.mod if bare_name else None, env=self.env, timeout=10, check=False,
        )
        log = (self.data / "run/service.log").read_text(encoding="utf-8")
        self.assertEqual(result.returncode, expected, log)
        return sorted(self.events.read_text().splitlines()) if self.events.exists() else []

    @property
    def watch_event(self) -> str:
        mod = self.mod.resolve()
        return f"watcher:{mod}/scripts/inotify-handler.sh:{mod}:dn"

    def test_boot_log_event_triggers_start_and_one_watcher(self) -> None:
        self.assertEqual(self.boot(), ["start", self.watch_event])
        self.assertTrue(self.prop.exists())

    def test_auto_start_false_and_disable_keep_watcher(self) -> None:
        self.prop.touch()
        self.env["AUTO_START"] = "false"
        self.assertEqual(self.boot(bare_name=True), [self.watch_event])
        self.env["AUTO_START"] = "true"
        (self.mod / "disable").touch()
        self.assertEqual(self.boot(), [self.watch_event])

    def test_boot_deadline_leaves_only_watcher(self) -> None:
        self.stub("timeout", '[ "$1:$2" = "180:/system/bin/sh" ] || exit 64\nexit 124\n')
        self.assertEqual(self.boot(), [self.watch_event])
        self.assertIn("skipping automatic start", (self.data / "run/service.log").read_text())

    def test_watcher_lock_blocks_duplicate_launch(self) -> None:
        import fcntl

        self.prop.touch()
        run_dir = self.data / "run"
        run_dir.mkdir(parents=True)
        with (run_dir / "watcher.lock").open("a") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)
            self.assertEqual(self.boot(expected=1), [])


class CustomizeTests(TempTest):
    def test_bootmode_aborts_on_package_manager_failure(self) -> None:
        mod = self.root / "module"
        (mod / "bin").mkdir(parents=True)
        ctl = mod / "bin/taildroid-ctl"
        ctl.write_text("#!/bin/sh\necho AUTO_START=true\n")
        ctl.chmod(0o755)
        archive = self.root / "fixture.apk"
        archive.touch()
        installer = self.root / "customize.sh"
        installer.write_text((MODULE / "customize.sh").read_text().replace("/data/adb/taildroid", str(self.root / "data")))
        wrapper = """
            ui_print() { printf '%s\\n' "$*"; }
            abort() { printf '%s\\n' "$*" >&2; exit 1; }
            unzip() { :; }
            set_perm_recursive() { :; }
            set_perm() { :; }
            pidof() { return 1; }
            pm() { printf '%s\\n' "$PM_OUTPUT"; return "$PM_STATUS"; }
            . "$1"
        """
        for status, output, expected in (("0", "Success", 0), ("0", "Failure", 1), ("1", "Success", 1)):
            with self.subTest(status=status, output=output):
                result = subprocess.run(
                    ["sh", "-c", wrapper, "installer", str(installer)],
                    env={
                        **os.environ, "MODPATH": str(mod), "ZIPFILE": str(archive),
                        "BOOTMODE": "true", "PM_STATUS": status, "PM_OUTPUT": output,
                    },
                    capture_output=True, text=True, timeout=10,
                )
                self.assertEqual(result.returncode, expected, result.stderr)
                if expected:
                    self.assertIn(f"! Companion app install failed: {output}", result.stderr)
                    self.assertNotIn("TailDroid installed", result.stdout)
                else:
                    self.assertIn("Companion app installed", result.stdout)


class ShellSyntaxTests(unittest.TestCase):
    def test_all_module_shell_scripts(self) -> None:
        scripts = sorted(
            path for path in MODULE.rglob("*")
            if path.is_file() and (path.suffix == ".sh" or path.read_bytes().startswith(b"#!"))
        )
        self.assertEqual(len(scripts), 6)
        for path in scripts:
            with self.subTest(path=path.relative_to(ROOT)):
                subprocess.run(["sh", "-n", str(path)], check=True)


if __name__ == "__main__":
    unittest.main()
