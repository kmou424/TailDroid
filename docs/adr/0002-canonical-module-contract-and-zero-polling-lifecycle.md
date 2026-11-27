# Use a canonical Root module contract with zero-polling supervision

Originating proposal: `2026-11-27-taildroid-initial-architecture`

The **Root module** owns `/data/adb/modules/taildroid` (packaged module files) and `/data/adb/taildroid/` (persistent `runtime.conf`, `state/tailscaled.state`, `run/tailscaled.sock`, `run/daemon.wanted`, logs). The **Companion app** controls the Root module through `/data/adb/modules/taildroid/bin/taildroid-ctl`, a statically linked AArch64 Rust binary. Tailscale commands use the explicit `--socket=/data/adb/taildroid/run/tailscaled.sock` argument.

At boot, the minimal `service.sh` wrapper resolves the module directory and uses `exec` to enter `taildroid-ctl supervise`. The supervisor holds an exclusive `flock`, uses logcat activity to trigger checks of `sys.boot_completed`, and watches the module directory for `disable` changes in-process with Linux `inotify_init1` and blocking `poll`. Idle supervision is event-driven.

Taildrop auto-receive runs inside `tailscaled` in `DirectFileMode`. `taildroid-ctl` passes the destination through `TAILDROID_TAILDROP_DIR` at daemon start. Files are saved on arrival with zero background receiver processes or periodic polling.

## Reason

Implicit `PATH` discovery and scattered shell wrappers cause silent failures across KernelSU, Magisk, and APatch environments. Periodic shell `sleep` loops wake the Android Application Processor unnecessarily and undermine deep-sleep goals for future standby work.

## Refused alternatives

- Copying `service.sh` into `/data/adb/service.d/` is not used because root managers toggle scripts there by truncating them, leaving silent boot failures.
- Running periodic `keepalive.sh`, update pollers, or background Taildrop polling daemons is not used because they cause avoidable CPU wakeups and complicate shutdown semantics.
- Parsing `runtime.conf` by sourcing it as shell code is not used because unvalidated shell sourcing creates root command-injection risk.

## Consequences

- The **Companion app** never discovers `tailscale` via `which` or constructs ad-hoc daemon start pipelines; any new root capability must be exposed through `taildroid-ctl`.
- `runtime.conf` and `daemon.wanted` reserve explicit keys (`WAKE_MODE`, `wake-standby`) so the future **Wake Enhancer** integrates without breaking existing installations.
