#!/usr/bin/env python3
"""Audit the Unified release package's ZIP, native payload, signing, metadata, and locales."""

from __future__ import annotations

import argparse
import hmac
import re
import stat
import struct
import sys
import zipfile
from pathlib import Path

if __package__:
    from . import package_two_in_one as packaging, toolchain
else:
    import package_two_in_one as packaging
    import toolchain

ELF64_HEADER = struct.Struct("<16sHHIQQQIHHHHHH")
ELF64_PROGRAM_HEADER = struct.Struct("<IIQQQQQQ")
ELF64_DYNAMIC_ENTRY = struct.Struct("<qQ")
PAGE_SIZE = 16 * 1024
ARM64_LIBRARY = re.compile(r"lib/arm64-v8a/[^/]+\.so")
HOST_MAGICS = {
    b"\xfe\xed\xfa\xce", b"\xce\xfa\xed\xfe", b"\xfe\xed\xfa\xcf", b"\xcf\xfa\xed\xfe",
    b"\xca\xfe\xba\xbf", b"\xbf\xba\xfe\xca",
}
MODULE_NAMESPACES = ("bin/", "scripts/", "META-INF/com/google/android/")
CORE_STRINGS = ("overview", "peers", "taildrop", "settings", "language_traditional_chinese")
CORE_LOCALE_CONFIGS = {"default", "b+zh+Hans", "b+zh+Hant"}
APP_LOCALES = {"en", "zh-Hans", "zh-Hant"}


def is_mach_o(prefix: bytes) -> bool:
    magic = prefix[:4]
    if magic in HOST_MAGICS:
        return True
    if len(prefix) < 8 or magic not in (b"\xca\xfe\xba\xbe", b"\xbe\xba\xfe\xca"):
        return False
    # Java class headers share FAT_MAGIC; their major version starts at 45.
    count = prefix[4:8]
    if magic == b"\xca\xfe\xba\xbe" and int.from_bytes(count[2:], "big") >= 45:
        return False
    return 1 <= int.from_bytes(count, "big") <= 16 or (
        magic == b"\xbe\xba\xfe\xca" and 1 <= int.from_bytes(count, "little") <= 16
    )


def elf_load_alignments(data: bytes, *, require_static: bool = False) -> list[int]:
    """Read AArch64 ELF64 program headers and validate 16 KB loadability."""
    if len(data) < ELF64_HEADER.size:
        raise ValueError("truncated ELF64 header")
    ident, kind, machine, version, entry, phoff, _, _, ehsize, phentsize, phnum, *_ = (
        ELF64_HEADER.unpack_from(data)
    )
    if ident[:7] != b"\x7fELF\x02\x01\x01" or machine != 183 or kind not in (2, 3) or version != 1:
        raise ValueError("expected a little-endian AArch64 ELF64 executable or shared object")
    if (ehsize != ELF64_HEADER.size or phentsize != ELF64_PROGRAM_HEADER.size or
            phoff < ehsize or phoff + phnum * phentsize > len(data)):
        raise ValueError("invalid ELF64 program header table")
    alignments = []
    entry_executable = False
    for index in range(phnum):
        p_type, p_flags, offset, vaddr, _, filesz, memsz, align = ELF64_PROGRAM_HEADER.unpack_from(
            data, phoff + index * phentsize,
        )
        if p_type == 3:  # PT_INTERP
            if require_static:
                raise ValueError("static ELF must not contain PT_INTERP")
            if offset + filesz > len(data) or data[offset:offset + filesz] not in (
                b"/system/bin/linker64\0", b"/apex/com.android.runtime/bin/linker64\0",
            ):
                raise ValueError("non-Android ELF interpreter")
        if p_type == 2 and require_static:  # PT_DYNAMIC
            if offset + filesz > len(data):
                raise ValueError("invalid PT_DYNAMIC file range")
            for dyn_offset in range(offset, offset + filesz - ELF64_DYNAMIC_ENTRY.size + 1, ELF64_DYNAMIC_ENTRY.size):
                d_tag, _ = ELF64_DYNAMIC_ENTRY.unpack_from(data, dyn_offset)
                if d_tag == 0:  # DT_NULL
                    break
                if d_tag == 1:  # DT_NEEDED
                    raise ValueError("static ELF must not declare DT_NEEDED")
        if p_type != 1:  # PT_LOAD
            continue
        if filesz > memsz or offset + filesz > len(data):
            raise ValueError("invalid PT_LOAD file range")
        if align < PAGE_SIZE or align & (align - 1) or (vaddr - offset) % align:
            raise ValueError(f"invalid PT_LOAD alignment {align}; requires at least {PAGE_SIZE} bytes")
        if (p_flags & 1) and vaddr <= entry < vaddr + memsz:
            entry_executable = True
        alignments.append(align)
    if not alignments:
        raise ValueError("ELF64 file has no PT_LOAD segments")
    if require_static and (entry == 0 or not entry_executable):
        raise ValueError("static ELF executable lacks an entry point in an executable PT_LOAD segment")
    return alignments


def read_module_version(data: bytes) -> tuple[int, str, int]:
    fields: dict[str, str] = {}
    for line in data.decode("utf-8").splitlines():
        key, _, value = line.partition("=")
        if key in fields:
            raise ValueError(f"duplicate module.prop key: {key}")
        fields[key] = value
    code, version = fields.get("versionCode", ""), fields.get("version", "")
    if (fields.get("id") != "taildroid" or not re.fullmatch(r"[0-9]+", code)
            or not toolchain.valid_apk_name_part(version)):
        raise ValueError("module.prop lacks a valid TailDroid id, versionCode, or version")
    app_code = fields.get("appVersionCode", "")
    if re.fullmatch(r"[0-9]+", app_code) is None:
        raise ValueError("module.prop lacks a valid appVersionCode")
    return int(code), version, int(app_code)


