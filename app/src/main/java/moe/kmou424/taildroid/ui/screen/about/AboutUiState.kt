package moe.kmou424.taildroid.ui.screen.about

import moe.kmou424.taildroid.BuildConfig
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.liveModuleVersionLabel
import moe.kmou424.taildroid.ui.stagedModuleVersionLabel
import moe.kmou424.taildroid.ui.text

enum class Notice(
    val resource: Int,
    val asset: String?,
) {
    License(R.string.polyform_license, "LICENSE"),
    Author(R.string.author_notice, "NOTICE"),
    ThirdParty(R.string.third_party_notices, "THIRD_PARTY_NOTICES.md"),
    Dependencies(R.string.dependency_licenses, null),
}

data class AboutUiState(
    val runtime: RuntimeState,
    val notice: Notice? = null,
    val content: String? = null,
) {
    val heroVersion = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun sections(actions: AboutActions) =
        listOf(
            SettingSection(
                text(R.string.version_runtime),
                listOf(
                    SettingEntry.Value(text(R.string.app_version), text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")),
                    SettingEntry.Value(
                        text(R.string.module_version),
                        (runtime.liveModuleVersionLabel ?: runtime.stagedModuleVersionLabel)?.let(::text) ?: text(R.string.unavailable),
                    ),
                    SettingEntry.Value(
                        text(R.string.bundled_module_version),
                        text("${BuildConfig.MODULE_VERSION_NAME} (${BuildConfig.MODULE_VERSION_CODE})"),
                    ),
                    SettingEntry.Value(
                        text(R.string.tailscale_version),
                        runtime.module?.tailscaleVersion?.let(::text) ?: text(R.string.unavailable),
                    ),
                ),
            ),
            SettingSection(
                text(R.string.legal_licenses),
                Notice.entries.map { notice -> SettingEntry.Link(text(notice.resource)) { actions.notice(notice) } },
            ),
        )
}

data class AboutActions(
    val back: () -> Unit,
    val notice: (Notice) -> Unit,
)
