# Proposal: Structured `service.log` Rotation and Formatted Dual-Theme Log Viewer

Accepted: 2026-12-01
Interactive prototype: [`ui-prototype.html`](ui-prototype.html)
Governing design system: [`docs/standards/ui-design-system.md`](../../../standards/ui-design-system.md) & [`docs/design/ui-screens.md`](../../../design/ui-screens.md)

## Problem

1. **Stale, append-only `service.log` hides healthy boots behind old errors:** Unlike `tailscaled.log` (which rotates to `tailscaled.log.bak` on every daemon start), `ctl/src/supervise.rs` opens `/data/adb/taildroid/run/service.log` with `append(true)` and emits zero informational lifecycle lines during normal boots. Historical errors from earlier module versions (such as pre-`8965f53e` `logcat: Unexpected EOF!` output) persist indefinitely across upgrades and reboots, making healthy installs look broken in **Logs → Service**.
2. **Unformatted raw log dump in Companion `LogsScreen`:** Both `LogsMiuix` and `LogsMaterial` currently render the entire log text inside a single plain `SelectionContainer { Text(...) }` card with legacy `TextField`/`OutlinedTextField` filters—providing no line numbers, no severity/subsystem/IP syntax highlighting, no search-match highlighting, no line-wrap vs horizontal-scroll control, and no virtualization for large log tails.

## Proposal

### 1. Rust Supervisor Log Rotation & Structured Lifecycle Logging (`ctl/src/supervise.rs`)

- **Rotate on supervisor startup:** When `TAILDROID_SUPERVISE_STDIO != "1"`, rotate any existing `run/service.log` to `run/service.log.bak` (matching `tailscaled.log` rotation in `ctl/src/daemon.rs`) before creating a fresh `0o600` `run/service.log` and redirecting stdio.
- **Structured timestamped lifecycle lines:** Emit concise, zero-polling, Go-aligned local-or-UTC timestamped lines (`YYYY/MM/DD HH:MM:SS [INFO|WARN|ERROR] supervise: ...`) at meaningful state transitions only:
  - Supervisor start (`pid=... module=...`)
  - Boot wait result (`boot_completed observed` or `[WARN] boot completion was not observed; skipping automatic start`)
  - Initial auto-start decision (`auto-start disabled`, `module disabled or marked for removal; skipping automatic start`, or `auto-start starting tailscaled (pid=...)`)
  - `inotify` module toggle events (`disable created; stopping tailscaled`, `disable removed; starting tailscaled`, `inotify queue overflow; reconciling state`)
  - Clean signal termination (`received termination signal; exiting`)
- **Zero-polling guarantee (`ADR-0002`):** No timers, periodic heartbeats, or extra processes are added; logging happens strictly on existing lifecycle edges.

### 2. Zero-Dependency Formatted Log Viewer (`app/`)

Introduce a clean, toolkit-free log parsing & highlighting core paired with authentic **Miuix** and **Material 3 Expressive** renderers—with **zero third-party editor/highlighter dependencies**:

- **Shared Toolkit-Free Syntax Engine (`app/src/main/java/moe/kmou424/taildroid/ui/component/LogSyntax.kt`):**
  - Parses raw log text into indexed `LogLine(number: Int, raw: String, level: LogLevel)` preserving the **original 1-based line number** even after keyword or severity filtering.
  - Classifies `LogLevel` (`Normal`, `Info`, `Warn`, `Error`) across both `tailscaled.log` and structured `service.log` conventions (`[ERROR]`, `error:`, `failed`, `exit status`, `can't`, `Couldn't`; `[WARN]`, `Warning:`, `[RATELIMIT]`; `[INFO]`).
  - Tokenizes and highlights into deterministic `AnnotatedString` spans using WCAG AA (`>= 4.5:1`) verified `LogSyntaxPalette` tokens (registered in `TaildroidContrastTest.kt` across Light, Dark, and AMOLED):
    - Leading timestamps (`YYYY/MM/DD HH:MM:SS`)
    - Level & verbosity tags (`[INFO]`, `[WARN]`, `[ERROR]`, `[v1]`, `[v2]`, `[v JSON]`, `[RATELIMIT]`)
    - Subsystem prefixes (`control:`, `dns:`, `linuxfw:`, `magicsock:`, `wg:`, `netmap:`, `taildroid:`, `supervise:`, `Accept:`)
    - Network entities (IPv4, IPv6, CIDR, `ip:port`, short node keys like `[GO4MM]`, `[mkCtc]`)
    - Structured `key=value` pairs (`loggedIn=true`, `via=derp`, `pid=...`)
    - Active search-query matches highlighted with high-contrast amber fill.
