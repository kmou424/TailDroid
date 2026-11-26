# Build a clean-room Companion app with KernelSU-style dual Miuix and Material 3 Expressive UI modes

Originating proposal: `2026-11-27-taildroid-initial-architecture`

The **Companion app** (`TailDroid`, `moe.kmou424.taildroid`) is implemented clean-room under `PolyForm-Noncommercial-1.0.0` (with `NOTICE` carrying the required author notice), with zero code or assets copied from `AGPL-3.0` or `GPL-3.0` projects. Its UI architecture uses a three-layer `UiMode` dispatch pattern (`UiMode.Miuix` | `UiMode.Material` via `LocalUiMode`): shared domain/ViewModel logic producing immutable `<Feature>UiState` + `<Feature>Actions` (zero UI-toolkit imports), shared `AppThemeSettings` and WCAG-verified `TaildroidDesignTokens`, and thin `<Feature>Screen` dispatchers routing to authentic `<Feature>Miuix` (HyperOS Miuix glass/squircle/preference) and `<Feature>Material` (Material 3 Expressive `MaterialExpressiveTheme`, `SegmentedList`, `TonalCard`, `ShortNavigationBar`) renderers switchable live at runtime.

## Reason

A clean-room implementation keeps `TailDroid`'s licensing unified under `PolyForm-Noncommercial-1.0.0` without copyleft conflicts with its non-commercial requirement. Dispatching per-screen renderers over a single immutable `UiState` + `Actions` contract gives both HyperOS and stock Android users an uncompromised native design system without duplicating business logic or flattening either visual language behind lowest-common-denominator wrapper widgets.

## Refused alternatives

- Forking `ArchChen1/Magisk-Tailscaled-GUI` is not used because `AGPL-3.0` forbids adding non-commercial restrictions and couples screens tightly to a single UI toolkit.
- Wrapping both Miuix and Material 3 Expressive inside a single generic widget kit is not used because Material 3 Expressive's grouped segmented lists, tonal surfaces, and motion schemes do not map cleanly onto Miuix's glass backdrop and squircle preference hierarchy without visual compromise.
- Mixing Miuix and Material 3 widgets on the same screen is not used because mismatched elevation, corner geometry, blur sampling, and navigation chrome degrade visual coherence.

## Consequences

- Every new Companion app screen defines `<Feature>UiState` + `<Feature>Actions` once, wires ViewModel/navigation in `<Feature>Screen`, and provides parity implementations in `<Feature>Miuix` and `<Feature>Material`.
- Release builds must pass automated WCAG contrast tests, `ktlintCheck`, and `verifyRuntimeDependencies` while keeping both UI toolkits R8-shrunk to `arm64-v8a` and `en`/`zh` locales.
