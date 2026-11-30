package moe.kmou424.taildroid.ui.screen.splittunnel

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode

data class InstalledApp(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
)

enum class SplitTunnelMode(
    val value: String,
    val label: Int,
) {
    Off("off", R.string.split_tunnel_off),
    Exclude("exclude", R.string.split_tunnel_exclude),
    Include("include", R.string.split_tunnel_include),
    ;

    companion object {
        fun fromConfig(value: String?) = entries.firstOrNull { it.value == value } ?: Off
    }
}

data class SplitTunnelUiState(
    val runtime: RuntimeState,
    val showSystem: Boolean = false,
    val visibleApps: List<InstalledApp> = emptyList(),
) {
    val mode = SplitTunnelMode.fromConfig(runtime.module?.config?.appSplitMode)
    val selected = parseSplitPackages(runtime.module?.config?.appSplitPackages ?: "")
    val capability = runtime.module?.capabilities?.uidSplitTunnel
    val supported = capability == true
    val unsupported = runtime.module != null && capability == false
    val upgradeRequired = runtime.module != null && capability == null
    val enabled = runtime.module != null && supported && !runtime.busy
    val showPicker = runtime.module != null && supported && mode != SplitTunnelMode.Off
    val notice =
        when {
            unsupported -> R.string.split_tunnel_unsupported
            upgradeRequired -> R.string.split_tunnel_upgrade_required
            runtime.module == null -> R.string.split_tunnel_module_unavailable
            else -> R.string.split_tunnel_scope
        }
    val noticeTone = if (notice == R.string.split_tunnel_scope) StatusTone.INFO else StatusTone.WARNING
}

data class SplitTunnelActions(
    val back: () -> Unit,
    val setMode: (SplitTunnelMode) -> Unit,
    val setPackage: (String, Boolean) -> Unit,
    val showSystem: (Boolean) -> Unit = {},
)

@Composable
fun SplitTunnelScreen(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
) {
    val search = rememberTextFieldState()
    val query = search.text.toString()
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val apps = state.runtime.installedApps
    val sorted = remember(apps, state.selected) { sortInstalledApps(apps.orEmpty(), state.selected) }
    val visible = remember(sorted, query, showSystem) { filterInstalledApps(sorted, query, showSystem) }
    val renderState = state.copy(showSystem = showSystem, visibleApps = visible)
    val callbacks = actions.copy(showSystem = { showSystem = it })
    when (LocalUiMode.current) {
        UiMode.Miuix -> SplitTunnelMiuix(renderState, callbacks, search)
        UiMode.Material -> SplitTunnelMaterial(renderState, callbacks, search)
    }
}

internal val splitPackagePattern = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$""")

internal fun parseSplitPackages(value: String): Set<String> =
    value
        .split(',')
        .map(String::trim)
        .filter(splitPackagePattern::matches)
        .toSet()

internal fun formatSplitPackages(packages: Iterable<String>): String =
    packages.filter(splitPackagePattern::matches).toSortedSet().joinToString(",")

internal fun sortInstalledApps(
    apps: List<InstalledApp>,
    selected: Set<String>,
): List<InstalledApp> =
    apps.sortedWith(
        compareByDescending<InstalledApp> { it.packageName in selected }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            .thenBy { it.packageName },
    )

internal fun filterInstalledApps(
    apps: List<InstalledApp>,
    query: String,
    showSystem: Boolean,
): List<InstalledApp> {
    val term = query.trim()
    return apps.filter { (showSystem || !it.isSystem) && (it.label.contains(term, true) || it.packageName.contains(term, true)) }
}

@Composable
internal fun InstalledAppIcon(packageName: String) {
    val pm = LocalContext.current.packageManager
    val size = 32.dp
    val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    val icon by produceState<ImageBitmap?>(null, pm, packageName, pixels) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { pm.getApplicationIcon(packageName).toBitmap(pixels, pixels).asImageBitmap() }.getOrNull()
            }
    }
    Box(Modifier.size(size)) {
        icon?.let { Image(it, contentDescription = null) }
    }
}

@Composable
internal fun SplitTunnelNotice(
    state: SplitTunnelUiState,
    content: @Composable (String, Color) -> Unit,
) {
    val colors = TaildroidDesignTokens.colors(state.noticeTone, LocalTaildroidDarkTheme.current)
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color(colors.background), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        content(stringResource(state.notice), Color(colors.foreground))
    }
}

internal fun SplitTunnelUiState.emptyPickerMessage() =
    if (runtime.installedApps == null) {
        if (runtime.busy) R.string.loading else R.string.split_tunnel_apps_unavailable
    } else {
        R.string.split_tunnel_no_apps
    }
