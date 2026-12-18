# Publish only installable APKs as Release assets

Originating proposal: [APK-only releases](../proposals/implemented/2026-12-18-apk-only-releases/proposal.md)

## Decision

Supersede the public attachment requirement of [0005](0005-android-abi-packages.md). Keep its ABI set, signing identity, version counters and full nine-file verification for local builds and CI. Publish the three APKs together with per-file SHA-256 values and a certificate fingerprint in the notes. Apply the same rule to tags and rolling selections.

## Reason

Only the Unified release package is installed. The detached v4 signature and checksum remain useful for checking the signed build inside CI.

## Consequences

The ledger identifies downloads by APK name, size and SHA-256. Imported historical releases can lack detached files. Require the original embedded signatures and a trusted certificate, and verify any archived detached set in full. Previously published tags remain immutable to automated retries.
