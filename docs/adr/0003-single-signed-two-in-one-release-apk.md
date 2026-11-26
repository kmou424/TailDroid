# Ship a single signed 2-in-1 release APK

Originating proposal: `2026-11-27-taildroid-initial-architecture`

`TailDroid` distributes one signed, 16 KB aligned `arm64-v8a` APK (`dist/TailDroid-<version>[-<suffix>].apk`) that functions both as the installable **Companion app** (`TailDroid`) and as a flashable KernelSU / Magisk / APatch **Root module** archive. Packaging injects the module payload into the assembled APK before `zipalign -P 16` and `apksigner sign`, deriving `module.prop` version fields from `aapt2 dump badging` on the APK. `customize.sh` sets `SKIPUNZIP=1` to extract only the module payload into `$MODPATH` and installs the APK itself during `BOOTMODE=true` unless the Companion app is already running in the foreground at the same `versionCode`.

## Reason

A single artifact guarantees that the **Companion app** and **Root module** share identical versioning, eliminates split-release installation mistakes, and preserves APK v2/v3 signature and 16 KB page alignment integrity required on Android 15–17.

## Refused alternatives

- Shipping a flashable module ZIP embedding a separate Companion APK is not used because it duplicates archives, complicates sideloading, and allows module/app metadata to drift.
- Publishing the Companion APK and Root module as separate release files is not used because users can install mismatched contract versions.

## Consequences

- Any change to the injected payload list must update `scripts/package_two_in_one.py`, `module/customize.sh`, and `scripts/verify_release.py` together.
- Signing always happens as the final packaging step after module payload injection; modifying entries post-sign invalidates the APK signature.
