# Third-Party Notices

`TailDroid` builds upon and bundles or interacts with the following third-party open-source projects. Each component remains subject to its respective license.

## Upstream Runtime & Port Dependencies

- **Tailscale (`tailscale.com`)**
  - License: BSD-3-Clause
  - Source: <https://github.com/tailscale/tailscale>
  - Note: Built from pinned upstream source with topical Android patches in `tailscaled/`.

- **anet (`github.com/wlynxg/anet`, Android fork `github.com/BieHDC/anet`)**
  - License: MIT
  - Source: <https://github.com/wlynxg/anet> / <https://github.com/BieHDC/anet>
  - Note: Used for Android netlink interface enumeration in the `tailscaled` build.

## Companion App Dependencies

- **Miuix (`top.yukonga.miuix.kmp`)**
  - License: Apache-2.0
  - Source: <https://github.com/compose-miuix-ui/miuix>

- **Jetpack Compose & AndroidX / Material 3**
  - License: Apache-2.0
  - Source: <https://source.android.com/>

- **MaterialKolor (`com.materialkolor`)**
  - License: MIT
  - Source: <https://github.com/jordond/MaterialKolor>

- **libsu (`com.github.topjohnwu.libsu`)**
  - License: Apache-2.0
  - Source: <https://github.com/topjohnwu/libsu>

- **kotlinx.serialization & Kotlin Standard Library**
  - License: Apache-2.0
  - Source: <https://github.com/Kotlin/kotlinx.serialization>

## Acknowledgements (Non-Code Functional & Architectural Inspiration)

- **`ArchChen1/Magisk-Tailscaled-GUI`** — Functional feature inspiration for Android root Tailscale management workflows (no source code or assets copied).
- **`tiann/KernelSU`** — Architectural reference for runtime-switchable dual Miuix / Material 3 UI mode organization (no source code or assets copied).
