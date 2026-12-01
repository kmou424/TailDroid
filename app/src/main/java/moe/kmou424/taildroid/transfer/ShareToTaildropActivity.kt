package moe.kmou424.taildroid.transfer

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.TaildroidContent
import moe.kmou424.taildroid.TaildroidViewModel
import moe.kmou424.taildroid.ui.screen.taildrop.SharedFilesSummary
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropShareOverlay
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropTargetPicker
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.TaildroidTheme

class ShareToTaildropActivity : ComponentActivity() {
    private val model by viewModels<TaildroidViewModel>()
    private var attachedLanguage = AppLanguage.System

    override fun attachBaseContext(newBase: Context) {
        if (Build.VERSION.SDK_INT < 33) attachedLanguage = AppLanguage.current(newBase)
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT < 33 && attachedLanguage != AppLanguage.current(this)) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.auto(0, 0), SystemBarStyle.auto(0, 0))
        window?.isNavigationBarContrastEnforced = false
        val files = intent.sharedUris()
        setContent {
            var pendingPeer by rememberSaveable { mutableStateOf<String?>(null) }
            var pendingTarget by rememberSaveable { mutableStateOf<String?>(null) }
            val permission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    val status = model.runtime.value.tailscale
                    val target =
                        if (status == null) {
                            pendingTarget
                        } else {
                            status.taildropTargets.firstOrNull { it.id == pendingPeer }?.target
                        }
                    if (target != null) {
                        model.send(files, target)
                    } else if (pendingPeer != null) {
                        Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show()
                    }
                    finish()
                }
            val summary by produceState(SharedFilesSummary(files.size)) {
                if (files.isNotEmpty()) value = withContext(Dispatchers.IO) { contentResolver.summarize(files) }
            }
            TaildroidContent(model) { appearance ->
                TaildroidTheme(appearance) {
                    val state by model.runtime.collectAsStateWithLifecycle()
                    TaildropShareOverlay(
                        TaildropTargetPicker(
                            targets = state.tailscale?.taildropTargets.orEmpty(),
                            sharedFiles = summary,
                            select = { peer ->
                                peer.target?.let { target ->
                                    if (pendingPeer == null &&
                                        Build.VERSION.SDK_INT >= 33 &&
                                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        pendingPeer = peer.id
                                        pendingTarget = target
                                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else if (pendingPeer == null) {
                                        model.send(files, target)
                                        finish()
                                    }
                                }
                            },
                            dismiss = ::finish,
                        ),
                    )
                }
            }
        }
    }
}

private fun ContentResolver.summarize(files: List<Uri>): SharedFilesSummary {
    var singleName: String? = null
    var total: Long? = 0
    files.forEach { uri ->
        val size =
            runCatching {
                query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    if (files.size == 1) {
                        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameColumn >= 0) singleName = cursor.getString(nameColumn)?.takeIf(String::isNotBlank)
                    }
                    val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeColumn < 0 || cursor.isNull(sizeColumn)) null else cursor.getLong(sizeColumn).takeIf { it >= 0 }
                }
            }.getOrNull()
        total = total?.let { sum -> size?.takeIf { it <= Long.MAX_VALUE - sum }?.plus(sum) }
    }
    return SharedFilesSummary(files.size, singleName, total)
}
