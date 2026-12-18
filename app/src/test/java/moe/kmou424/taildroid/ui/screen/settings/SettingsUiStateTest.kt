package moe.kmou424.taildroid.ui.screen.settings

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.ui.shell.Route
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class SettingsUiStateTest {
    @Test
    fun settingsShowsFiveOrderedGroupsWithOneEntryPerPage() {
        assertEquals(
            listOf(
                SettingsGroup(R.string.personalization, listOf(SettingsPage.Appearance)),
                SettingsGroup(
                    R.string.connection_core,
                    listOf(SettingsPage.Accounts, SettingsPage.CoreSettings, SettingsPage.NetworkAccess),
                ),
                SettingsGroup(R.string.traffic_routing, listOf(SettingsPage.ExitNode, SettingsPage.SplitTunnel, SettingsPage.Subnets)),
                SettingsGroup(R.string.service_diagnostics, listOf(SettingsPage.Runtime, SettingsPage.Netcheck, SettingsPage.Logs)),
                SettingsGroup(R.string.about_section, listOf(SettingsPage.About)),
            ),
            state().groups,
        )
        val route = Route.settings(SettingsPage.CoreSettings)
        assertEquals(Route.CoreSettings, route)
        assertEquals(Route.Kind.Settings, Route.Kind.valueOf(route.kind.name))
        assertEquals(SettingsPage.CoreSettings, SettingsPage.valueOf(route.value))
    }

    @Test
    fun coreSettingsSummarizesSavedTailnetAndEffectiveMagicDnsInAllLocales() {
        val en = strings("values")
        val zh = strings("values-b+zh+Hans")
        val hant = strings("values-b+zh+Hant")
        assertEquals(en.keys, zh.keys)
        assertEquals(en.keys, hant.keys)
        val userspaceTun = ModuleConfig(tunMode = "userspace")
        val userspaceDns = ModuleConfig(dnsMode = "userspace")
        val cases =
            listOf(
                Triple(state(userspaceTun), "Tailnet: Userspace", "Tailnet：用户空间"),
                Triple(state(), "Tailnet: TUN", "Tailnet：TUN"),
                Triple(state(userspaceTun, false), "Tailnet: Userspace\nMagicDNS: Off", "Tailnet：用户空间\nMagicDNS：关闭"),
                Triple(state(ModuleConfig(), true), "Tailnet: TUN\nMagicDNS: Kernel", "Tailnet：TUN\nMagicDNS：内核"),
                Triple(state(userspaceDns, true), "Tailnet: TUN\nMagicDNS: Userspace", "Tailnet：TUN\nMagicDNS：用户空间"),
                Triple(state(userspaceTun, true), "Tailnet: Userspace\nMagicDNS: Userspace", "Tailnet：用户空间\nMagicDNS：用户空间"),
            )
        val traditional =
            listOf(
                "Tailnet：使用者空間",
                "Tailnet：TUN",
                "Tailnet：使用者空間\nMagicDNS：關閉",
                "Tailnet：TUN\nMagicDNS：核心",
                "Tailnet：TUN\nMagicDNS：使用者空間",
                "Tailnet：使用者空間\nMagicDNS：使用者空間",
            )
        for ((index, case) in cases.withIndex()) {
            val (state, english, chinese) = case
            assertEquals(english, state.coreSettingsSummary { en.getValue(summaryResources.getValue(it)) })
            assertEquals(chinese, state.coreSettingsSummary { zh.getValue(summaryResources.getValue(it)) })
            assertEquals(traditional[index], state.coreSettingsSummary { hant.getValue(summaryResources.getValue(it)) })
        }
    }

    private fun strings(directory: String): Map<String, String> {
        val path = "src/main/res/$directory/strings.xml"
        val file = listOf(File(path), File("app/$path")).first(File::isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val elements = document.documentElement.childNodes
        return (0 until elements.length)
            .mapNotNull { elements.item(it) as? Element }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private val summaryResources =
        mapOf(
            R.string.tailnet_mode_summary to "tailnet_mode_summary",
            R.string.magic_dns_summary to "magic_dns_summary",
            R.string.kernel_tun to "kernel_tun",
            R.string.userspace to "userspace",
            R.string.dns_kernel to "dns_kernel",
            R.string.proxy_off to "proxy_off",
        )

    private fun state(
        config: ModuleConfig? = null,
        acceptDns: Boolean? = null,
    ) = SettingsUiState(
        RuntimeState(
            module = config?.let { ModuleStatus("v1", 1, true, 42, "running", true, "1.96.4", "off", it) },
            preferences = acceptDns?.let { TailscalePreferences(acceptDns = it) },
        ),
        AppThemeSettings(),
    )
}
