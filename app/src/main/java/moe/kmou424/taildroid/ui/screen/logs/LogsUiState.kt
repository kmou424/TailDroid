package moe.kmou424.taildroid.ui.screen.logs

import moe.kmou424.taildroid.core.LogSource

data class LogsUiState(
    val data: Map<LogSource, String>,
    val busy: Boolean,
    val available: Boolean,
    val source: LogSource = LogSource.Daemon,
    val filter: String = "",
) {
    val shown =
        data[source]
            .orEmpty()
            .lineSequence()
            .filter { it.contains(filter, ignoreCase = true) }
            .joinToString("\n")
}

data class LogsActions(
    val back: () -> Unit,
    val load: (LogSource) -> Unit,
    val copy: (String) -> Unit,
    val export: (String) -> Unit,
    val select: (LogSource) -> Unit = {},
    val search: (String) -> Unit = {},
)
