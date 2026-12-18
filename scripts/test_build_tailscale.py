import copy
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import tempfile
import unittest
from unittest import mock

from scripts import build_tailscale as build


class ManifestTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.path = Path(directory.name) / "manifest.json"
        self.manifest = build.load_manifest()

    def load(self, data):
        self.path.write_text(json.dumps(data), encoding="utf-8")
        return build.load_manifest(self.path)

    def test_repository_pin(self):
        self.assertEqual(self.manifest["module"], "tailscale.com")
        self.assertEqual(self.manifest["tag"], "v1.106.7")
        self.assertEqual(self.manifest["gitCommit"], "d2641f8fb86254fe12d145ff57e6846603ef0257")
        self.assertEqual(self.manifest["sha256"], "2d94275c1370e6cf1e759fb292ba2b9907cf96de53094b9af19b12ae52abc38e")
        self.assertEqual(self.manifest["anet"], {
            "module": "github.com/wlynxg/anet",
            "version": "v0.0.5",
            "replace": "github.com/BieHDC/anet",
            "replaceVersion": "v0.0.6-0.20241226223613-d47f8b766b3c",
        })
        self.assertEqual(self.manifest["addedFeatureTags"], ["cli"])
        self.assertEqual(build.version_metadata(self.manifest)["longVersion"], "1.106.7-td2641f8fb")

    def test_accepts_archive_for_same_commit(self):
        commit = self.manifest["gitCommit"]
        self.manifest["archiveURL"] = f"https://github.com/tailscale/tailscale/archive/{commit}.tar.gz"
        self.assertEqual(self.load(self.manifest), self.manifest)

    def test_invalid_fields(self):
        for field, bad in (
            ("module", "example.org/tailscale"),
            ("version", "../1.104.7"),
            ("tag", "v1.105.0"),
            ("gitCommit", "a" * 39),
            ("sha256", "Z" * 64),
            ("archiveURL", "https://github.com/tailscale/tailscale/archive/refs/tags/v1.0.0.tar.gz"),
            ("archiveURL", []),
            ("anet", None),
            ("addedFeatureTags", ["ssh"]),
            ("removedFeatureTags", ["cli"]),
            ("removedFeatureTags", ["tpm", "tpm"]),
            ("removedFeatureTags", ["tpm,logtail"]),
            ("removedFeatureTags", [{}]),
        ):
            with self.subTest(field=field, value=bad):
                with self.assertRaisesRegex(ValueError, field if bad != ["cli"] else "overlap"):
                    self.load(self.manifest | {field: bad})

    def test_required_fields(self):
        for field in self.manifest:
            with self.subTest(field=field):
                without_field = self.manifest.copy()
                del without_field[field]
                with self.assertRaisesRegex(ValueError, field):
                    self.load(without_field)

    def test_anet_replace_version(self):
        manifest = copy.deepcopy(self.manifest)
        manifest["anet"]["replaceVersion"] = "main"
        with self.assertRaisesRegex(ValueError, "anet.replaceVersion"):
            self.load(manifest)

    def test_archive_checksum_rejects_other_bytes(self):
        checksum = hashlib.sha256(b"pinned archive").hexdigest()
        self.path.write_bytes(b"pinned archive")
        self.assertEqual(build.check_archive(self.path, {"sha256": checksum}), checksum)
        self.path.write_bytes(b"different archive")
        with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
            build.check_archive(self.path, {"sha256": checksum})


class TransformTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.path = self.root / "example.go"
        self.transform = {"file": self.path.name, "old": "before", "new": "after", "reason": "test"}

    def test_replace_and_idempotence(self):
        self.path.write_bytes(b"prefix before suffix\r\n")
        self.assertEqual(build.apply_transforms(self.root, [self.transform]), 1)
        self.assertEqual(self.path.read_bytes(), b"prefix after suffix\r\n")
        self.assertEqual(build.apply_transforms(self.root, [self.transform]), 0)
        self.assertEqual(self.path.read_bytes(), b"prefix after suffix\r\n")

    def test_insertion_contains_old_literal(self):
        self.path.write_text("before", encoding="utf-8")
        entry = self.transform | {"new": "before and after"}
        self.assertEqual(build.apply_transforms(self.root, [entry]), 1)
        self.assertEqual(build.apply_transforms(self.root, [entry]), 0)

    def test_multiple_edits_in_one_file(self):
        self.path.write_text("before and original", encoding="utf-8")
        entries = [self.transform, self.transform | {"old": "original", "new": "updated"}]
        self.assertEqual(build.apply_transforms(self.root, entries), 2)
        self.assertEqual(self.path.read_text(encoding="utf-8"), "after and updated")

    def test_missing_file(self):
        with self.assertRaisesRegex(ValueError, "example.go: .*missing"):
            build.apply_transforms(self.root, [self.transform])

    def test_missing_literal(self):
        self.path.write_text("other", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "example.go: .*not found"):
            build.apply_transforms(self.root, [self.transform])

    def test_ambiguous_literals(self):
        for text in ("before before", "after after", "before after"):
            with self.subTest(text=text):
                self.path.write_text(text, encoding="utf-8")
                with self.assertRaisesRegex(ValueError, r"ambiguous \(2 matches\)"):
                    build.apply_transforms(self.root, [self.transform])
                self.assertEqual(self.path.read_text(encoding="utf-8"), text)

    def test_overlapping_literals_are_ambiguous(self):
        self.path.write_text("ababa", encoding="utf-8")
        entry = self.transform | {"old": "aba", "new": "other"}
        with self.assertRaisesRegex(ValueError, r"ambiguous \(2 matches\)"):
            build.apply_transforms(self.root, [entry])

    def test_failed_later_transform_leaves_source_unchanged(self):
        self.path.write_text("before", encoding="utf-8")
        entries = [self.transform, self.transform | {"old": "absent", "new": "other"}]
        with self.assertRaisesRegex(ValueError, "not found"):
            build.apply_transforms(self.root, entries)
        self.assertEqual(self.path.read_text(encoding="utf-8"), "before")

    def test_transform_cannot_escape_tree(self):
        with self.assertRaisesRegex(ValueError, "invalid source path"):
            build.apply_transforms(self.root, [self.transform | {"file": "../elsewhere"}])


class ElfTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.binary = Path(directory.name) / "tailscaled"

    def write_elf(self, *segments, machine=183, elf_class=2, byte_order=1, kind=3,
                  phoff=64, phsize=56, phnum=None, mode=0o755):
        ident = b"\x7fELF" + bytes((elf_class, byte_order, 1)) + bytes(9)
        header = struct.pack("<16sHHIQQQIHHHHHH", ident, kind, machine, 1, 0,
                             phoff, 0, 0, 64, phsize, len(segments) if phnum is None else phnum,
                             0, 0, 0)
        program_headers = b"".join(struct.pack("<IIQQQQQQ", *segment) for segment in segments)
        self.binary.write_bytes(header + program_headers)
        self.binary.chmod(mode)

    @staticmethod
    def segment(align=16384, *, kind=1, flags=5, offset=0, vaddr=65536, filesz=64, memsz=64):
        return kind, flags, offset, vaddr, vaddr, filesz, memsz, align

    def test_parse_all_load_segments_and_ignore_nonload(self):
        self.write_elf(self.segment(16384), self.segment(4096, kind=2),
                       self.segment(65536, flags=4))
        self.assertEqual(build.elf_load_alignments(self.binary), [16384, 65536])

    def test_rejects_any_misaligned_load_segment(self):
        for align in (0, 4096, 16383, 24576):
            with self.subTest(align=align):
                self.write_elf(self.segment(), self.segment(align, flags=4))
                with self.assertRaisesRegex(ValueError, f"invalid PT_LOAD alignment {align} in segment 1"):
                    build.elf_load_alignments(self.binary)

    def test_rejects_wrong_architecture_format_or_type(self):
        for kwargs, message in (
            ({"machine": 62}, "AArch64"),
            ({"elf_class": 1}, "ELF64"),
            ({"byte_order": 2}, "little-endian"),
            ({"kind": 1}, "executable or PIE"),
        ):
            with self.subTest(kwargs=kwargs):
                self.write_elf(self.segment(), **kwargs)
                with self.assertRaisesRegex(ValueError, message):
                    build.elf_load_alignments(self.binary)

    def test_rejects_invalid_program_header_table(self):
        for kwargs in ({"phnum": 2}, {"phnum": 0}, {"phoff": 10}, {"phsize": 32}):
            with self.subTest(kwargs=kwargs):
                self.write_elf(self.segment(), **kwargs)
                with self.assertRaisesRegex(ValueError, "invalid ELF program header table"):
                    build.elf_load_alignments(self.binary)

    def test_rejects_invalid_segment_layout(self):
        for kwargs, message in (
            ({"offset": 1}, "incongruent"),
            ({"filesz": 1024, "memsz": 1024}, "segment exceeds"),
            ({"memsz": 32}, "segment exceeds"),
            ({"flags": 4}, "no executable PT_LOAD"),
            ({"kind": 2}, "no PT_LOAD"),
        ):
            with self.subTest(kwargs=kwargs):
                self.write_elf(self.segment(**kwargs))
                with self.assertRaisesRegex(ValueError, message):
                    build.elf_load_alignments(self.binary)

    def test_rejects_empty_truncated_and_nonexecutable_files(self):
        self.binary.touch(mode=0o755)
        with self.assertRaisesRegex(ValueError, "non-empty executable"):
            build.elf_load_alignments(self.binary)
        self.binary.write_bytes(b"\x7fELF")
        with self.assertRaisesRegex(ValueError, "truncated ELF64 header"):
            build.elf_load_alignments(self.binary)
        self.write_elf(self.segment(), mode=0o644)
        with self.assertRaisesRegex(ValueError, "non-empty executable"):
            build.elf_load_alignments(self.binary)

    def test_verify_rejects_binary_after_patch_change(self):
        manifest = build.load_manifest()
        self.write_elf(self.segment())
        with self.binary.open("ab") as stream:
            for key in ("longVersion", "gitCommit"):
                stream.write(build.version_metadata(manifest)[key].encode("ascii"))
        root = self.binary.parent
        port = root / "port"
        patches = port / "patches"
        patches.mkdir(parents=True)
        (port / "transforms.json").write_text("[]", encoding="utf-8")
        patch = patches / "test.patch"
        patch.write_text("original patch", encoding="utf-8")
        with mock.patch.multiple(build, OUTPUT=root, PORT=port, PATCHES=(patch.name,)):
            fingerprint = build.input_fingerprint(manifest)
            metadata = build.artifact_metadata(self.binary, manifest, fingerprint)
            (root / "arm64-v8a").mkdir()
            self.binary.rename(root / "arm64-v8a" / "tailscaled")
            (root / "arm64-v8a" / build.METADATA).write_text(json.dumps(metadata), encoding="utf-8")
            build.verify(manifest)
            patch.write_text("changed patch", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "binary inputs are stale"):
                build.verify(manifest)


class PatchTests(unittest.TestCase):
    def test_topical_patches_parse_in_order(self):
        patches = build.PORT / "patches"
        self.assertEqual(len(build.PATCHES), 9)
        self.assertEqual(build.PATCHES[-1], "09-android-dns-portal-tethering-and-464xlat.patch")
        self.assertEqual(sorted(path.name for path in patches.glob("*.patch")), list(build.PATCHES))
        with tempfile.TemporaryDirectory() as directory:
            for name in build.PATCHES:
                with self.subTest(patch=name):
                    path = patches / name
                    text = path.read_text(encoding="utf-8")
                    self.assertTrue(text.startswith("# "))
                    result = subprocess.run(
                        ["git", "apply", "--numstat", "--no-index", str(path)],
                        cwd=directory, text=True, capture_output=True,
                    )
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertTrue(result.stdout.strip())
                    self.assertEqual(result.stderr, "")


if __name__ == "__main__":
    unittest.main()
