package moe.kmou424.taildroid.ui.component

import androidx.compose.ui.text.font.FontWeight
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.screen.logs.LogsUiState
import moe.kmou424.taildroid.ui.theme.ColorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSyntaxTest {
    private val palette = LogSyntax.palette(ColorMode.Light, isDark = false)

    @Test
    fun parsesCrLfAndPreservesInteriorBlankLinesAndOriginalNumbers() {
        assertTrue(LogSyntax.parseLogLines(" \t\r\n\n").isEmpty())
        assertEquals(
            listOf(
                LogLine(1, "[INFO] started ", LogLevel.Info),
                LogLine(2, "", LogLevel.Normal),
                LogLine(3, "[WARN] retrying", LogLevel.Warn),
            ),
            LogSyntax.parseLogLines("[INFO] started \r\n\r\n[WARN] retrying\r\n\n"),
        )
    }

    @Test
    fun classifiesWithErrorThenWarningThenInfoPrecedence() {
        for (line in listOf("[error]", "exit status 12", "Couldn't", "CAN'T", "FAILED", "Fatal", "ERROR:", "[WARN] failed")) {
            assertEquals(line, LogLevel.Error, LogSyntax.classifyLevel(line))
        }
        for (line in listOf("[warn]", "[RATELIMIT]", "Warning: retry", "unavailable:", "[INFO] Warning: retry")) {
            assertEquals(line, LogLevel.Warn, LogSyntax.classifyLevel(line))
        }
        assertEquals(LogLevel.Info, LogSyntax.classifyLevel("[INFO] started"))
        assertEquals(LogLevel.Normal, LogSyntax.classifyLevel("[info] exit status 0; unfailed"))
    }

    @Test
    fun highlightsLogTokensWithoutChangingTheText() {
        val raw =
            """2026/12/01 12:21:05 [INFO] [WARN] [ERROR] [RATELIMIT] [v1] [v2] [v JSON] controlhttp: [GO4MM] """ +
                """100.64.0.1:41641 10.0.0.0/8 fd7a:115c:a1e0::/48 ::1 [fd7a::1]:443 ::ffff:192.0.2.1 """ +
                """loggedIn=true note="my \"quoted\" text" 'target' exit status 12 failed Couldn't can't unavailable"""
        val result = LogSyntax.highlightLogLine(raw, " ", palette)
        assertEquals(raw, result.text)
        val actual = result.spanStyles.associate { raw.substring(it.start, it.end) to it.item.color }
        assertEquals(
            mapOf(
                "2026/12/01 12:21:05" to palette.timestamp,
                "[INFO]" to palette.info,
                "[WARN]" to palette.warn,
                "[ERROR]" to palette.error,
                "[RATELIMIT]" to palette.warn,
                "[v1]" to palette.verbose,
                "[v2]" to palette.verbose,
                "[v JSON]" to palette.verbose,
                "controlhttp:" to palette.subsystem,
                "[GO4MM]" to palette.network,
                "100.64.0.1:41641" to palette.network,
                "10.0.0.0/8" to palette.network,
                "fd7a:115c:a1e0::/48" to palette.network,
                "::1" to palette.network,
                "[fd7a::1]:443" to palette.network,
                "::ffff:192.0.2.1" to palette.network,
                "loggedIn" to palette.key,
                "true" to palette.network,
                "note" to palette.key,
                """"my \"quoted\" text"""" to palette.string,
                "'target'" to palette.string,
                "exit status 12" to palette.error,
                "failed" to palette.error,
                "Couldn't" to palette.error,
                "can't" to palette.error,
                "unavailable" to palette.error,
            ),
            actual,
        )
    }

    @Test
    fun addsTrimmedCaseInsensitiveSearchSpansAfterSyntaxSpans() {
        val raw = "dns: DNS: reply"
        val result = LogSyntax.highlightLogLine(raw, "  DnS: ", palette)
        assertEquals(4, result.spanStyles.size)
        val matches = result.spanStyles.takeLast(2)
        assertEquals(listOf(0 to 4, 5 to 9), matches.map { it.start to it.end })
        assertTrue(matches.all { it.item.background == palette.matchBg && it.item.color == palette.matchFg })
        assertTrue(matches.all { it.item.fontWeight == FontWeight.SemiBold })
    }

    @Test
    fun appliesSeverityAndQueryWithoutChangingSourceCountsOrRenumbering() {
        val raw = "[INFO] start\n[WARN] DNS retry\n[ERROR] dns failed\n[WARN] network unavailable:"
        val state = LogsUiState(mapOf(LogSource.Daemon to raw, LogSource.Service to "[INFO] service"), false, true)
        assertEquals(raw, state.shown)
        assertFalse(state.hasActiveFilter)
        assertTrue(state.wrapLines)

        val warn = state.copy(filter = "  dns ", severity = LogSeverityFilter.Warn)
        assertEquals(4, warn.allLines.size)
        assertEquals(2, warn.warnCount)
        assertEquals(1, warn.errorCount)
        assertEquals(listOf(2), warn.filteredLines.map { it.number })
        assertEquals("[WARN] DNS retry", warn.shown)
        assertTrue(warn.hasActiveFilter)
        assertEquals(listOf(3), warn.copy(severity = LogSeverityFilter.Error).filteredLines.map { it.number })
        assertTrue(warn.copy(source = LogSource.Service).filteredLines.isEmpty())
        assertFalse(state.copy(filter = " \t ").hasActiveFilter)
        assertTrue(state.copy(severity = LogSeverityFilter.Warn).hasActiveFilter)
    }
}
