package com.example.vpn

enum class WarpRoutingMode {
    APP_ONLY,
    ENTIRE_DEVICE,
}

enum class WarpTunnelStatus {
    DISCONNECTED,
    REGISTERING,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class WarpProfile(
    val deviceId: String = "",
    val accountId: String = "",
    val token: String = "",
    val privateKey: String = "",
    val publicKey: String = "",
    val peerPublicKey: String = DEFAULT_WARP_PEER_PUBLIC_KEY,
    val endpointHost: String = DEFAULT_WARP_ENDPOINT,
    val addressV4: String = DEFAULT_WARP_IPV4,
    val addressV6: String = "",
    val dnsServers: String = DEFAULT_WARP_DNS,
    val mtu: Int = DEFAULT_WARP_MTU,
    val accountType: String = "free",
    val warpPlus: Boolean = false,
    val isImportedConfig: Boolean = false,
    val createdAtMs: Long = 0L,
) {
    val isValid: Boolean
        get() = privateKey.isNotBlank() &&
            peerPublicKey.isNotBlank() &&
            endpointHost.isNotBlank() &&
            (addressV4.isNotBlank() || addressV6.isNotBlank())

    val maskedDeviceId: String
        get() = when {
            deviceId.length <= 8 -> deviceId
            else -> "${deviceId.take(4)}…${deviceId.takeLast(4)}"
        }

    override fun toString(): String {
        return "WarpProfile(deviceId=$maskedDeviceId, endpointHost=$endpointHost, " +
            "addressV4=$addressV4, accountType=$accountType, warpPlus=$warpPlus, " +
            "isImportedConfig=$isImportedConfig, isValid=$isValid)"
    }

    companion object {
        const val DEFAULT_WARP_PEER_PUBLIC_KEY = "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="
        const val DEFAULT_WARP_ENDPOINT = "engage.cloudflareclient.com:2408"
        const val DEFAULT_WARP_IPV4 = "172.16.0.2/32"
        const val DEFAULT_WARP_DNS = "1.1.1.1, 1.0.0.1"
        const val DEFAULT_WARP_MTU = 1280
    }
}

data class WarpStoredSettings(
    val profile: WarpProfile? = null,
    val isEnabled: Boolean = false,
    val routingMode: WarpRoutingMode = WarpRoutingMode.APP_ONLY,
    val bypassLan: Boolean = true,
    val autoConnectOnLaunch: Boolean = false,
)

data class WarpTraceResult(
    val isWarpActive: Boolean,
    val warpModeLabel: String,
    val colo: String,
    val clientIp: String,
    val checkedAtMs: Long,
)

data class WarpVpnState(
    val status: WarpTunnelStatus = WarpTunnelStatus.DISCONNECTED,
    val isEnabled: Boolean = false,
    val routingMode: WarpRoutingMode = WarpRoutingMode.APP_ONLY,
    val bypassLan: Boolean = true,
    val autoConnectOnLaunch: Boolean = false,
    val profile: WarpProfile? = null,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val errorMessage: String? = null,
    val traceResult: WarpTraceResult? = null,
    val isCheckingTrace: Boolean = false,
) {
    val isConnected: Boolean get() = status == WarpTunnelStatus.CONNECTED
    val isBusy: Boolean get() = status == WarpTunnelStatus.REGISTERING || status == WarpTunnelStatus.CONNECTING
}
