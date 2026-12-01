package moe.kmou424.taildroid.ui

import androidx.annotation.StringRes
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.theme.StatusTone

internal data class ModuleHealthNotice(
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    val tone: StatusTone,
)

internal val RuntimeState.moduleHealthNotice: ModuleHealthNotice?
    get() =
        when (health) {
            ModuleHealth.Loading, ModuleHealth.Ready -> null
            ModuleHealth.RootDenied -> ModuleHealthNotice(R.string.root_required, R.string.root_required_hint, StatusTone.ERROR)
            ModuleHealth.PendingRemoval ->
                ModuleHealthNotice(R.string.module_removal_title, R.string.module_removal_hint, StatusTone.WARNING)
            ModuleHealth.Disabled -> ModuleHealthNotice(R.string.module_disabled_title, R.string.module_disabled_hint, StatusTone.WARNING)
            ModuleHealth.PendingReboot ->
                ModuleHealthNotice(R.string.module_pending_reboot_title, R.string.module_pending_reboot_hint, StatusTone.WARNING)
            ModuleHealth.Missing ->
                ModuleHealthNotice(
                    R.string.missing_module_title,
                    if (installable) R.string.install_module_hint else R.string.module_unbundled_hint,
                    StatusTone.ERROR,
                )
            ModuleHealth.Outdated ->
                ModuleHealthNotice(
                    R.string.outdated_module_title,
                    if (installable) R.string.update_module_hint else R.string.module_unbundled_hint,
                    StatusTone.WARNING,
                )
            ModuleHealth.Newer -> ModuleHealthNotice(R.string.module_newer_title, R.string.module_newer_hint, StatusTone.WARNING)
            ModuleHealth.Error -> ModuleHealthNotice(R.string.module_status_error, R.string.module_status_error_hint, StatusTone.ERROR)
        }
