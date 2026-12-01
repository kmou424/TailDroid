package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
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
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSegments
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialOverflowMenu
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.rememberLogConsoleWidths
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsMaterial(
    state: LogsUiState,
    actions: LogsActions,
) {
    val refresh = { if (state.available && !state.busy) actions.load(state.source) }
    val listState = rememberLazyListState()
    val horizontalScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val dark = LocalTaildroidDarkTheme.current
    val palette = LogSyntax.palette(LocalTaildroidColorMode.current, dark)
    val radius = 20.dp
    val gap = TaildroidDesignTokens.MaterialSectionGap
    val widths = rememberLogConsoleWidths(state.allLines.size, state.filteredLines, state.filter, palette, state.wrapLines)
    ExpressiveScaffold(
        stringResource(R.string.logs),
        back = actions.back,
        refresh = refresh.takeIf { state.available },
        refreshing = state.busy,
        itemSpacing = 0.dp,
        listState = listState,
        actions = {
            MaterialOverflowMenu(
                listOf(
                    PageAction(
                        stringResource(R.string.copy_logs),
                        Icons.Rounded.ContentCopy,
                        state.shown.isNotBlank(),
                    ) { actions.copy(state.shown) },
                    PageAction(
                        stringResource(R.string.export_logs),
                        Icons.Rounded.Share,
                        state.shown.isNotBlank(),
                    ) { actions.export(state.shown) },
                    PageAction(stringResource(R.string.refresh), Icons.Rounded.Refresh, state.available && !state.busy, run = refresh),
                ),
            )
        },
    ) {
        item {
            Column(Modifier.padding(bottom = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                ExpressiveSegments(
                    LogSource.entries.map { stringResource(if (it == LogSource.Daemon) R.string.daemon else R.string.service) },
                    state.source.ordinal,
                ) {
                    actions.select(LogSource.entries[it])
                }
                LogsSearchMaterial(state.filter, actions.search)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (severity in LogSeverityFilter.entries) {
                        val tone = severity.tone?.let { TaildroidDesignTokens.colors(it, dark) }
                        FilterChip(
                            selected = severity == state.severity,
                            onClick = { actions.selectSeverity(severity) },
                            label = {
                                Text(
                                    stringResource(R.string.log_level_count, stringResource(severity.label), state.countFor(severity)),
                                    style = logControlStyle,
                                )
                            },
                            colors =
                                if (tone == null) {
                                    FilterChipDefaults.filterChipColors()
                                } else {
                                    FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(tone.background),
                                        selectedLabelColor = Color(tone.foreground),
                                    )
                                },
                        )
                    }
                }
            }
        }
        if (state.filteredLines.isNotEmpty()) {
            item {
                val bottomAnchorIndex = 2 + state.filteredLines.size
                LogConsoleHeader(state.consoleCountLabel(), palette, radius) {
                    TextButton(onClick = actions.toggleWrap) {
                        Text(stringResource(if (state.wrapLines) R.string.log_wrap else R.string.log_no_wrap), color = palette.base)
                    }
                    TextButton(onClick = { scope.launch { listState.animateScrollToItem(bottomAnchorIndex) } }) {
                        Text(stringResource(R.string.log_jump_bottom), color = palette.base)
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
                    TonalCard { Text(stringResource(R.string.loading)) }
                } else {
                    MaterialEmptyState(
                        Icons.Rounded.Terminal,
                        if (state.hasActiveFilter) R.string.empty_logs_filter else R.string.empty_logs,
                        if (state.hasActiveFilter) R.string.empty_logs_filter_hint else R.string.empty_logs_hint,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogsSearchMaterial(
    query: String,
    search: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    SearchBar(
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = search,
                onSearch = { focus.clearFocus() },
                expanded = false,
                onExpandedChange = {},
                placeholder = { Text(stringResource(R.string.filter_logs)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { search("") }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        expanded = false,
        onExpandedChange = {},
    ) {}
}
