package com.example.vpn

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.warpDataStore by preferencesDataStore(name = "warp_vpn_settings")

class WarpSettingsRepository(
    private val context: Context,
) {
    private val keyDeviceId = stringPreferencesKey("warp_device_id")
    private val keyAccountId = stringPreferencesKey("warp_account_id")
    private val keyToken = stringPreferencesKey("warp_token")
    private val keyPrivateKey = stringPreferencesKey("warp_private_key")
    private val keyPublicKey = stringPreferencesKey("warp_public_key")
    private val keyPeerPublicKey = stringPreferencesKey("warp_peer_public_key")
    private val keyEndpointHost = stringPreferencesKey("warp_endpoint_host")
    private val keyAddressV4 = stringPreferencesKey("warp_address_v4")
    private val keyAddressV6 = stringPreferencesKey("warp_address_v6")
    private val keyDnsServers = stringPreferencesKey("warp_dns_servers")
    private val keyMtu = intPreferencesKey("warp_mtu")
    private val keyAccountType = stringPreferencesKey("warp_account_type")
    private val keyWarpPlus = booleanPreferencesKey("warp_plus")
    private val keyIsImportedConfig = booleanPreferencesKey("warp_is_imported")
    private val keyCreatedAtMs = longPreferencesKey("warp_created_at_ms")

    private val keyEnabled = booleanPreferencesKey("warp_enabled")
    private val keyRoutingMode = stringPreferencesKey("warp_routing_mode")
    private val keyBypassLan = booleanPreferencesKey("warp_bypass_lan")
    private val keyAutoConnectOnLaunch = booleanPreferencesKey("warp_auto_connect_on_launch")

    val settings: Flow<WarpStoredSettings> = context.warpDataStore.data.map { prefs ->
        val privateKey = prefs[keyPrivateKey].orEmpty()
        val peerPublicKey = prefs[keyPeerPublicKey].orEmpty()
        val endpoint = prefs[keyEndpointHost].orEmpty()
        val addrV4 = prefs[keyAddressV4].orEmpty()
        val addrV6 = prefs[keyAddressV6].orEmpty()
        val profile = if (privateKey.isNotBlank() && peerPublicKey.isNotBlank() && endpoint.isNotBlank()) {
            WarpProfile(
                deviceId = prefs[keyDeviceId].orEmpty(),
                accountId = prefs[keyAccountId].orEmpty(),
                token = prefs[keyToken].orEmpty(),
                privateKey = privateKey,
                publicKey = prefs[keyPublicKey].orEmpty(),
                peerPublicKey = peerPublicKey,
                endpointHost = endpoint,
                addressV4 = addrV4,
                addressV6 = addrV6,
                dnsServers = prefs[keyDnsServers]?.takeIf { it.isNotBlank() }
                    ?: WarpProfile.DEFAULT_WARP_DNS,
                mtu = (prefs[keyMtu] ?: WarpProfile.DEFAULT_WARP_MTU).coerceIn(1200, 1500),
                accountType = prefs[keyAccountType]?.takeIf { it.isNotBlank() } ?: "free",
                warpPlus = prefs[keyWarpPlus] ?: false,
                isImportedConfig = prefs[keyIsImportedConfig] ?: false,
                createdAtMs = prefs[keyCreatedAtMs] ?: 0L,
            ).takeIf { it.isValid }
        } else {
            null
        }

        val routingModeName = prefs[keyRoutingMode]
        val routingMode = WarpRoutingMode.entries.firstOrNull { it.name == routingModeName }
            ?: WarpRoutingMode.APP_ONLY

        WarpStoredSettings(
            profile = profile,
            isEnabled = prefs[keyEnabled] ?: false,
            routingMode = routingMode,
            bypassLan = prefs[keyBypassLan] ?: true,
            autoConnectOnLaunch = prefs[keyAutoConnectOnLaunch] ?: false,
        )
    }

    suspend fun getSettings(): WarpStoredSettings = settings.first()

    suspend fun saveProfile(profile: WarpProfile) {
        context.warpDataStore.edit { prefs ->
            prefs[keyDeviceId] = profile.deviceId
            prefs[keyAccountId] = profile.accountId
            prefs[keyToken] = profile.token
            prefs[keyPrivateKey] = profile.privateKey
            prefs[keyPublicKey] = profile.publicKey
            prefs[keyPeerPublicKey] = profile.peerPublicKey
            prefs[keyEndpointHost] = profile.endpointHost
            prefs[keyAddressV4] = profile.addressV4
            prefs[keyAddressV6] = profile.addressV6
            prefs[keyDnsServers] = profile.dnsServers
            prefs[keyMtu] = profile.mtu
            prefs[keyAccountType] = profile.accountType
            prefs[keyWarpPlus] = profile.warpPlus
            prefs[keyIsImportedConfig] = profile.isImportedConfig
            prefs[keyCreatedAtMs] = profile.createdAtMs
        }
    }

    suspend fun clearProfile() {
        context.warpDataStore.edit { prefs ->
            prefs.remove(keyDeviceId)
            prefs.remove(keyAccountId)
            prefs.remove(keyToken)
            prefs.remove(keyPrivateKey)
            prefs.remove(keyPublicKey)
            prefs.remove(keyPeerPublicKey)
            prefs.remove(keyEndpointHost)
            prefs.remove(keyAddressV4)
            prefs.remove(keyAddressV6)
            prefs.remove(keyDnsServers)
            prefs.remove(keyMtu)
            prefs.remove(keyAccountType)
            prefs.remove(keyWarpPlus)
            prefs.remove(keyIsImportedConfig)
            prefs.remove(keyCreatedAtMs)
            prefs[keyEnabled] = false
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.warpDataStore.edit { prefs ->
            prefs[keyEnabled] = enabled
        }
    }

    suspend fun setRoutingMode(mode: WarpRoutingMode) {
        context.warpDataStore.edit { prefs ->
            prefs[keyRoutingMode] = mode.name
        }
    }

    suspend fun setBypassLan(bypass: Boolean) {
        context.warpDataStore.edit { prefs ->
            prefs[keyBypassLan] = bypass
        }
    }

    suspend fun setAutoConnectOnLaunch(autoConnect: Boolean) {
        context.warpDataStore.edit { prefs ->
            prefs[keyAutoConnectOnLaunch] = autoConnect
        }
    }
}
