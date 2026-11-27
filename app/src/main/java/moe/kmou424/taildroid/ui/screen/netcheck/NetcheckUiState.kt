package moe.kmou424.taildroid.ui.screen.netcheck

import kotlinx.serialization.json.JsonPrimitive
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Netcheck
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text

data class NetcheckUiState(
    val report: Netcheck?,
    val busy: Boolean,
    val available: Boolean,
) {
    val regions =
        report
            ?.regionLatency
            .orEmpty()
            .toList()
            .sortedBy { it.second }
    val maxLatency = regions.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    internal val emptyState: Pair<Int, Int>?
        get() =
            if (report != null) {
                null
            } else if (busy) {
                R.string.netcheck_running to R.string.netcheck_running_hint
            } else if (!available) {
                R.string.netcheck_unavailable to R.string.netcheck_unavailable_hint
            } else {
                R.string.netcheck_empty to R.string.netcheck_empty_hint
            }

    fun section() =
        report?.let {
            SettingSection(
                null,
                listOf(
                    SettingEntry.Value(text(R.string.udp), bool(it.udp)),
                    SettingEntry.Value(text(R.string.ipv4), bool(it.ipv4)),
                    SettingEntry.Value(text(R.string.ipv6), bool(it.ipv6)),
                    SettingEntry.Value(text(R.string.mapping_varies), bool(it.mappingVaries)),
                    SettingEntry.Value(text(R.string.hairpinning), bool(it.hairpinning)),
                    SettingEntry.Value(
                        text(R.string.home_derp),
                        if (it.preferredDerp ==
                            0
                        ) {
                            text(R.string.unknown)
                        } else {
                            text(R.string.region, it.preferredDerp)
                        },
                    ),
                ),
            )
        }

    private fun bool(value: Boolean?) =
        text(
            when (value) {
                true -> R.string.yes
                false -> R.string.no
                null -> R.string.unknown
            },
        )

    private fun bool(value: JsonPrimitive?) = bool(value?.content?.toBooleanStrictOrNull())
}

data class NetcheckActions(
    val back: () -> Unit,
    val run: () -> Unit,
)
