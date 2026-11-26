package moe.kmou424.taildroid.transfer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.kmou424.taildroid.TaildroidContent
import moe.kmou424.taildroid.TaildroidViewModel
import moe.kmou424.taildroid.core.DEFAULT_TAILDROP_DIR
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropActions
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropScreen
import moe.kmou424.taildroid.ui.screen.taildrop.TaildropUiState

class ShareToTaildropActivity : ComponentActivity() {
    private val model by viewModels<TaildroidViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val files = intent.sharedUris()
        setContent {
            TaildroidContent(model) {
                val state by model.runtime.collectAsStateWithLifecycle()
                var choosing by rememberSaveable { mutableStateOf(files.isNotEmpty()) }
                var pendingTarget by rememberSaveable { mutableStateOf<String?>(null) }
                val permission =
                    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                        pendingTarget?.let { model.send(files, it) }
                        finish()
                    }
                TaildropScreen(
                    TaildropUiState(
                        DEFAULT_TAILDROP_DIR,
                        receiveEnabled = false,
                        foreground = false,
                        busy = state.busy,
                        targets = state.peers.filter { it.online && it.target != null },
                        choosing = choosing,
                        shareOnly = true,
                        emptyShare = files.isEmpty(),
                    ),
                    TaildropActions(
                        pick = { choosing = true },
                        select = { peer ->
                            peer.target?.let { target ->
                                choosing = false
                                if (Build.VERSION.SDK_INT >= 33 &&
                                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    pendingTarget = target
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    model.send(files, target)
                                    finish()
                                }
                            }
                        },
                        dismiss = { if (choosing) choosing = false else finish() },
                    ),
                )
            }
        }
    }
}
