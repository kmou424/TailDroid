package moe.kmou424.taildroid.transfer

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LibsuRunner
import moe.kmou424.taildroid.core.TaildroidCtlClient
import moe.kmou424.taildroid.core.TailscaleClient

class TailscaleTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val runner = LibsuRunner()
    private val ctl = TaildroidCtlClient(runner)
    private val tailscale = TailscaleClient(runner)
    private var update: Job? = null
    private var toggling = false

    override fun onStartListening() {
        if (toggling) return
        update?.cancel()
        update = scope.launch { updateTile() }
    }

    override fun onClick() {
        if (toggling) return
        unlockAndRun {
            if (toggling) return@unlockAndRun
            update?.cancel()
            toggling = true
            update =
                scope.launch {
                    try {
                        if (ctl.status().socketReady) {
                            when (tailscale.status().backendState) {
                                "Running", "Starting" -> tailscale.down()
                                else -> tailscale.up()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // The fresh status below reflects the result, including permission denial.
                    } finally {
                        toggling = false
                    }
                    updateTile()
                }
        }
    }

    private suspend fun updateTile() {
        val state =
            try {
                if (ctl.status().socketReady) tailscale.status().backendState else null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        qsTile?.apply {
            this.state =
                when (state) {
                    null -> Tile.STATE_UNAVAILABLE
                    "Running" -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
            subtitle =
                getString(
                    when (state) {
                        null -> R.string.unavailable
                        "Running" -> R.string.connected
                        "NeedsLogin" -> R.string.needs_login
                        else -> R.string.disconnected
                    },
                )
            updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
