package com.example.vpn

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.PureStreamTheme
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RoboConfig
import java.net.Inet4Address
import java.net.Inet6Address

@RunWith(RobolectricTestRunner::class)
@RoboConfig(sdk = [36])
class WarpVpnIntegrationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun configBuilder_buildsValidWireGuardConfig_withLanBypassAndAppSplitTunnel() {
        val kp = WarpConfigBuilder.generateKeyPair()
        val profile = WarpProfile(
            deviceId = "dev-1234567890",
            token = "secret-bearer-token",
            privateKey = kp.privateKey.toBase64(),
            publicKey = kp.publicKey.toBase64(),
            peerPublicKey = WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY,
            endpointHost = WarpProfile.DEFAULT_WARP_ENDPOINT,
            addressV4 = "172.16.0.2/32",
            addressV6 = "2606:4700:110::2/128",
        )

        // Ensure toString never leaks credentials
        val debugString = profile.toString()
        assertFalse(debugString.contains(profile.privateKey))
        assertFalse(debugString.contains("secret-bearer-token"))

        // APP_ONLY + bypassLan parses cleanly into WireGuard Config
        val appOnlyConfig = WarpConfigBuilder.buildWireGuardConfig(
            profile = profile,
            routingMode = WarpRoutingMode.APP_ONLY,
            bypassLan = true,
            appPackageName = "com.example.purestream",
        )
        assertTrue(appOnlyConfig.`interface`.includedApplications.contains("com.example.purestream"))
        val allowedIps = appOnlyConfig.peers.first().allowedIps
        val allowedStrings = allowedIps.map { it.toString() }
        assertFalse(allowedStrings.contains("0.0.0.0/0"))
        assertFalse(allowedStrings.contains("192.168.0.0/16"))
        assertFalse(allowedStrings.contains("10.0.0.0/8"))
        assertTrue(allowedIps.any { it.address is Inet6Address && it.mask == 3 })

        // ENTIRE_DEVICE + no LAN bypass uses full 0.0.0.0/0, ::/0
        val deviceConfig = WarpConfigBuilder.buildWireGuardConfig(
            profile = profile,
            routingMode = WarpRoutingMode.ENTIRE_DEVICE,
            bypassLan = false,
            appPackageName = "com.example.purestream",
        )
        assertTrue(deviceConfig.`interface`.includedApplications.isEmpty())
        val deviceAllowed = deviceConfig.peers.first().allowedIps
        assertTrue(deviceAllowed.any { it.address is Inet4Address && it.mask == 0 })
        assertTrue(deviceAllowed.any { it.address is Inet6Address && it.mask == 0 })

        // Masked text hides private key
        val maskedText = WarpConfigBuilder.buildConfigText(
            profile = profile,
            maskPrivateKey = true,
            includeAppRouting = false,
        )
        assertFalse(maskedText.contains(profile.privateKey))
        assertTrue(maskedText.contains("hidden"))

