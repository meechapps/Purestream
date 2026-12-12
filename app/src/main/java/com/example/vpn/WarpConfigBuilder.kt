package com.example.vpn

import com.wireguard.config.Config
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader

object WarpConfigBuilder {

    /**
     * Public IPv4 space excluding:
     * 0.0.0.0/8 (this network), 10.0.0.0/8 (RFC1918), 127.0.0.0/8 (loopback),
     * 169.254.0.0/16 (link-local), 172.16.0.0/12 (RFC1918),
     * 192.168.0.0/16 (RFC1918), 224.0.0.0/4 (multicast), 240.0.0.0/4 (reserved).
     */
    internal val PUBLIC_ONLY_IPV4_CIDRS = listOf(
        "1.0.0.0/8",
        "2.0.0.0/7",
        "4.0.0.0/6",
        "8.0.0.0/7",
        "11.0.0.0/8",
        "12.0.0.0/6",
        "16.0.0.0/4",
        "32.0.0.0/3",
        "64.0.0.0/3",
        "96.0.0.0/4",
        "112.0.0.0/5",
        "120.0.0.0/6",
        "124.0.0.0/7",
        "126.0.0.0/8",
        "128.0.0.0/3",
        "160.0.0.0/5",
        "168.0.0.0/8",
        "169.0.0.0/9",
        "169.128.0.0/10",
        "169.192.0.0/11",
        "169.224.0.0/12",
        "169.240.0.0/13",
        "169.248.0.0/14",
        "169.252.0.0/15",
        "169.255.0.0/16",
        "170.0.0.0/7",
        "172.0.0.0/12",
        "172.32.0.0/11",
        "172.64.0.0/10",
        "172.128.0.0/9",
        "173.0.0.0/8",
        "174.0.0.0/7",
        "176.0.0.0/4",
        "192.0.0.0/9",
        "192.128.0.0/11",
        "192.160.0.0/13",
        "192.169.0.0/16",
        "192.170.0.0/15",
        "192.172.0.0/14",
        "192.176.0.0/12",
        "192.192.0.0/10",
        "193.0.0.0/8",
        "194.0.0.0/7",
        "196.0.0.0/6",
        "200.0.0.0/5",
        "208.0.0.0/4",
    )

