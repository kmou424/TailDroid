package moe.kmou424.taildroid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.theme.StatusTone

sealed interface UiText {
    data class Resource(
        @param:StringRes val id: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Literal(
        val value: String,
    ) : UiText
}

fun text(
    @StringRes id: Int,
    vararg args: Any,
): UiText = UiText.Resource(id, args.toList())

fun text(value: String): UiText = UiText.Literal(value)

@Composable
fun UiText.resolve() =
    when (this) {
        is UiText.Resource -> stringResource(id, *args.toTypedArray())
        is UiText.Literal -> value
    }

@Composable
internal fun trafficSummary(
    rxBytes: Long,
    txBytes: Long,
): String {
    val context = LocalContext.current
    return stringResource(
        R.string.traffic_summary,
        Formatter.formatShortFileSize(context, rxBytes),
        Formatter.formatShortFileSize(context, txBytes),
    )
}

fun Context.copyText(value: String) {
    val clipboard = getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), value))
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
}

fun Context.openWeb(url: String) {
    val uri = Uri.parse(url)
    if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank() || uri.userInfo != null) return
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
        .onFailure { Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show() }
}

data class PathStatus(
    val label: UiText,
    val tone: StatusTone,
)

fun Peer.pathStatus(): PathStatus =
    when {
        !online -> PathStatus(text(R.string.offline), StatusTone.NEUTRAL)
        endpoint.isNotBlank() -> PathStatus(text(R.string.direct), StatusTone.POSITIVE)
        active && relay.isNotBlank() -> PathStatus(text(R.string.derp_label, relay), StatusTone.INFO)
        else -> PathStatus(text(R.string.idle), StatusTone.NEUTRAL)
    }

fun Context.shareText(value: String) {
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value), null))
}