- **Ergonomic Console Controls & Virtualized Rendering (`LogsUiState.kt`, `LogsScreen.kt`, `LogsMiuix.kt`, `LogsMaterial.kt`):**
  - Upgrade the filter box to native `SearchBar` (matching `Peers` and `SplitTunnel` in both Miuix and Material 3).
  - Add compact severity quick-filter pills (`All`, `Warn`, `Error`, displaying live match counts when > 0, zero middle dots `·`) plus an in-card console toolbar showing visible/total line count, a **Wrap / No-wrap** toggle (switching between soft-wrap and horizontal scroll for wide `iptables`/JSON lines), and a **Jump to bottom** button.
  - Render log rows with a **fixed right-aligned tabular-numeral (`tnum`) line-number gutter**, hairline vertical divider, subtle 2dp left severity bar and tinted row surface on `Warn`/`Error` rows, and tap-to-copy single line with Toast confirmation (`Copied line N` / `已复制第 N 行`).
  - Render rows virtually inside `LazyColumn` with stable keys (`line.number`) and `remember`-cached syntax highlights so 200–1000 line logs scroll smoothly.

### 3. Exact Component Mapping & Implementation Guardrails

| UI Slot | `UiMode.Miuix` (`LogsMiuix.kt`) | `UiMode.Material` (`LogsMaterial.kt`) | Mandatory Guardrails |
| --- | --- | --- | --- |
| **Scaffold & Source Switcher** | `MiuixPageScaffold` + `MiuixSegments` (`TabRowWithContour`) for `Daemon` / `Service` | `ExpressiveScaffold` + `ExpressiveSegments` (Connected Button Group) for `Daemon` / `Service` | Preserve pull-to-refresh and top-bar `More` (`Copy logs`, `Export logs`, `Refresh`). |
| **Search Filter** | `top.yukonga.miuix.kmp.basic.SearchBar` + `InputField` (matching `PeersMiuix`) | `androidx.compose.material3.SearchBar` + `SearchBarDefaults.InputField` (matching `PeersMaterial`) | Replace legacy `TextField` / `OutlinedTextField`. Trailing clear icon when query non-empty. |
| **Severity Filter Strip** | Compact horizontal `Row` of Miuix-styled pill chips (`All`, `Warn`, `Error`) | Compact horizontal `Row` of Material 3 `FilterChip`s (`All`, `Warn`, `Error`) | Show numeric counts without middle dots (`·`). `Warn`/`Error` chips tint with `StatusTone.WARNING` / `StatusTone.ERROR` when selected. |
| **Console Header & Body** | Recessed console container inside `Card(insideMargin = PaddingValues(0.dp))` with top toolbar (`visible / total lines`, `Wrap` toggle, `Jump to bottom`) + virtualized `LazyColumn` rows | Recessed `Surface(shape = RoundedCornerShape(20.dp), color = surfaceContainerLow)` with matching toolbar + virtualized `LazyColumn` rows | Line-number gutter right-aligned `tnum`, width scaled to digit count (`min 36.dp`), vertical hairline divider. No-wrap mode applies synchronized horizontal scroll across log lines so gutter stays pinned on the left! |
| **Line Tap Copy & Empty States** | Clicking a log row copies `line.raw` and fires `actions.copyLine(line.number, line.raw)` Toast; `MiuixEmptyState` for empty/no-match | Same click-to-copy Toast; `MaterialEmptyState` for empty/no-match | Copy/Export in top-bar `More` copies/exports currently filtered lines (preserving existing semantics). |

## Alternatives

- **Adopt `Sora Editor` (`io.github.Rosemoe.sora-editor`):** Rejected because it is a heavy Android `View`-based code editor adding significant APK size and breaking native Compose Miuix/Material 3 theming, scrolling, and AMOLED surfaces.
- **Adopt `Highlights` (`dev.snipme:highlights`):** Rejected because it targets programming languages rather than Go/`tailscaled` or `taildroid-ctl` log grammar, requiring custom rules anyway while adding a new third-party dependency.
- **Keep `service.log` append-only and truncate manually on upgrade:** Rejected because stale logs would continue accumulating across boots and fail to surface normal supervisor startup confirmation.

## Acceptance Criteria

