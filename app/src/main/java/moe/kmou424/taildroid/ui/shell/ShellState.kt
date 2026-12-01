package moe.kmou424.taildroid.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.ui.screen.about.Notice
import moe.kmou424.taildroid.ui.screen.settings.SettingsPage

internal data class Route(
    val kind: Kind,
    val value: String = "",
) {
    enum class Kind { Home, Detail, Settings, License }

    companion object {
        val Home = Route(Kind.Home)

        val CoreSettings = Route(Kind.Settings, SettingsPage.CoreSettings.name)

        fun detail(id: String) = Route(Kind.Detail, id)

        fun settings(page: SettingsPage) = if (page == SettingsPage.CoreSettings) CoreSettings else Route(Kind.Settings, page.name)

        fun license(notice: Notice) = Route(Kind.License, notice.name)
    }
}

internal class ShellState(
    tab: Int = 0,
    routes: List<Route> = listOf(Route.Home),
) {
    var tab by mutableIntStateOf(tab)
    val stack = mutableStateListOf(*routes.toTypedArray())

    fun push(route: Route) {
        if (stack.last() != route) stack.add(route)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun restore(routes: List<Route>) {
        if (routes.isNotEmpty() && stack != routes) {
            stack.clear()
            stack.addAll(routes)
        }
    }
}

@Composable
internal fun rememberShellState(): ShellState =
    rememberSaveable(
        saver =
            listSaver(
                save = { state -> listOf(state.tab.toString()) + state.stack.flatMap { listOf(it.kind.name, it.value) } },
                restore = { saved ->
                    ShellState(saved.first().toInt(), saved.drop(1).chunked(2).map { Route(Route.Kind.valueOf(it[0]), it[1]) })
                },
            ),
    ) { ShellState() }
