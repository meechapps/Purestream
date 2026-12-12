package com.example.vpn

import android.content.Context
import android.content.Intent
import android.util.Log
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class TunnelTrafficStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
)

interface WireGuardBackendAdapter {
    fun prepareVpnPermission(): Intent?
    suspend fun setTunnelState(
        tunnelName: String,
        up: Boolean,
        config: Config?,
        onStateChanged: (Tunnel.State) -> Unit,
    ): Tunnel.State

    suspend fun getTrafficStats(tunnelName: String): TunnelTrafficStats
}

class AndroidWireGuardBackendAdapter(
    private val context: Context,
) : WireGuardBackendAdapter {

    private val goBackend: GoBackend by lazy { GoBackend(context.applicationContext) }
    private var activeTunnel: PureStreamWarpTunnel? = null

    override fun prepareVpnPermission(): Intent? =
        runCatching { GoBackend.VpnService.prepare(context) }.getOrNull()

    override suspend fun setTunnelState(
        tunnelName: String,
        up: Boolean,
        config: Config?,
        onStateChanged: (Tunnel.State) -> Unit,
    ): Tunnel.State = withContext(Dispatchers.IO) {
        val tunnel = activeTunnel?.takeIf { it.name == tunnelName }
            ?: PureStreamWarpTunnel(tunnelName, onStateChanged).also { activeTunnel = it }
        tunnel.stateListener = onStateChanged
        val targetState = if (up) Tunnel.State.UP else Tunnel.State.DOWN
        goBackend.setState(tunnel, targetState, config)
    }

    override suspend fun getTrafficStats(tunnelName: String): TunnelTrafficStats =
        withContext(Dispatchers.IO) {
            val tunnel = activeTunnel?.takeIf { it.name == tunnelName } ?: return@withContext TunnelTrafficStats()
            runCatching {
                val stats = goBackend.getStatistics(tunnel)
                TunnelTrafficStats(
                    rxBytes = stats.totalRx(),
                    txBytes = stats.totalTx(),
                )
            }.getOrDefault(TunnelTrafficStats())
        }

    private class PureStreamWarpTunnel(
        private val tunnelName: String,
        @Volatile var stateListener: (Tunnel.State) -> Unit,
    ) : Tunnel {
        override fun getName(): String = tunnelName

        override fun onStateChange(newState: Tunnel.State) {
            stateListener(newState)
        }
    }
}

sealed interface WarpConnectResult {
    data object Connected : WarpConnectResult
    data class NeedsVpnPermission(val intent: Intent) : WarpConnectResult
    data class Error(val message: String) : WarpConnectResult
}

