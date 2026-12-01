package moe.kmou424.taildroid.ui.screen.splittunnel

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import java.util.Locale

data class InstalledApp(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
    val userId: Int = 0,
    val profileKind: AppProfileKind = AppProfileKind.Primary,
) {
    val storageKey: String get() = if (userId == 0) packageName else "$userId:$packageName"
}

enum class AppProfileKind(
    internal val label: Int? = null,
    internal val tone: StatusTone = StatusTone.NEUTRAL,
    internal val badge: String? = null,
) {
    Primary,
    DualApp(R.string.split_tunnel_profile_dual, StatusTone.WARNING, "2"),
    Work(R.string.split_tunnel_profile_work, StatusTone.INFO, "W"),
}

private val dualAppMarkers = listOf("xspace", "dual", "clone", "999", "分身", "双开")

internal fun appProfileKind(
    userId: Int,
    name: String,
): AppProfileKind =
    when {
        userId == 0 -> AppProfileKind.Primary
        userId == 999 || dualAppMarkers.any { name.contains(it, ignoreCase = true) } -> AppProfileKind.DualApp
        else -> AppProfileKind.Work
    }

enum class SplitTunnelMode(
    val value: String,
    val label: Int,
    val description: Int,
) {
    Off("off", R.string.split_tunnel_off, R.string.split_tunnel_off_description),
    Exclude("exclude", R.string.split_tunnel_exclude, R.string.split_tunnel_exclude_description),
    Include("include", R.string.split_tunnel_include, R.string.split_tunnel_include_description),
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
    val refreshing = runtime.refreshingApps
    val showPicker = runtime.module != null && supported && mode != SplitTunnelMode.Off
    val notice =
        when {
            unsupported -> R.string.split_tunnel_unsupported
            upgradeRequired -> R.string.split_tunnel_upgrade_required
            runtime.module == null -> R.string.split_tunnel_module_unavailable
            runtime.module.config.tunMode == "userspace" -> R.string.split_tunnel_userspace
            else -> R.string.split_tunnel_scope
        }
    val noticeTone = if (notice == R.string.split_tunnel_scope) StatusTone.INFO else StatusTone.WARNING
}

data class SplitTunnelActions(
    val back: () -> Unit,
    val setMode: (SplitTunnelMode) -> Unit,
    val setPackage: (String, Boolean) -> Unit,
    val refresh: () -> Unit,
    val showSystem: (Boolean) -> Unit = {},
)

@Composable
fun SplitTunnelScreen(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val profileLabels = remember(context) { profileSearchLabels(context) }
    val apps = state.runtime.installedApps
    val sorted = remember(apps, state.selected) { sortInstalledApps(apps.orEmpty(), state.selected) }
    val visible = remember(sorted, query, showSystem, profileLabels) { filterInstalledApps(sorted, query, showSystem, profileLabels) }
    val renderState = state.copy(showSystem = showSystem, visibleApps = visible)
    val callbacks = actions.copy(showSystem = { showSystem = it })
    when (LocalUiMode.current) {
        UiMode.Miuix -> SplitTunnelMiuix(renderState, callbacks, query, onQueryChange = { query = it })
        UiMode.Material -> SplitTunnelMaterial(renderState, callbacks, query, onQueryChange = { query = it })
    }
}

