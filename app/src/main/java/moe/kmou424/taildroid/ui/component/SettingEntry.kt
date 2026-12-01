package moe.kmou424.taildroid.ui.component

import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.theme.StatusTone

sealed interface SettingEntry {
    val title: UiText

    data class Link(
        override val title: UiText,
        val detail: UiText? = null,
        val enabled: Boolean = true,
        val value: UiText? = null,
        val monospace: Boolean = false,
        val click: () -> Unit,
    ) : SettingEntry

    data class Value(
        override val title: UiText,
        val detail: UiText,
    ) : SettingEntry

    data class Toggle(
        override val title: UiText,
        val checked: Boolean,
        val enabled: Boolean,
        val summary: UiText? = null,
        val change: (Boolean) -> Unit,
    ) : SettingEntry

    data class Choice(
        override val title: UiText,
        val labels: List<UiText>,
        val selected: Int,
        val summary: UiText? = null,
        val enabled: Boolean = true,
        val select: (Int) -> Unit,
    ) : SettingEntry

    data class Badge(
        override val title: UiText,
        val detail: UiText?,
        val status: UiText,
        val tone: StatusTone,
        val click: (() -> Unit)? = null,
    ) : SettingEntry
}

data class SettingSection(
    val title: UiText?,
    val entries: List<SettingEntry>,
)

data class EditRequest(
    val title: UiText,
    val value: String,
    val hint: UiText? = null,
    val save: (String) -> Unit,
)