    fun normalizeCidrV4(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.contains('/')) trimmed else "$trimmed/32"
    }

    fun normalizeCidrV6(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.contains('/')) trimmed else "$trimmed/128"
    }

    fun normalizeEndpoint(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return WarpProfile.DEFAULT_WARP_ENDPOINT
        if (trimmed.endsWith(":0")) {
            return trimmed.removeSuffix(":0") + ":2408"
        }
        return if (trimmed.contains(':')) trimmed else "$trimmed:2408"
    }

    fun buildConfigText(
        profile: WarpProfile,
        routingMode: WarpRoutingMode = WarpRoutingMode.APP_ONLY,
        bypassLan: Boolean = true,
        appPackageName: String = "",
        maskPrivateKey: Boolean = false,
        includeAppRouting: Boolean = true,
    ): String {
        val addresses = buildList {
            val v4 = normalizeCidrV4(profile.addressV4)
            if (v4.isNotBlank()) add(v4)
            val v6 = normalizeCidrV6(profile.addressV6)
            if (v6.isNotBlank()) add(v6)
        }
        require(addresses.isNotEmpty()) { "WARP profile must have at least one tunnel IP address" }

        val privateKeyValue = if (maskPrivateKey) {
            "•••••••••••• (hidden)"
        } else {
            profile.privateKey.trim()
        }

        val dnsValue = profile.dnsServers.trim().ifBlank { WarpProfile.DEFAULT_WARP_DNS }
        val mtuValue = profile.mtu.coerceIn(1200, 1500)
        val hasV6Address = normalizeCidrV6(profile.addressV6).isNotBlank()

        val allowedIps = if (bypassLan) {
            buildList {
                addAll(PUBLIC_ONLY_IPV4_CIDRS)
                if (hasV6Address) {
                    // Global Unicast IPv6 space only; leaves ULA (fc00::/7) and link-local (fe80::/10) on LAN.
                    add("2000::/3")
                }
            }.joinToString(", ")
        } else {
            if (hasV6Address) "0.0.0.0/0, ::/0" else "0.0.0.0/0"
        }

        return buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = $privateKeyValue")
            appendLine("Address = ${addresses.joinToString(", ")}")
            appendLine("DNS = $dnsValue")
            appendLine("MTU = $mtuValue")
            if (includeAppRouting && routingMode == WarpRoutingMode.APP_ONLY && appPackageName.isNotBlank()) {
                appendLine("IncludedApplications = ${appPackageName.trim()}")
            }
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = ${profile.peerPublicKey.trim()}")
            appendLine("Endpoint = ${normalizeEndpoint(profile.endpointHost)}")
            appendLine("AllowedIPs = $allowedIps")
            append("PersistentKeepalive = 25")
        }
    }

    fun buildWireGuardConfig(
        profile: WarpProfile,
        routingMode: WarpRoutingMode,
        bypassLan: Boolean,
        appPackageName: String,
    ): Config {
        val text = buildConfigText(
            profile = profile,
            routingMode = routingMode,
            bypassLan = bypassLan,
            appPackageName = appPackageName,
            maskPrivateKey = false,
            includeAppRouting = true,
        )
        return Config.parse(BufferedReader(StringReader(text)))
    }

    /**
     * Parses and validates a standard WireGuard `.conf` profile into a [WarpProfile].
     * Uses WireGuard's native [Config.parse] to guarantee cryptographic key and CIDR validity.
     */
    fun parseImportedConfig(rawConf: String, nowMs: Long = System.currentTimeMillis()): WarpProfile {
        val trimmed = rawConf.trim()
        require(trimmed.isNotBlank()) { "Configuration text cannot be empty." }

        val parsed = Config.parse(BufferedReader(StringReader(trimmed)))
        val iface = parsed.`interface`
        val peer = parsed.peers.firstOrNull()
            ?: throw IllegalArgumentException("WireGuard config must contain a [Peer] section.")

        val privateKeyBase64 = iface.keyPair.privateKey.toBase64()
        val publicKeyBase64 = iface.keyPair.publicKey.toBase64()
        val addresses = iface.addresses.map { it.toString() }
        val v4 = addresses.firstOrNull { !it.contains(':') }.orEmpty()
        val v6 = addresses.firstOrNull { it.contains(':') }.orEmpty()
        require(v4.isNotBlank() || v6.isNotBlank()) {
            "WireGuard [Interface] must define at least one Address."
        }

        val dnsList = iface.dnsServers.mapNotNull { it.hostAddress }.joinToString(", ")
        val mtu = iface.mtu.orElse(WarpProfile.DEFAULT_WARP_MTU).coerceIn(1200, 1500)
        val endpoint = peer.endpoint.map { it.toString() }.orElse(WarpProfile.DEFAULT_WARP_ENDPOINT)
        val peerPublicKey = peer.publicKey.toBase64()

        return WarpProfile(
            deviceId = "imported",
            accountId = "",
            token = "",
            privateKey = privateKeyBase64,
            publicKey = publicKeyBase64,
            peerPublicKey = peerPublicKey,
            endpointHost = endpoint,
            addressV4 = v4,
            addressV6 = v6,
            dnsServers = dnsList.ifBlank { WarpProfile.DEFAULT_WARP_DNS },
            mtu = mtu,
            accountType = "custom",
            warpPlus = false,
            isImportedConfig = true,
            createdAtMs = nowMs,
        )
    }

    fun generateKeyPair(): KeyPair = KeyPair()

    fun derivePublicKey(privateKeyBase64: String): String {
        val privateKey = Key.fromBase64(privateKeyBase64.trim())
        return KeyPair(privateKey).publicKey.toBase64()
    }
}
