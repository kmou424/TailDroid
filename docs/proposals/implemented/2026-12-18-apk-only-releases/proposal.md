# Publish only Unified release packages on GitHub

Accepted: 2026-12-18

## Scope

The owner requested APK-only downloads before migration, on ledger-backed tags and on rolling. Supersede the public sidecar requirement of the multi-ABI decision. Keep all nine build outputs and their verification internal. Publish the ABI selection command, APK links and SHA-256 values, signer fingerprint and release identity. Keep the generation marker for recovery.

## Acceptance criteria

- [x] Verify the complete ABI set before selection and after publication. Recover interrupted uploads and edits without replacing live tags or deleting unrelated attachments.
- [x] Import historical single ARM64 and three-ABI releases with or without their original verification files. Reject incomplete or corrupt evidence. Preserve counters and previously recorded APK digests.
- [x] Exercise publication, recovery, migration and package verification offline with the Python release and build tests. Update operator guidance.

Publishing the full build directory would expose files users do not install. Removing internal checks would weaken the signing boundary. Keep historical release editing separate from this change. Exclude hosted writes, real signing and channel activation.

## Result

All three publication paths select APKs only. The offline release, version, packaging, toolchain and verifier tests passed (57 tests). The original and pruned v1.0.0 and v1.1.0 release inventories agreed on every APK size and digest. Both v1.1.0 note formats passed selection verification. Seed tests used fixture files with simulated Android tooling. The inventory comparison did not reverify the historical APK binaries. No hosted publication or live signing was exercised.
