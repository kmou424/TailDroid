package moe.kmou424.taildroid.ui.screen.doctor

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.DoctorReport
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone

data class DoctorUiState(
    val report: DoctorReport?,
    val busy: Boolean,
    val available: Boolean,
) {
    val checks =
        report?.checks.orEmpty().map { check ->
            val (label, tone) =
                when (check.status.lowercase()) {
                    "pass", "ok" -> R.string.pass to StatusTone.POSITIVE
                    "warn", "warning" -> R.string.warning to StatusTone.WARNING
                    "fail", "error" -> R.string.fail to StatusTone.ERROR
                    else -> R.string.unknown to StatusTone.NEUTRAL
                }
            SettingEntry.Badge(text(check.title), text(check.detail), text(label), tone)
        }
}

data class DoctorActions(
    val back: () -> Unit,
    val run: () -> Unit,
)
