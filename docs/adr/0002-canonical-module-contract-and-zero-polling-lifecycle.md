# Use a canonical Root module contract with zero-polling supervision

Originating proposal: `2026-11-27-taildroid-initial-architecture`

The **Root module** owns `/data/adb/modules/taildroid` (immutable package files) and `/data/adb/taildroid/` (persistent `runtime.conf`, `state/tailscaled.state`, `run/tailscaled.sock`, `run/daemon.wanted`, logs). All control interactions from `service.sh`, `inotifyd`, and the **Companion app** go through `/data/adb/modules/taildroid/bin/taildroid-ctl` and explicit `--socket=/data/adb/taildroid/run/tailscaled.sock` invocations. Module lifecycle supervision is strictly event-driven (`service.sh` at boot + `inotifyd` watching the module directory for `disable` changes), with no periodic shell polling loops for keepalive, Taildrop, or updates.

## Reason

Implicit `PATH` discovery and scattered shell wrappers cause silent failures across KernelSU, Magisk, and APatch environments. Periodic shell `sleep` loops wake the Android Application Processor unnecessarily and undermine deep-sleep goals for future standby work.

## Refused alternatives

- Copying `service.sh` into `/data/adb/service.d/` is not used because root managers toggle scripts there by truncating them, leaving silent boot failures.
- Running periodic `keepalive.sh`, update pollers, or background Taildrop polling daemons is not used because they cause avoidable CPU wakeups and complicate shutdown semantics.
- Parsing `runtime.conf` by sourcing it as shell code is not used because unvalidated shell sourcing creates root command-injection risk.

## Consequences

- The **Companion app** never discovers `tailscale` via `which` or constructs ad-hoc daemon start pipelines; any new root capability must be exposed through `taildroid-ctl`.
- `runtime.conf` and `daemon.wanted` reserve explicit keys (`WAKE_MODE`, `wake-standby`) so the future **Wake Enhancer** integrates without breaking existing installations.