        // Importing full .conf round-trips cleanly
        val rawConf = WarpConfigBuilder.buildConfigText(
            profile = profile,
            maskPrivateKey = false,
            includeAppRouting = false,
        )
        val imported = WarpConfigBuilder.parseImportedConfig(rawConf)
        assertTrue(imported.isImportedConfig)
        assertEquals(profile.privateKey, imported.privateKey)
        assertEquals(profile.peerPublicKey, imported.peerPublicKey)
    }

    @Test
    fun registrationClient_registersAndActivatesWarp_andParsesTrace() = runBlocking {
        var patchCalled = false
        val client = buildMockClient { url, method ->
            when {
                url.endsWith("/reg") && method == "POST" -> {
                    """
                    {
                      "id": "reg-uuid-1234",
                      "token": "reg-secret-token",
                      "account": { "id": "acc-1", "account_type": "free", "warp_plus": false },
                      "config": {
                        "peers": [{
                          "public_key": "${WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY}",
                          "endpoint": { "host": "engage.cloudflareclient.com:2408" }
                        }],
                        "interface": {
                          "addresses": { "v4": "172.16.0.2", "v6": "2606:4700:110::2" }
                        }
                      }
                    }
                    """.trimIndent()
                }
                url.endsWith("/reg/reg-uuid-1234") && method == "PATCH" -> {
                    patchCalled = true
                    """
                    {
                      "id": "reg-uuid-1234",
                      "warp_enabled": true,
                      "account": { "id": "acc-1", "account_type": "free", "warp_plus": false },
                      "config": {
                        "peers": [{
                          "public_key": "${WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY}",
                          "endpoint": { "host": "engage.cloudflareclient.com:2408" }
                        }],
                        "interface": {
                          "addresses": { "v4": "172.16.0.2", "v6": "2606:4700:110::2" }
                        }
                      }
                    }
                    """.trimIndent()
                }
                url.contains("cdn-cgi/trace") -> {
                    "fl=123f\nip=104.28.1.99\ncolo=SJC\nwarp=on\n"
                }
                else -> "{}"
            }
        }

        val profileResult = client.registerFreeProfile()
        assertTrue(profileResult.isSuccess)
        assertTrue(patchCalled)
        val profile = profileResult.getOrThrow()
        assertEquals("reg-uuid-1234", profile.deviceId)
        assertEquals("172.16.0.2/32", profile.addressV4)
        assertEquals("2606:4700:110::2/128", profile.addressV6)

        val trace = client.checkWarpTrace().getOrThrow()
        assertTrue(trace.isWarpActive)
        assertEquals("SJC", trace.colo)
        assertEquals("104.28.1.99", trace.clientIp)
    }

    @Test
    fun repository_requestsPermissionThenAutoRegistersAndConnects() = runBlocking {
        val fakeBackend = FakeWireGuardBackendAdapter(needsPermission = true)
        val settingsRepo = WarpSettingsRepository(context)
        settingsRepo.clearProfile()
        val mockClient = buildMockClient { url, _ ->
            if (url.contains("cdn-cgi/trace")) {
                "colo=LAX\nwarp=on\nip=172.70.1.2\n"
            } else {
                """
                {
                  "id": "dev-abc",
                  "token": "tok-xyz",
                  "account": { "id": "acc-2", "account_type": "free", "warp_plus": false },
                  "config": {
                    "peers": [{
                      "public_key": "${WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY}",
                      "endpoint": { "host": "engage.cloudflareclient.com:2408" }
                    }],
                    "interface": {
                      "addresses": { "v4": "172.16.0.2", "v6": "" }
                    }
                  }
                }
                """.trimIndent()
            }
        }
        val repo = WarpVpnRepository(
            appContext = context,
            settingsRepository = settingsRepo,
            registrationClient = mockClient,
            backend = fakeBackend,
        )

        // First attempt returns NeedsVpnPermission
        val firstAttempt = repo.connect()
        assertTrue(firstAttempt is WarpConnectResult.NeedsVpnPermission)
        assertFalse(repo.vpnState.value.isConnected)

        // After user grants OS permission, connect registers & brings tunnel UP
        fakeBackend.needsPermission = false
        val secondAttempt = repo.connect(skipPermissionCheck = true)
        assertTrue(secondAttempt is WarpConnectResult.Connected)
        assertTrue(repo.vpnState.value.isConnected)
        assertNotNull(repo.vpnState.value.profile)
        assertEquals(1, fakeBackend.upCount)

        // Switching routing mode reapplies tunnel config while connected
        repo.setRoutingMode(WarpRoutingMode.ENTIRE_DEVICE)
        assertEquals(2, fakeBackend.upCount)
        assertTrue(fakeBackend.lastConfig?.`interface`?.includedApplications?.isEmpty() == true)

        // Disconnect brings tunnel DOWN
        repo.disconnect()
        assertFalse(repo.vpnState.value.isConnected)
        assertEquals(Tunnel.State.DOWN, fakeBackend.state)
    }

    @Test
    fun warpSettingsScreen_displaysStatusConnectsAndVerifiesTrace() {
        val fakeBackend = FakeWireGuardBackendAdapter(needsPermission = false)
        val settingsRepo = WarpSettingsRepository(context)
        runBlocking { settingsRepo.clearProfile() }
        val mockClient = buildMockClient { url, _ ->
            if (url.contains("cdn-cgi/trace")) {
                "colo=ORD\nwarp=on\nip=104.28.55.10\n"
            } else {
                """
                {
                  "id": "dev-ui-1",
                  "token": "tok-ui-1",
                  "account": { "id": "acc-ui", "account_type": "free", "warp_plus": false },
                  "config": {
                    "peers": [{
                      "public_key": "${WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY}",
                      "endpoint": { "host": "engage.cloudflareclient.com:2408" }
                    }],
                    "interface": {
                      "addresses": { "v4": "172.16.0.2", "v6": "" }
                    }
                  }
                }
                """.trimIndent()
            }
        }
        val repo = WarpVpnRepository(
            appContext = context,
            settingsRepository = settingsRepo,
            registrationClient = mockClient,
            backend = fakeBackend,
        )
        val viewModel = WarpSettingsViewModel(warpVpnRepository = repo)

        composeRule.setContent {
            PureStreamTheme {
                WarpSettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("warp_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("warp_connect_button").assertTextContains("Connect WARP")
        composeRule.onNodeWithTag("warp_connect_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("warp_trace_result").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("warp_connect_button").assertTextContains("Disconnect")
        composeRule.onNodeWithTag("warp_trace_result").assertTextContains("ORD", substring = true)
    }

    private fun buildMockClient(handler: (url: String, method: String) -> String): WarpRegistrationClient {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val body = handler(req.url.toString(), req.method)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return WarpRegistrationClient(
            okHttpClient = okHttp,
            baseUrl = "https://api.cloudflareclient.com",
            traceUrl = "https://www.cloudflare.com/cdn-cgi/trace",
        )
    }

    private class FakeWireGuardBackendAdapter(
        var needsPermission: Boolean,
    ) : WireGuardBackendAdapter {
        var state: Tunnel.State = Tunnel.State.DOWN
        var lastConfig: Config? = null
        var upCount: Int = 0

        override fun prepareVpnPermission(): Intent? {
            return if (needsPermission) Intent("android.net.VpnService.PREPARE") else null
        }

        override suspend fun setTunnelState(
            tunnelName: String,
            up: Boolean,
            config: Config?,
            onStateChanged: (Tunnel.State) -> Unit,
        ): Tunnel.State {
            state = if (up) {
                upCount++
                lastConfig = config
                Tunnel.State.UP
            } else {
                Tunnel.State.DOWN
            }
            onStateChanged(state)
            return state
        }

        override suspend fun getTrafficStats(tunnelName: String): TunnelTrafficStats {
            return if (state == Tunnel.State.UP) {
                TunnelTrafficStats(rxBytes = 204_800L, txBytes = 12_288L)
            } else {
                TunnelTrafficStats()
            }
        }
    }
}
