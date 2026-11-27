package moe.kmou424.taildroid.ui.screen.subnets

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text

data class SubnetsUiState(
    val prefs: TailscalePreferences?,
    val busy: Boolean,
    val editing: Boolean = false,
) {
    private val routes = prefs?.advertiseRoutes.orEmpty().filterNot { it == "0.0.0.0/0" || it == "::/0" }
    internal val emptyState: Pair<Int, Int>?
        get() =
            when {
                prefs == null && busy -> R.string.loading to R.string.subnet_routes_loading_hint
                prefs == null -> R.string.unavailable to R.string.subnet_routes_unavailable_hint
                routes.isEmpty() -> R.string.empty_subnets to R.string.empty_subnets_hint
                else -> null
            }

    fun section(actions: SubnetsActions) =
        SettingSection(
            null,
            listOf(
                SettingEntry.Toggle(text(R.string.accept_routes), prefs?.acceptRoutes == true, prefs != null && !busy) {
                    actions.set(TailscaleOptions(acceptRoutes = it))
                },
                SettingEntry.Link(
                    text(R.string.advertise_routes),
                    routes.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let(::text),
                ) { if (prefs != null && !busy) actions.edit() },
            ),
        )

    fun request(actions: SubnetsActions) =
        EditRequest(text(R.string.advertise_routes), routes.joinToString(", "), text(R.string.cidr_hint)) { input ->
            val defaults = prefs?.advertiseRoutes.orEmpty().filter { it == "0.0.0.0/0" || it == "::/0" }
            val cidrs = input.split(',').map(String::trim).filter(String::isNotEmpty)
            actions.set(TailscaleOptions(advertiseRoutes = (defaults + cidrs).distinct().joinToString(",")))
        }
}

data class SubnetsActions(
    val back: () -> Unit,
    val set: (TailscaleOptions) -> Unit,
    val edit: () -> Unit = {},
    val dismiss: () -> Unit = {},
)
