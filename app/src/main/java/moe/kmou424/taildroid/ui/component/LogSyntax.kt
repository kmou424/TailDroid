package moe.kmou424.taildroid.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import moe.kmou424.taildroid.ui.theme.ColorMode

enum class LogLevel { Normal, Info, Warn, Error }

enum class LogSeverityFilter { All, Warn, Error }

data class LogLine(
    val number: Int,
    val raw: String,
    val level: LogLevel,
)

data class LogSyntaxPalette(
    val consoleBg: Color,
    val gutterBg: Color,
    val divider: Color,
    val rowWarnBg: Color,
    val rowErrorBg: Color,
    val warnBar: Color,
    val errorBar: Color,
    val base: Color,
    val lineNo: Color,
    val timestamp: Color,
    val subsystem: Color,
    val info: Color,
    val verbose: Color,
    val warn: Color,
    val error: Color,
    val network: Color,
    val key: Color,
    val string: Color,
    val matchBg: Color,
    val matchFg: Color,
)

object LogSyntax {
    private val light =
        LogSyntaxPalette(
            consoleBg = Color(0xFFFFFFFF),
            gutterBg = Color(0xFFF7F8FA),
            divider = Color(0x14111318),
            rowWarnBg = Color(0xFFFFF8EC),
            rowErrorBg = Color(0xFFFFF5F4),
            warnBar = Color(0xFFD97706),
            errorBar = Color(0xFFDC2626),
            base = Color(0xFF181C24),
            lineNo = Color(0xFF5A6475),
            timestamp = Color(0xFF525D70),
            subsystem = Color(0xFF1D4ED8),
            info = Color(0xFF0E6B38),
            verbose = Color(0xFF4F46E5),
            warn = Color(0xFF9A4200),
            error = Color(0xFFB4141F),
            network = Color(0xFF0C6478),
            key = Color(0xFF6D28D9),
            string = Color(0xFF0F664A),
            matchBg = Color(0xFFFDE08D),
            matchFg = Color(0xFF3B2000),
        )
    private val dark =
        LogSyntaxPalette(
            consoleBg = Color(0xFF1D1F26),
            gutterBg = Color(0xFF232630),
            divider = Color(0x17FFFFFF),
            rowWarnBg = Color(0xFF2E2313),
            rowErrorBg = Color(0xFF2F1A1D),
            warnBar = Color(0xFFF59E0B),
            errorBar = Color(0xFFF87171),
            base = Color(0xFFE6EAF2),
            lineNo = Color(0xFF98A2B8),
            timestamp = Color(0xFF9BA5BB),
            subsystem = Color(0xFF82B1FF),
            info = Color(0xFF6EE7A8),
            verbose = Color(0xFFB4A7FF),
            warn = Color(0xFFFFC773),
            error = Color(0xFFFF9B93),
            network = Color(0xFF67E2F0),
            key = Color(0xFFD6A8FF),
            string = Color(0xFF7CE8B9),
            matchBg = Color(0xFFF5C451),
            matchFg = Color(0xFF1B1200),
        )
    private val amoled =
        dark.copy(
            consoleBg = Color(0xFF14151A),
            gutterBg = Color(0xFF1A1C23),
            rowWarnBg = Color(0xFF241B0E),
            rowErrorBg = Color(0xFF261316),
            base = Color(0xFFEDF0F7),
            lineNo = Color(0xFF949EB5),
            timestamp = Color(0xFF96A0B8),
        )

    private val errors = Regex("""\[ERROR\]|exit status [1-9]|Couldn't|can't|\bfailed\b|\bfatal\b|error:""", RegexOption.IGNORE_CASE)
    private val warnings = Regex("""\[WARN\]|\[RATELIMIT\]|\bWarning:|unavailable:""", RegexOption.IGNORE_CASE)
    private const val IPV4 = """\d{1,3}(?:\.\d{1,3}){3}"""
    private const val IPV6 = """[0-9a-f]{0,4}(?::[0-9a-f]{0,4}){2,8}(?:$IPV4)?"""
    private const val QUOTED = """"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'"""
    private val tokens =
        Regex(
            """(^\d{4}/\d{2}/\d{2}\s+\d{2}:\d{2}:\d{2})""" +
                """|(\[ERROR\]|\[WARN\]|\[INFO\]|\[RATELIMIT\]|\[v[12]\]|\[v JSON\])""" +
                """|(\b(?:control|dns|linuxfw|magicsock|wg|wgengine|netmap|taildroid|supervise|split_tunnel|Accept|""" +
                """controlhttp|mapRoutine|authReconfig):)""" +
                """|(\[[A-Za-z0-9]{4,8}\]|\[$IPV6\]:\d{1,5}\b|(?<![\w:])(?:$IPV4(?:/\d{1,2}|:\d{1,5})?""" +
                """|$IPV6(?:/\d{1,3})?)(?![\w:]|\.\d))""" +
                """|(\b[a-z_]\w*)=($QUOTED|\[$IPV6\]:\d{1,5}|[^\s,;)\]]+)""" +
                """|($QUOTED)|(\b(?:exit status \d+|failed|Couldn't|can't|unavailable)\b)""",
            RegexOption.IGNORE_CASE,
        )

    fun palette(
        colorMode: ColorMode,
        isDark: Boolean,
    ): LogSyntaxPalette =
        when {
            colorMode == ColorMode.Amoled -> amoled
            isDark -> dark
            else -> light
        }

    fun parseLogLines(raw: String): List<LogLine> =
        if (raw.isBlank()) {
            emptyList()
        } else {
            raw.replace("\r\n", "\n").trimEnd('\n').split('\n').mapIndexed { index, line ->
                LogLine(index + 1, line, classifyLevel(line))
            }
        }

    fun classifyLevel(line: String): LogLevel =
        when {
            errors.containsMatchIn(line) -> LogLevel.Error
            warnings.containsMatchIn(line) -> LogLevel.Warn
            "[INFO]" in line -> LogLevel.Info
            else -> LogLevel.Normal
        }

    fun highlightLogLine(
        raw: String,
        query: String,
        palette: LogSyntaxPalette,
    ): AnnotatedString =
        buildAnnotatedString {
            append(raw)

            fun color(
                group: MatchGroup?,
                ink: Color,
            ) {
                if (group != null) addStyle(SpanStyle(color = ink), group.range.first, group.range.last + 1)
            }
            for (token in tokens.findAll(raw)) {
                val groups = token.groups
                color(groups[1], palette.timestamp)
                groups[2]?.let { group ->
                    val ink =
                        when (group.value.uppercase()) {
                            "[ERROR]" -> palette.error
                            "[WARN]", "[RATELIMIT]" -> palette.warn
                            "[INFO]" -> palette.info
                            else -> palette.verbose
                        }
                    color(group, ink)
                }
                color(groups[3], palette.subsystem)
                color(groups[4], palette.network)
                color(groups[5], palette.key)
                groups[6]?.let { color(it, if (it.value.startsWith('"') || it.value.startsWith('\'')) palette.string else palette.network) }
                color(groups[7], palette.string)
                color(groups[8], palette.error)
            }
            val needle = query.trim()
            if (needle.isNotEmpty()) {
                val match = SpanStyle(background = palette.matchBg, color = palette.matchFg, fontWeight = FontWeight.SemiBold)
                var start = raw.indexOf(needle, ignoreCase = true)
                while (start >= 0) {
                    val end = start + needle.length
                    addStyle(match, start, end)
                    start = raw.indexOf(needle, startIndex = end, ignoreCase = true)
                }
            }
        }
}
