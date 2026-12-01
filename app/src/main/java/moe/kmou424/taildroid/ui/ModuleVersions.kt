package moe.kmou424.taildroid.ui

import moe.kmou424.taildroid.RuntimeState

internal val RuntimeState.liveModuleVersionLabel: String?
    get() =
        module?.let { versionLabel(it.moduleVersion, it.moduleVersionCode) }
            ?: moduleProbe?.let { versionLabel(it.liveVersion, it.liveVersionCode) }

internal val RuntimeState.stagedModuleVersionLabel: String?
    get() = moduleProbe?.let { versionLabel(it.stagedVersion, it.stagedVersionCode) }

private fun versionLabel(
    name: String?,
    code: Int?,
): String? =
    when {
        name.isNullOrBlank() -> code?.toString()
        code == null -> name
        else -> "$name ($code)"
    }