def audit_zip(apk: Path) -> tuple[int, str, int]:
    """Verify the ZIP inventory and native binaries, then return module version metadata."""
    required = set(packaging.PAYLOAD_ENTRIES)
    with zipfile.ZipFile(apk) as archive:
        seen: set[str] = set()
        for info in archive.infolist():
            name = info.filename
            components = name.rstrip("/").split("/")
            if any(part in ("", ".", "..") for part in components) or "\\" in name:
                raise ValueError(f"unsafe ZIP entry: {name!r}")
            if name in seen:
                raise ValueError(f"duplicate ZIP entry: {name}")
            seen.add(name)
            if info.is_dir():
                continue
            if stat.S_ISLNK(info.external_attr >> 16):
                raise ValueError(f"unexpected symlink in APK: {name}")
            if name.startswith(MODULE_NAMESPACES) and name not in required:
                raise ValueError(f"unexpected Root module entry: {name}")
            static_ctl = name == "bin/taildroid-ctl"
            expected_elf = static_ctl or name == "bin/tailscaled" or ARM64_LIBRARY.fullmatch(name) is not None
            if name.startswith("lib/") and not expected_elf:
                raise ValueError(f"unexpected native library path or ABI: {name}")
            with archive.open(info) as stream:
                prefix = stream.read(8)
                if expected_elf:
                    try:
                        elf_load_alignments(prefix + stream.read(), require_static=static_ctl)
                    except ValueError as error:
                        raise ValueError(f"{name}: {error}") from error
                elif prefix.startswith((b"\x7fELF", b"MZ")) or is_mach_o(prefix):
                    raise ValueError(f"unexpected binary payload: {name}")
        missing = required - seen
        if missing:
            raise ValueError(f"missing Root module entries: {', '.join(sorted(missing))}")
        return read_module_version(archive.read("module.prop"))


def verify_sha256(apk: Path) -> None:
    text = toolchain.apk_sha256(apk).read_text(encoding="ascii")
    match = re.fullmatch(r"([0-9a-f]{64})  " + re.escape(apk.name) + r"\n", text)
    if match is None or not hmac.compare_digest(match[1], toolchain.sha256_digest(apk)):
        raise ValueError(f"SHA-256 sidecar does not match {apk.name}")


def verify_locales(root: Path, apk: Path) -> None:
    aapt2 = toolchain.find_build_tool(root, "aapt2")
    output = toolchain.run_checked([aapt2, "dump", "resources", apk], capture=True)
    configurations: dict[str, set[str]] = {}
    locale_config_path = None
    resource = None
    for line in output.splitlines():
        if header := re.match(r"\s*resource\s+0x[0-9a-fA-F]+\s+(\S+)", line):
            resource = header[1]
        elif resource == "xml/locales_config" and (file := re.match(r"\s+\(\)\s+\(file\)\s+(\S+)", line)):
            locale_config_path = file[1]
        elif resource and (configuration := re.match(r'\s+\(([^()]*)\)\s+(?:"|@string/)', line)):
            configurations.setdefault(resource, set()).add(configuration[1] or "default")
    for name in CORE_STRINGS:
        resource = f"string/{name}"
        missing = CORE_LOCALE_CONFIGS - configurations.get(resource, set())
        if missing:
            raise ValueError(f"{resource} missing APK string configurations: {', '.join(sorted(missing))}")
    if locale_config_path is None:
        raise ValueError("APK missing xml/locales_config resource")
    locale_xml = toolchain.run_checked([aapt2, "dump", "xmltree", "--file", locale_config_path, apk], capture=True)
    tags = re.findall(r'\s+A: http://schemas.android.com/apk/res/android:name\(0x[0-9a-fA-F]+\)="([^"]+)"', locale_xml)
    if set(tags) != APP_LOCALES or len(tags) != len(APP_LOCALES):
        raise ValueError(f"APK locale configuration must declare {', '.join(sorted(APP_LOCALES))}; got {', '.join(tags)}")


def verify(root: Path, apk: Path) -> None:
    if not apk.name.startswith("TailDroid-") or apk.suffix != ".apk":
        raise ValueError(f"Expected a TailDroid-*.apk: {apk.name}")
    verify_sha256(apk)
    module_code, module_name, module_app_code = audit_zip(apk)
    app_code, app_name = packaging.read_apk_version(root, apk)
    apk_module_version = packaging.read_apk_module_version(root, apk)
    if (module_code, module_name) != apk_module_version:
        raise ValueError(
            f"module.prop version {(module_code, module_name)!r} differs from APK manifest metadata {apk_module_version!r}"
        )
    if module_app_code != app_code:
        raise ValueError(f"module.prop appVersionCode {module_app_code} differs from APK versionCode {app_code}")
    verify_locales(root, apk)
    packaging.verify_alignment_and_signature(root, apk)
    print(f"Verified {apk} ({apk.stat().st_size} bytes, app {app_name} ({app_code}), module {module_name} ({module_code}))")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    args = parser.parse_args()
    try:
        verify(toolchain.repo_root(), args.apk)
    except (OSError, RuntimeError, ValueError, zipfile.BadZipFile) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
