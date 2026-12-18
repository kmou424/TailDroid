# Publish one Unified release package per supported Android ABI

Accepted: 2026-12-18

## Scope

Ship `arm64-v8a`, `x86_64` and `armeabi-v7a` as `TailDroid-<version>-<ABI>.apk`, each with `.sha256` and `.idsig`. Preserve the app and module identities and shared version counters, the signing boundary, SDK 31 minimum and 16 KB alignment. Keep one patched multicall daemon and static control binary per package. Use the Android NDK for Android targets requiring external linking. Supersede only the architecture restrictions in ADRs 0001–0003.

## Trade-offs

A universal module would require runtime selection, duplicate native payloads and change the installation contract. Per-ABI packages keep existing paths. Reject a different primary device ABI before executing the payload. Keep historical single-package releases verifiable. Never promote a partial release or fall back to legacy counters after migration.

## Acceptance

- Build and audit each native target, bundled JNI, locale resources, signatures, sidecars, filenames and common versions. Reject mismatched ABI and malformed ELF inputs.
- Exercise tag, rolling, interrupted update, cleanup and historical migration paths offline. Select one complete nine-file set per publication.
- Report unavailable runtime coverage separately. No production signer, repository permission changes or publication in the implementation workspace.
