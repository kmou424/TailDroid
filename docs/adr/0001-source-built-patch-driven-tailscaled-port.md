# Build upstream `tailscaled` from source with topical patches

Originating proposal: `2026-11-27-taildroid-initial-architecture`

`TailDroid` builds the Android `arm64-v8a` `tailscaled` binary strictly from pinned upstream `tailscale.com` source using declarative fail-loud build-tag transforms (`tailscaled/transforms.json`) and small topical patches (`tailscaled/patches/`), compiling a single multicall binary (`cli` feature tag, symlinked as `tailscale`) with `GOOS=android GOARCH=arm64 CGO_ENABLED=0`. In-binary self-updating is disabled so every upgrade flows through the `TailDroid` release package, and compiled binaries or downloaded upstream archives are never committed to Git.

## Reason

Pinning upstream source by tag, commit SHA, and archive checksum with small topical patches makes upstream Tailscale upgrades auditable and prevents silent miscompilations when upstream refactors build tags. Building a single multicall `arm64-v8a` binary eliminates NDK/CGO build coupling and halves native payload size in the unified APK.

## Refused alternatives

- Forking `tailscaled-reborn` or carrying a monolithic patch is not used because rebasing coupled patches and third-party updaters creates avoidable upgrade breakage.
- Checking prebuilt `tailscaled` binaries or tarballs into Git is not used because opaque binaries bloat repository history and cannot be reviewed via diffs.
- Keeping upstream `tailscale update` active on Android is not used because out-of-band binary replacement breaks the unified module/app version contract.

## Consequences

- Building `TailDroid` from a cold checkout requires Go and network access (or a populated `.cache/`) to fetch the pinned upstream source archive.
- Upstream refactors that change matched build-tag lines intentionally fail the build until the corresponding transform or topical patch is updated.
- Legacy 32-bit `armeabi-v7a` devices are unsupported by design.
