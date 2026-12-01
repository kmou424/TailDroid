package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.LogLevel
import moe.kmou424.taildroid.ui.component.LogLine
import moe.kmou424.taildroid.ui.component.LogSeverityFilter
import moe.kmou424.taildroid.ui.component.LogSyntax
import moe.kmou424.taildroid.ui.theme.StatusTone

data class LogsUiState(
    val data: Map<LogSource, String>,
    val busy: Boolean,
    val available: Boolean,
    val source: LogSource = LogSource.Daemon,
    val filter: String = "",
    val severity: LogSeverityFilter = LogSeverityFilter.All,
    val wrapLines: Boolean = true,
) {
    val allLines: List<LogLine> = LogSyntax.parseLogLines(data[source].orEmpty())
    val warnCount: Int = allLines.count { it.level == LogLevel.Warn }
    val errorCount: Int = allLines.count { it.level == LogLevel.Error }
    private val query = filter.trim()
    val filteredLines: List<LogLine> =
        allLines.filter {
            val levelMatches =
                when (severity) {
                    LogSeverityFilter.All -> true
                    LogSeverityFilter.Warn -> it.level == LogLevel.Warn
                    LogSeverityFilter.Error -> it.level == LogLevel.Error
                }
            levelMatches && it.raw.contains(query, ignoreCase = true)
        }
    val shown: String = filteredLines.joinToString("\n") { it.raw }
    val hasActiveFilter: Boolean get() = filter.isNotBlank() || severity != LogSeverityFilter.All

    internal fun countFor(filter: LogSeverityFilter): Int =
        when (filter) {
            LogSeverityFilter.All -> allLines.size
            LogSeverityFilter.Warn -> warnCount
            LogSeverityFilter.Error -> errorCount
        }
}

@Composable
internal fun LogsUiState.consoleCountLabel(): String =
    if (hasActiveFilter) {
        stringResource(R.string.log_lines_matched, filteredLines.size, allLines.size)
    } else {
        stringResource(R.string.log_lines_total, allLines.size)
    }

data class LogsActions(
    val back: () -> Unit,
    val load: (LogSource) -> Unit,
    val copy: (String) -> Unit,
    val export: (String) -> Unit,
    val select: (LogSource) -> Unit = {},
    val search: (String) -> Unit = {},
    val copyLine: (Int, String) -> Unit = { _, _ -> },
    val selectSeverity: (LogSeverityFilter) -> Unit = {},
    val toggleWrap: () -> Unit = {},
)

internal val LogSeverityFilter.label: Int
    get() =
        when (this) {
            LogSeverityFilter.All -> R.string.log_level_all
            LogSeverityFilter.Warn -> R.string.log_level_warn
            LogSeverityFilter.Error -> R.string.log_level_error
        }

internal val LogSeverityFilter.tone: StatusTone?
    get() =
        when (this) {
            LogSeverityFilter.All -> null
            LogSeverityFilter.Warn -> StatusTone.WARNING
            LogSeverityFilter.Error -> StatusTone.ERROR
        }
