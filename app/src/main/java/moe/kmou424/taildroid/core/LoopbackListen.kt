package moe.kmou424.taildroid.core

private val loopbackListen = Regex("""(127\.0\.0\.1|\[::1\]):([0-9]+)""")

internal fun normalizeLoopbackListen(value: String): String? {
    if (value.isEmpty()) return ""
    val (host, portText) = loopbackListen.matchEntire(value)?.destructured ?: return null
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    return "$host:$port"
}

internal fun loopbackListenersOverlap(
    first: String,
    second: String,
): Boolean {
    val normalized = normalizeLoopbackListen(first)?.takeIf(String::isNotEmpty)
    return normalized != null && normalized == normalizeLoopbackListen(second)
}

internal fun coreConfigWrites(
    saved: ModuleConfig,
    changes: Map<ConfigKey, String>,
): List<Pair<ConfigKey, String>> =
    buildList {
        for ((key, value) in changes) {
            if (key != ConfigKey.PROXY_LISTEN && key != ConfigKey.DNS_LISTEN) add(key to value)
        }
        val proxy = changes[ConfigKey.PROXY_LISTEN]
        val dns = changes[ConfigKey.DNS_LISTEN]
        if (proxy != null && dns != null && loopbackListenersOverlap(proxy, saved.dnsListen)) {
            // The CLI checks overlap after each write, including when the listeners swap addresses.
            if (loopbackListenersOverlap(dns, saved.proxyListen)) {
                add(ConfigKey.DNS_LISTEN to "")
                add(ConfigKey.PROXY_LISTEN to proxy)
                add(ConfigKey.DNS_LISTEN to dns)
            } else {
                add(ConfigKey.DNS_LISTEN to dns)
                add(ConfigKey.PROXY_LISTEN to proxy)
            }
        } else {
            if (proxy != null) add(ConfigKey.PROXY_LISTEN to proxy)
            if (dns != null) add(ConfigKey.DNS_LISTEN to dns)
        }
    }
