package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.LogConsoleHeader
import moe.kmou424.taildroid.ui.component.LogLineRow
import moe.kmou424.taildroid.ui.component.LogSeverityFilter
import moe.kmou424.taildroid.ui.component.LogSyntax
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.logControlStyle
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixOverflowMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSegments
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.rememberLogConsoleWidths
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.SearchBar as SuperSearchBar

@Composable
fun LogsMiuix(
    state: LogsUiState,
    actions: LogsActions,
) {
    val refresh = { if (state.available && !state.busy) actions.load(state.source) }
    val listState = rememberLazyListState()
    val horizontalScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val dark = LocalTaildroidDarkTheme.current
    val palette = LogSyntax.palette(LocalTaildroidColorMode.current, dark)
    val radius = 18.dp
    val gap = TaildroidDesignTokens.MiuixGutter
    val widths = rememberLogConsoleWidths(state.allLines.size, state.filteredLines, state.filter, palette, state.wrapLines)
    MiuixPageScaffold(
        stringResource(R.string.logs),
        back = actions.back,
        refresh = refresh.takeIf { state.available },
        refreshing = state.busy,
        itemSpacing = 0.dp,
        listState = listState,
        actions = {
            MiuixOverflowMenu(
                listOf(
                    PageAction(
                        stringResource(R.string.copy_logs),
                        MiuixTaildroidIcons.Copy,
                        state.shown.isNotBlank(),
                    ) { actions.copy(state.shown) },
                    PageAction(
                        stringResource(R.string.export_logs),
                        MiuixTaildroidIcons.Share,
                        state.shown.isNotBlank(),
                    ) { actions.export(state.shown) },
                    PageAction(
                        stringResource(R.string.refresh),
                        MiuixTaildroidIcons.Refresh,
                        state.available && !state.busy,
                        run = refresh,
                    ),
                ),
            )
        },
    ) {
        item {
            Column(Modifier.padding(bottom = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                MiuixSegments(
                    LogSource.entries.map { stringResource(if (it == LogSource.Daemon) R.string.daemon else R.string.service) },
                    state.source.ordinal,
                ) {
                    actions.select(LogSource.entries[it])
                }
                LogsSearchMiuix(state.filter, actions.search)
                FlowRow(
                    Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val colors = MiuixTheme.colorScheme
                    for (severity in LogSeverityFilter.entries) {
                        val selected = severity == state.severity
                        val tone = severity.tone?.let { TaildroidDesignTokens.colors(it, dark) }
                        val (background, foreground) =
                            when {
                                !selected -> colors.surfaceContainerHigh to colors.onSurface
                                tone != null -> Color(tone.background) to Color(tone.foreground)
                                else -> colors.primary to colors.onPrimary
                            }
                        Text(
                            stringResource(R.string.log_level_count, stringResource(severity.label), state.countFor(severity)),
                            modifier =
                                Modifier
                                    .clip(CircleShape)
                                    .background(background)
                                    .selectable(selected, role = Role.RadioButton) { actions.selectSeverity(severity) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            color = foreground,
                            style = logControlStyle,
                        )
                    }
                }
            }
        }
        if (state.filteredLines.isNotEmpty()) {
            item {
                val bottomAnchorIndex = 2 + state.filteredLines.size
                LogConsoleHeader(state.consoleCountLabel(), palette, radius) {
                    ConsoleButtonMiuix(
                        stringResource(if (state.wrapLines) R.string.log_wrap else R.string.log_no_wrap),
                        palette.base,
                        actions.toggleWrap,
                    )
                    ConsoleButtonMiuix(stringResource(R.string.log_jump_bottom), palette.base) {
                        scope.launch { listState.animateScrollToItem(bottomAnchorIndex) }
                    }
                }
            }
            itemsIndexed(state.filteredLines, key = { _, line -> line.number }) { index, line ->
                LogLineRow(
                    line,
                    state.filter,
                    palette,
                    widths,
                    if (index == state.filteredLines.lastIndex) radius else 0.dp,
                    state.wrapLines,
                    horizontalScroll,
                ) { actions.copyLine(line.number, line.raw) }
            }
            item(key = "console-bottom") {}
        } else {
            item {
                if (state.busy && state.allLines.isEmpty()) {
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) { Text(stringResource(R.string.loading)) }
                } else {
                    MiuixEmptyState(
                        MiuixTaildroidIcons.Terminal,
                        if (state.hasActiveFilter) R.string.empty_logs_filter else R.string.empty_logs,
                        if (state.hasActiveFilter) R.string.empty_logs_filter_hint else R.string.empty_logs_hint,
                    )
                }
            }
        }
    }
}

@Composable
private fun LogsSearchMiuix(
    query: String,
    search: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    SuperSearchBar(
        inputField = {
            InputField(
                query,
                search,
                { focus.clearFocus() },
                false,
                {},
                label = stringResource(R.string.filter_logs),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { search("") }) {
                            Icon(MiuixTaildroidIcons.Close, stringResource(R.string.clear_search))
                        }
                    }
                },
            )
        },
        onExpandedChange = {},
    ) {}
}

@Composable
private fun ConsoleButtonMiuix(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Text(
        label,
        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        color = color,
        style = logControlStyle,
    )
}
