package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.LivePingSession
import moe.kmou424.taildroid.core.LivePingStatus
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.PingSample
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone
import kotlin.math.roundToInt

internal data class PingStats(
    val latest: Double? = null,
    val average: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
)

internal data class PingVerdict(
    val title: UiText,
    val detail: UiText? = null,
    val tone: StatusTone,
)

internal class LivePingUiModel(
    val session: LivePingSession,
) {
    val running = session.status == LivePingStatus.Running
    private val replies = session.samples.filter { !it.timedOut && it.latencyMs != null }
    private val latencies = replies.mapNotNull(PingSample::latencyMs)
    private val timeouts = session.samples.count(PingSample::timedOut)
    val lossPercent = session.samples.takeIf { it.isNotEmpty() }?.let { (100.0 * timeouts / it.size).roundToInt() }
    val stats =
        PingStats(
            latest = latencies.lastOrNull(),
            average = latencies.takeIf { it.isNotEmpty() }?.average(),
            min = latencies.minOrNull(),
            max = latencies.maxOrNull(),
        )
    val status =
        when (session.status) {
            LivePingStatus.Running -> text(R.string.live_ping_probing, session.samples.size, session.totalProbes)
            LivePingStatus.Stopped -> text(R.string.live_ping_stopped)
            LivePingStatus.Completed -> text(R.string.live_ping_completed)
            LivePingStatus.Error -> text(R.string.live_ping_failed)
        }
    val statusTone =
        when (session.status) {
            LivePingStatus.Running -> StatusTone.INFO
            LivePingStatus.Stopped -> StatusTone.NEUTRAL
            LivePingStatus.Completed -> StatusTone.POSITIVE
            LivePingStatus.Error -> StatusTone.ERROR
        }
    val verdict = if (running) currentVerdict() else finalVerdict()

    private fun currentVerdict(): PingVerdict {
        val last = replies.lastOrNull()
        val detail =
            when {
                last == null -> text(R.string.live_ping_waiting)
                last.path == PingPath.Direct -> text(R.string.live_ping_direct_via, last.via)
                last.path.isRelayed -> text(R.string.live_ping_relayed_via, last.via)
                else -> text(R.string.live_ping_unknown_path)
            }
        return PingVerdict(
            title = text(R.string.live_ping_current_path),
            detail = detail,
            tone = if (last?.path == PingPath.Direct) StatusTone.POSITIVE else StatusTone.INFO,
        )
    }

    private fun finalVerdict(): PingVerdict {
        val direct = replies.firstOrNull { it.path == PingPath.Direct }
        val error = session.errorMessage
        if (session.status == LivePingStatus.Error && !error.isNullOrBlank() && replies.isNotEmpty()) {
            return PingVerdict(
                title = text(if (direct != null) R.string.live_ping_direct_established else R.string.live_ping_direct_not_established),
                detail = text(R.string.live_ping_probe_failed, error),
                tone = StatusTone.ERROR,
            )
        }
        if (direct != null) {
            val previousRelay = replies.lastOrNull { it.seq < direct.seq && it.path.isRelayed }
            val detail =
                if (previousRelay != null) {
                    text(R.string.live_ping_switched_direct, previousRelay.via, direct.seq, direct.via)
                } else {
                    text(R.string.live_ping_direct_via, direct.via)
                }
            return PingVerdict(text(R.string.live_ping_direct_established), detail, StatusTone.POSITIVE)
        }
        if (replies.isEmpty()) {
            val detail = session.errorMessage?.takeIf(String::isNotBlank)?.let(::text) ?: text(R.string.live_ping_timeout_count, timeouts)
            return PingVerdict(text(R.string.live_ping_no_reply), detail, StatusTone.ERROR)
        }
        val detail =
            if (replies.all { it.path.isRelayed }) {
                val routes = replies.map(PingSample::via).distinct().joinToString()
                text(R.string.live_ping_all_relayed_via, routes)
            } else {
                text(R.string.live_ping_unknown_path)
            }
        return PingVerdict(text(R.string.live_ping_direct_not_established), detail, StatusTone.WARNING)
    }
}

private val PingPath.isRelayed: Boolean get() = this == PingPath.Derp || this == PingPath.PeerRelay

internal fun PingPath.label(relay: String? = null): UiText =
    when (this) {
        PingPath.Direct -> text(R.string.direct)
        PingPath.Derp -> if (relay.isNullOrBlank()) text(R.string.live_ping_derp) else text(R.string.derp_label, relay)
        PingPath.PeerRelay ->
            if (relay.isNullOrBlank()) {
                text(R.string.live_ping_peer_relay)
            } else {
                text(R.string.live_ping_peer_relay_label, relay)
            }
        PingPath.Unknown -> text(R.string.unknown)
    }

internal fun CachedLatency.pathLabel(): UiText = path.label(relay)

internal fun PingSample.routeLabel(): String = if (path.isRelayed) via.substringAfter('(').removeSuffix(")") else via