- Booting or restarting `taildroid-ctl supervise` rotates previous `service.log` to `service.log.bak`, creates a fresh `0o600` `service.log`, writes structured timestamped lifecycle lines, and preserves zero-polling post-boot behavior (`cargo test` + live `emulator-5580` boot check).
- `LogsScreen` renders formatted, syntax-highlighted lines with preserved 1-based line numbers for both `Daemon` and `Service` across Miuix and Material 3 in Light, Dark, and AMOLED.
- Filtering by keyword or severity (`All` / `Warn` / `Error`) preserves original line numbers and highlights matched text; toggling Wrap / No-wrap switches cleanly with pinned line numbers; tapping a line copies it with Toast feedback.
- All `LogSyntaxPalette` token pairs pass `TaildroidContrastTest` (`>= 4.5:1`), `ToolkitIsolationTest` passes, zero middle dots (`·`) exist in `app/src/main/`, and `just verify release` + live `emulator-5580` verification pass.

## Checklist

- [x] Owner signs off on [`ui-prototype.html`](ui-prototype.html) and approves local commits
- [x] **Wave 1 (Parallel):**
  - [x] Slice A (`ctl/`): `service.log` rotation + structured timestamped lifecycle logging + Rust unit tests
  - [x] Slice B (`app/`): `LogSyntax.kt`, `LogSyntaxPalette` WCAG contrast tests, upgraded `LogsUiState` / `LogsScreen` / `LogsMiuix` / `LogsMaterial` + JVM unit tests
- [x] **Wave 2:** Two-pass review, `just verify release`, live `emulator-5580` verification, sync `docs/design/ui-screens.md` & `docs/README.md`, move proposal to `docs/proposals/implemented/`

## Result

Implemented on local `main` across `aea6294`, `d5ff844`, `b84c150`, `353873a`, and `0cee346` (alongside owner-requested Taildrop folder picker streamlining, received-file deletion, and synchronous/`--receiver-foreground` arrival notification hardening):

- **`ctl/` (`aea6294`, `0cee346`):** Rotates `run/service.log` to `service.log.bak` on supervisor startup (using `symlink_metadata` + `create_new(true)` `0o600` to guard against dangling symlinks) and emits zero-polling structured `YYYY/MM/DD HH:MM:SS [INFO|WARN|ERROR] supervise: ...` lifecycle lines at boot wait, module watch attach, auto-start, `inotify` `disable` toggle, overflow reconcile, and termination boundaries (`41/41` Rust tests pass).
- **`app/` (`d5ff844`, `353873a`, `0cee346`) & `tailscaled/` (`b84c150`):** Added zero-dependency `LogSyntax` + `LogConsole` virtualized formatted log viewer with pinned 1-based tabular line numbers, Light/Dark/AMOLED WCAG AA (`>= 4.5:1`) syntax palettes verified in `TaildroidContrastTest`, native `SearchBar`, `All`/`Warn`/`Error` severity chips, `Wrap`/`No wrap` synchronized horizontal scrolling, bottom anchor jump, and tap-to-copy line Toast; streamlined Taildrop `Save folder` to direct `OpenDocumentTree` tap + long-press `Reset default`, added confirmed canonical `mtime + size` verified file `Delete`, and upgraded `ACTION_TAILDROP_RECEIVED` to `--receiver-foreground` + synchronous `onReceive` `VISIBILITY_PRIVATE` notification delivery.
- **Verification:**
  - `ANDROID_HOME=/Users/kmou424/Android/sdk just verify release` exited `0` (`254.10s`): `dist/TailDroid-0.1.0.apk` (`15,583,011` bytes, `app 0.1.0 (91)`, `module 0.1.0 (1036)`), `41/41` Rust tests, `81/82` Python tests (`1` Linux-inotify skip on macOS), `ktlintCheck` clean, `226/226` JVM tests (`ToolkitIsolationTest`, `TaildroidContrastTest`, `LogSyntaxTest`, `ReceivedFilesTest`).
  - Live on-device E2E on `emulator-5580` (HyperOS 4 / Android 17 / KernelSU): verified stale `logcat: Unexpected EOF!` rotated cleanly to `service.log.bak` while fresh `service.log` logged 6 structured `[INFO] supervise:` lines; verified `Logs` (`Daemon` 300 lines / `Warn 18` / `Error 13` and `Service` 6 lines, `Wrap` ↔ `No wrap`, `Bottom`, tap-to-copy); verified `Taildrop` direct `PickActivity` tap, long-press `Reset default`, confirmed `Delete` removing `/sdcard/Download/Taildrop/e2e-delete-test.txt` from disk, synchronous foreground arrival notification (`flg=0x10400020`, `importance=4`, `category=msg`, `vis=PRIVATE`), and zero `AndroidRuntime` crashes.
- **Not checked on host/emulator:** `shellcheck` is not installed on macOS host; Material 3 live visual animation was verified via JVM `ToolkitIsolationTest` and `TaildroidContrastTest` while `emulator-5580` walked Miuix live.
