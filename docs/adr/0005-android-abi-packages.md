# Publish a signed Unified release package for each Android ABI

Originating proposal: [Multi-ABI packages](../proposals/proposed/2026-12-18-multi-abi-packages/proposal.md)

## Decision

This decision supersedes the ARM64-only target and distribution constraints in [0001](0001-source-built-patch-driven-tailscaled-port.md), [0002](0002-canonical-module-contract-and-zero-polling-lifecycle.md) and [0003](0003-single-signed-two-in-one-release-apk.md). Their source, supervision, package identity and signing requirements remain binding.

Publish `arm64-v8a`, `x86_64` and `armeabi-v7a` together. Each signed `TailDroid-<version>-<ABI>.apk` contains one matching JNI set, patched Android `tailscaled` and static musl `taildroid-ctl`. The module installer checks `ro.product.cpu.abi` before extraction. Android ARM64 retains the pure Go build. Android x86-64 and ARMv7 use the Android NDK external linker. All load segments and APK native alignment retain the 16 KB minimum.

## Reason

Translated JNI support does not guarantee execution of standalone binaries. Separate packages allow native execution and keep the same module and service paths on every device. A universal module would bundle unused binaries and require runtime selection.

## Consequences

A release has one app code, one module code, one signing identity and three APKs with their respective `.sha256` and `.idsig` files. Check all nine assets before selecting the release. Older single-APK records remain verifiable. The migration boundary must never silently change a published release or lower an upgrade counter.