class WarpVpnRepository(
    private val appContext: Context,
    private val settingsRepository: WarpSettingsRepository,
    private val registrationClient: WarpRegistrationClient,
    private val backend: WireGuardBackendAdapter = AndroidWireGuardBackendAdapter(appContext),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var statsJob: Job? = null

    private val _vpnState = MutableStateFlow(WarpVpnState())
    val vpnState: StateFlow<WarpVpnState> = _vpnState.asStateFlow()

    init {
        scope.launch {
            settingsRepository.settings.collect { stored ->
                _vpnState.update { current ->
                    current.copy(
                        isEnabled = stored.isEnabled,
                        routingMode = stored.routingMode,
                        bypassLan = stored.bypassLan,
                        autoConnectOnLaunch = stored.autoConnectOnLaunch,
                        profile = stored.profile,
                    )
                }
            }
        }
    }

    fun prepareVpnPermission(): Intent? = backend.prepareVpnPermission()

    suspend fun connect(skipPermissionCheck: Boolean = false): WarpConnectResult = mutex.withLock {
        if (!skipPermissionCheck) {
            val permissionIntent = backend.prepareVpnPermission()
            if (permissionIntent != null) {
                return@withLock WarpConnectResult.NeedsVpnPermission(permissionIntent)
            }
        }

        val currentStored = settingsRepository.getSettings()
        var activeProfile = currentStored.profile

        if (activeProfile == null || !activeProfile.isValid) {
            _vpnState.update {
                it.copy(
                    status = WarpTunnelStatus.REGISTERING,
                    errorMessage = null,
                    traceResult = null,
                )
            }
            val registered = registrationClient.registerFreeProfile()
            if (registered.isFailure) {
                val err = registered.exceptionOrNull()?.message
                    ?: "Failed to register Cloudflare WARP profile."
                _vpnState.update {
                    it.copy(
                        status = WarpTunnelStatus.ERROR,
                        errorMessage = err,
                    )
                }
                return@withLock WarpConnectResult.Error(err)
            }
            activeProfile = registered.getOrThrow()
            settingsRepository.saveProfile(activeProfile)
        }

        return@withLock startTunnelLocked(
            profile = activeProfile,
            routingMode = currentStored.routingMode,
            bypassLan = currentStored.bypassLan,
        )
    }

    suspend fun disconnect() = mutex.withLock {
        stopStatsPolling()
        runCatching {
            backend.setTunnelState(
                tunnelName = TUNNEL_NAME,
                up = false,
                config = null,
                onStateChanged = ::onBackendTunnelStateChanged,
            )
        }.onFailure { err ->
            Log.w(TAG, "Error stopping WARP tunnel: ${err.message}")
        }
        settingsRepository.setEnabled(false)
        _vpnState.update {
            it.copy(
                status = WarpTunnelStatus.DISCONNECTED,
                isEnabled = false,
                rxBytes = 0L,
                txBytes = 0L,
                errorMessage = null,
                traceResult = null,
            )
        }
    }

    suspend fun autoConnectIfConfigured() {
        val stored = settingsRepository.getSettings()
        if (!stored.autoConnectOnLaunch) return
        if (stored.profile?.isValid != true) return
        if (backend.prepareVpnPermission() != null) return
        connect(skipPermissionCheck = true)
    }

    suspend fun registerNewProfile(): Result<WarpProfile> = mutex.withLock {
        val wasConnected = _vpnState.value.isConnected
        _vpnState.update {
            it.copy(
                status = WarpTunnelStatus.REGISTERING,
                errorMessage = null,
                traceResult = null,
            )
        }
        val result = registrationClient.registerFreeProfile()
        if (result.isFailure) {
            val err = result.exceptionOrNull()?.message ?: "WARP registration failed."
            _vpnState.update {
                it.copy(
                    status = if (wasConnected) WarpTunnelStatus.CONNECTED else WarpTunnelStatus.ERROR,
                    errorMessage = err,
                )
            }
            return@withLock result
        }

        val profile = result.getOrThrow()
        settingsRepository.saveProfile(profile)

        if (wasConnected) {
            val stored = settingsRepository.getSettings()
            startTunnelLocked(
                profile = profile,
                routingMode = stored.routingMode,
                bypassLan = stored.bypassLan,
            )
        } else {
            _vpnState.update {
                it.copy(
                    status = WarpTunnelStatus.DISCONNECTED,
                    profile = profile,
                    errorMessage = null,
                )
            }
        }
        Result.success(profile)
    }

    suspend fun applyWarpPlusLicense(licenseKey: String): Result<WarpProfile> = mutex.withLock {
        val currentProfile = settingsRepository.getSettings().profile
            ?: return@withLock Result.failure(IllegalStateException("Register a WARP profile first."))
        val result = registrationClient.applyLicenseKey(currentProfile, licenseKey)
        if (result.isSuccess) {
            val updated = result.getOrThrow()
            settingsRepository.saveProfile(updated)
            _vpnState.update { it.copy(profile = updated, errorMessage = null) }
        }
        result
    }

    suspend fun importCustomConfig(rawConf: String): Result<WarpProfile> = mutex.withLock {
        val wasConnected = _vpnState.value.isConnected
        val parsed = runCatching { WarpConfigBuilder.parseImportedConfig(rawConf) }
        if (parsed.isFailure) {
            return@withLock parsed
        }
        val profile = parsed.getOrThrow()
        settingsRepository.saveProfile(profile)
        _vpnState.update { it.copy(profile = profile, errorMessage = null, traceResult = null) }
        if (wasConnected) {
            val stored = settingsRepository.getSettings()
            startTunnelLocked(
                profile = profile,
                routingMode = stored.routingMode,
                bypassLan = stored.bypassLan,
            )
        }
        Result.success(profile)
    }

    suspend fun clearProfile() = mutex.withLock {
        stopStatsPolling()
        runCatching {
            backend.setTunnelState(
                tunnelName = TUNNEL_NAME,
                up = false,
                config = null,
                onStateChanged = ::onBackendTunnelStateChanged,
            )
        }
        settingsRepository.clearProfile()
        _vpnState.update {
            it.copy(
                status = WarpTunnelStatus.DISCONNECTED,
                isEnabled = false,
                profile = null,
                rxBytes = 0L,
                txBytes = 0L,
                errorMessage = null,
                traceResult = null,
            )
        }
    }

    suspend fun setRoutingMode(mode: WarpRoutingMode) = mutex.withLock {
        settingsRepository.setRoutingMode(mode)
        _vpnState.update { it.copy(routingMode = mode) }
        reapplyIfConnectedLocked()
    }

    suspend fun setBypassLan(bypass: Boolean) = mutex.withLock {
        settingsRepository.setBypassLan(bypass)
        _vpnState.update { it.copy(bypassLan = bypass) }
        reapplyIfConnectedLocked()
    }

    suspend fun setAutoConnectOnLaunch(autoConnect: Boolean) {
        settingsRepository.setAutoConnectOnLaunch(autoConnect)
        _vpnState.update { it.copy(autoConnectOnLaunch = autoConnect) }
    }

    suspend fun verifyWarpConnection(): Result<WarpTraceResult> {
        _vpnState.update { it.copy(isCheckingTrace = true, errorMessage = null) }
        val result = registrationClient.checkWarpTrace()
        _vpnState.update { current ->
            if (result.isSuccess) {
                current.copy(
                    isCheckingTrace = false,
                    traceResult = result.getOrNull(),
                )
            } else {
                current.copy(
                    isCheckingTrace = false,
                    errorMessage = result.exceptionOrNull()?.message,
                )
            }
        }
        return result
    }

    fun clearError() {
        _vpnState.update { it.copy(errorMessage = null) }
    }

    private suspend fun reapplyIfConnectedLocked() {
        if (!_vpnState.value.isConnected) return
        val stored = settingsRepository.getSettings()
        val profile = stored.profile ?: return
        startTunnelLocked(
            profile = profile,
            routingMode = stored.routingMode,
            bypassLan = stored.bypassLan,
        )
    }

    private suspend fun startTunnelLocked(
        profile: WarpProfile,
        routingMode: WarpRoutingMode,
        bypassLan: Boolean,
    ): WarpConnectResult {
        _vpnState.update {
            it.copy(
                status = WarpTunnelStatus.CONNECTING,
                profile = profile,
                errorMessage = null,
            )
        }

        return try {
            val wgConfig = WarpConfigBuilder.buildWireGuardConfig(
                profile = profile,
                routingMode = routingMode,
                bypassLan = bypassLan,
                appPackageName = appContext.packageName,
            )
            val resultingState = backend.setTunnelState(
                tunnelName = TUNNEL_NAME,
                up = true,
                config = wgConfig,
                onStateChanged = ::onBackendTunnelStateChanged,
            )
            if (resultingState == Tunnel.State.UP) {
                settingsRepository.setEnabled(true)
                _vpnState.update {
                    it.copy(
                        status = WarpTunnelStatus.CONNECTED,
                        isEnabled = true,
                        errorMessage = null,
                    )
                }
                startStatsPolling()
                scope.launch { verifyWarpConnection() }
                WarpConnectResult.Connected
            } else {
                val msg = "WireGuard tunnel did not reach UP state ($resultingState)."
                settingsRepository.setEnabled(false)
                _vpnState.update {
                    it.copy(
                        status = WarpTunnelStatus.ERROR,
                        isEnabled = false,
                        errorMessage = msg,
                    )
                }
                WarpConnectResult.Error(msg)
            }
        } catch (t: Throwable) {
            val msg = t.message ?: "Unable to start Cloudflare WARP tunnel."
            Log.e(TAG, "Failed to start WARP tunnel", t)
            settingsRepository.setEnabled(false)
            _vpnState.update {
                it.copy(
                    status = WarpTunnelStatus.ERROR,
                    isEnabled = false,
                    errorMessage = msg,
                )
            }
            WarpConnectResult.Error(msg)
        }
    }

    private fun onBackendTunnelStateChanged(newState: Tunnel.State) {
        _vpnState.update { current ->
            when (newState) {
                Tunnel.State.UP -> current.copy(
                    status = WarpTunnelStatus.CONNECTED,
                    isEnabled = true,
                    errorMessage = null,
                )
                Tunnel.State.DOWN -> {
                    if (current.status == WarpTunnelStatus.CONNECTING ||
                        current.status == WarpTunnelStatus.REGISTERING
                    ) {
                        current
                    } else {
                        stopStatsPolling()
                        current.copy(
                            status = WarpTunnelStatus.DISCONNECTED,
                            isEnabled = false,
                            rxBytes = 0L,
                            txBytes = 0L,
                        )
                    }
                }
                Tunnel.State.TOGGLE -> current
            }
        }
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                val stats = backend.getTrafficStats(TUNNEL_NAME)
                _vpnState.update { current ->
                    if (current.isConnected) {
                        current.copy(rxBytes = stats.rxBytes, txBytes = stats.txBytes)
                    } else {
                        current
                    }
                }
                delay(1_500L)
            }
        }
    }

    private fun stopStatsPolling() {
        statsJob?.cancel()
        statsJob = null
    }

    companion object {
        private const val TAG = "PureStreamWARP"
        const val TUNNEL_NAME = "purestream_warp"
    }
}