internal val splitPackagePattern = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$""")
internal const val MAX_SPLIT_USER_ID = 42_948

internal fun canonicalSplitPackage(entry: String): String? {
    val packageName = entry.substringAfter(':')
    if (!splitPackagePattern.matches(packageName)) return null
    if (':' !in entry) return packageName
    val prefix = entry.substringBefore(':')
    if (prefix.isEmpty() || prefix.any { it !in '0'..'9' } || (prefix.length > 1 && prefix.startsWith('0'))) return null
    val userId = prefix.toIntOrNull()?.takeIf { it in 0..MAX_SPLIT_USER_ID } ?: return null
    return if (userId == 0) packageName else "$userId:$packageName"
}

internal fun parseSplitPackages(value: String): Set<String> =
    value
        .split(',')
        .mapNotNull { canonicalSplitPackage(it.trim()) }
        .toSet()

internal fun formatSplitPackages(packages: Iterable<String>): String =
    packages.mapNotNull(::canonicalSplitPackage).toSortedSet().joinToString(",")

internal fun sortInstalledApps(
    apps: List<InstalledApp>,
    selected: Set<String>,
): List<InstalledApp> =
    apps.sortedWith(
        compareByDescending<InstalledApp> { it.storageKey in selected }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            .thenBy { it.packageName }
            .thenBy { it.userId },
    )

private fun profileSearchLabels(context: Context): Map<AppProfileKind, List<String>> {
    val resources =
        listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE).map { locale ->
            val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
            context.createConfigurationContext(configuration).resources
        }
    return AppProfileKind.entries.associateWith { profile ->
        profile.label?.let { label -> resources.map { it.getString(label) } }.orEmpty()
    }
}

internal fun filterInstalledApps(
    apps: List<InstalledApp>,
    query: String,
    showSystem: Boolean,
    profileLabels: Map<AppProfileKind, List<String>>,
): List<InstalledApp> {
    val term = query.trim()
    return apps.filter { app ->
        (showSystem || !app.isSystem) &&
            (
                app.label.contains(term, ignoreCase = true) ||
                    app.packageName.contains(term, ignoreCase = true) ||
                    app.uid.toString().contains(term) ||
                    profileLabels[app.profileKind].orEmpty().any { it.contains(term, ignoreCase = true) }
            )
    }
}

@Composable
internal fun InstalledAppIcon(packageName: String) {
    val pm = LocalContext.current.packageManager
    val size = 38.dp
    val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    val icon by produceState<ImageBitmap?>(null, pm, packageName, pixels) {
        value =
            withContext(Dispatchers.IO) {
                val drawable =
                    try {
                        pm.getApplicationIcon(packageName)
                    } catch (_: PackageManager.NameNotFoundException) {
                        pm.defaultActivityIcon
                    }
                drawable.toBitmap(pixels, pixels).asImageBitmap()
            }
    }
    Box(Modifier.size(size)) {
        icon?.let { Image(it, contentDescription = null) }
    }
}

@Composable
internal fun ProfileAppIcon(
    app: InstalledApp,
    marker: @Composable (String, Color) -> Unit,
) {
    Box {
        InstalledAppIcon(app.packageName)
        app.profileKind.badge?.let { badge ->
            val colors = TaildroidDesignTokens.colors(app.profileKind.tone, LocalTaildroidDarkTheme.current)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .background(Color(colors.background), CircleShape)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) { marker(badge, Color(colors.foreground)) }
        }
    }
}

@Composable
internal fun SplitTunnelNotice(
    state: SplitTunnelUiState,
    icon: @Composable (Color) -> Unit,
    content: @Composable (String, Color) -> Unit,
) {
    val colors = TaildroidDesignTokens.colors(state.noticeTone, LocalTaildroidDarkTheme.current)
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(colors.background), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val foreground = Color(colors.foreground)
        icon(foreground)
        Box(Modifier.weight(1f)) { content(stringResource(state.notice), foreground) }
    }
}

internal fun SplitTunnelUiState.emptyPickerMessage() =
    if (runtime.installedApps == null) {
        if (refreshing) R.string.loading else R.string.split_tunnel_apps_unavailable
    } else {
        R.string.split_tunnel_no_apps
    }

internal fun SplitTunnelUiState.emptyPickerHint() =
    when {
        runtime.installedApps != null -> R.string.split_tunnel_no_apps_hint
        refreshing -> R.string.split_tunnel_apps_loading_hint
        else -> R.string.split_tunnel_apps_unavailable_hint
    }
