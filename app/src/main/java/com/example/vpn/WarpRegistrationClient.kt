package com.example.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class WarpRegistrationClient(
    private val okHttpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val traceUrl: String = DEFAULT_TRACE_URL,
) {
    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
    private val random = SecureRandom()

    suspend fun registerFreeProfile(nowMs: Long = System.currentTimeMillis()): Result<WarpProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val keyPair = WarpConfigBuilder.generateKeyPair()
                val privateKey = keyPair.privateKey.toBase64()
                val publicKey = keyPair.publicKey.toBase64()

                val installId = randomAlphaNum(22)
                val fcmToken = "$installId:APA91b${randomAlphaNum(128)}"
                val tos = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC))

                val payload = JSONObject().apply {
                    put("key", publicKey)
                    put("install_id", installId)
                    put("fcm_token", fcmToken)
                    put("tos", tos)
                    put("model", "Android TV")
                    put("serial_number", installId)
                    put("locale", "en_US")
                }.toString()

                var lastError: Throwable? = null
                var registeredJson: JSONObject? = null
                var activeApiVersion = API_VERSIONS.first()

                for (apiVersion in API_VERSIONS) {
                    activeApiVersion = apiVersion
                    val regUrl = "${baseUrl.trimEnd('/')}/$apiVersion/reg"
                    val request = Request.Builder()
                        .url(regUrl)
                        .header("CF-Client-Version", CF_CLIENT_VERSION)
                        .header("User-Agent", WARP_USER_AGENT)
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .post(payload.toRequestBody(jsonMediaType))
                        .build()

                    val attempt = runCatching {
                        okHttpClient.newCall(request).execute().use { response ->
                            val bodyStr = response.body?.string().orEmpty()
                            if (!response.isSuccessful) {
                                error("Cloudflare WARP registration returned HTTP ${response.code}")
                            }
                            JSONObject(bodyStr)
                        }
                    }
                    if (attempt.isSuccess) {
                        registeredJson = attempt.getOrThrow()
                        break
                    } else {
                        lastError = attempt.exceptionOrNull()
                    }
                }

                val regJson = registeredJson ?: throw (lastError ?: IllegalStateException("WARP registration failed."))
                val deviceId = regJson.optString("id").trim()
                val token = regJson.optString("token").trim()

                val finalJson = if (deviceId.isNotBlank() && token.isNotBlank()) {
                    enableWarpOnRegistration(
                        apiVersion = activeApiVersion,
                        deviceId = deviceId,
                        token = token,
                    ).getOrDefault(regJson)
                } else {
                    regJson
                }

                parseRegistrationResponse(
                    json = finalJson,
                    privateKey = privateKey,
                    publicKey = publicKey,
                    fallbackDeviceId = deviceId,
                    fallbackToken = token,
                    nowMs = nowMs,
                )
            }
        }

    suspend fun applyLicenseKey(
        profile: WarpProfile,
        licenseKey: String,
    ): Result<WarpProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanLicense = licenseKey.trim()
            require(cleanLicense.isNotBlank()) { "License key cannot be empty." }
            require(profile.deviceId.isNotBlank() && profile.token.isNotBlank()) {
                "Register a WARP profile before applying a WARP+ license key."
            }

            val payload = JSONObject().apply {
                put("license", cleanLicense)
            }.toString()

            var lastError: Throwable? = null
            var updatedJson: JSONObject? = null
            for (apiVersion in API_VERSIONS) {
                val url = "${baseUrl.trimEnd('/')}/$apiVersion/reg/${profile.deviceId}/account"
                val request = Request.Builder()
                    .url(url)
                    .header("CF-Client-Version", CF_CLIENT_VERSION)
                    .header("User-Agent", WARP_USER_AGENT)
                    .header("Authorization", "Bearer ${profile.token}")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .put(payload.toRequestBody(jsonMediaType))
                    .build()

                val attempt = runCatching {
                    okHttpClient.newCall(request).execute().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            error("WARP+ license update returned HTTP ${response.code}")
                        }
                        JSONObject(bodyStr)
                    }
                }
                if (attempt.isSuccess) {
                    updatedJson = attempt.getOrThrow()
                    break
                } else {
                    lastError = attempt.exceptionOrNull()
                }
            }

            val json = updatedJson ?: throw (lastError ?: IllegalStateException("Unable to apply WARP+ license."))
            val accountObj = json.optJSONObject("account") ?: json
            val accountType = accountObj.optString("account_type", profile.accountType)
            val isWarpPlus = accountObj.optBoolean("warp_plus", profile.warpPlus)
            profile.copy(
                accountId = accountObj.optString("id", profile.accountId),
                accountType = accountType,
                warpPlus = isWarpPlus,
            )
        }
    }

    suspend fun checkWarpTrace(nowMs: Long = System.currentTimeMillis()): Result<WarpTraceResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(traceUrl)
                    .header("User-Agent", "PureStream/1.0")
                    .get()
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Trace check returned HTTP ${response.code}")
                    }
                    val body = response.body?.string().orEmpty()
                    parseTraceBody(body, nowMs)
                }
            }
        }

    private fun enableWarpOnRegistration(
        apiVersion: String,
        deviceId: String,
        token: String,
    ): Result<JSONObject> = runCatching {
        val url = "${baseUrl.trimEnd('/')}/$apiVersion/reg/$deviceId"
        val body = JSONObject().apply { put("warp_enabled", true) }.toString()
        val request = Request.Builder()
            .url(url)
            .header("CF-Client-Version", CF_CLIENT_VERSION)
            .header("User-Agent", WARP_USER_AGENT)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json; charset=UTF-8")
            .patch(body.toRequestBody(jsonMediaType))
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("WARP activation returned HTTP ${response.code}")
            }
            JSONObject(raw)
        }
    }

    internal fun parseRegistrationResponse(
        json: JSONObject,
        privateKey: String,
        publicKey: String,
        fallbackDeviceId: String = "",
        fallbackToken: String = "",
        nowMs: Long = System.currentTimeMillis(),
    ): WarpProfile {
        val deviceId = json.optString("id").ifBlank { fallbackDeviceId }
        val token = json.optString("token").ifBlank { fallbackToken }
        val accountObj = json.optJSONObject("account")
        val accountId = accountObj?.optString("id").orEmpty()
        val accountType = accountObj?.optString("account_type", "free")?.ifBlank { "free" } ?: "free"
        val warpPlus = accountObj?.optBoolean("warp_plus", false) ?: false

        val configObj = json.optJSONObject("config")
        val peers = configObj?.optJSONArray("peers")
        val firstPeer = if (peers != null && peers.length() > 0) peers.optJSONObject(0) else null
        val peerPublicKey = firstPeer?.optString("public_key").orEmpty()
            .ifBlank { WarpProfile.DEFAULT_WARP_PEER_PUBLIC_KEY }
        val endpointObj = firstPeer?.optJSONObject("endpoint")
        val endpointHost = endpointObj?.optString("host").orEmpty()
            .ifBlank { endpointObj?.optString("v4").orEmpty() }
            .ifBlank { WarpProfile.DEFAULT_WARP_ENDPOINT }
            .let { WarpConfigBuilder.normalizeEndpoint(it) }

        val addressesObj = configObj?.optJSONObject("interface")?.optJSONObject("addresses")
        val addrV4 = addressesObj?.optString("v4").orEmpty()
            .ifBlank { WarpProfile.DEFAULT_WARP_IPV4 }
            .let { WarpConfigBuilder.normalizeCidrV4(it) }
        val addrV6 = addressesObj?.optString("v6").orEmpty()
            .let { if (it.isNotBlank()) WarpConfigBuilder.normalizeCidrV6(it) else "" }

        return WarpProfile(
            deviceId = deviceId,
            accountId = accountId,
            token = token,
            privateKey = privateKey,
            publicKey = publicKey,
            peerPublicKey = peerPublicKey,
            endpointHost = endpointHost,
            addressV4 = addrV4,
            addressV6 = addrV6,
            dnsServers = WarpProfile.DEFAULT_WARP_DNS,
            mtu = WarpProfile.DEFAULT_WARP_MTU,
            accountType = accountType,
            warpPlus = warpPlus,
            isImportedConfig = false,
            createdAtMs = nowMs,
        )
    }

    internal fun parseTraceBody(
        body: String,
        nowMs: Long = System.currentTimeMillis(),
    ): WarpTraceResult {
        val map = mutableMapOf<String, String>()
        body.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        val warp = map["warp"].orEmpty().lowercase()
        val colo = map["colo"].orEmpty()
        val ip = map["ip"].orEmpty()
        return WarpTraceResult(
            isWarpActive = warp == "on" || warp == "plus",
            warpModeLabel = when (warp) {
                "plus" -> "WARP+"
                "on" -> "WARP On"
                "off" -> "Off"
                else -> warp.ifBlank { "Unknown" }
            },
            colo = colo,
            clientIp = ip,
            checkedAtMs = nowMs,
        )
    }

    private fun randomAlphaNum(length: Int): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return buildString(length) {
            repeat(length) {
                append(chars[random.nextInt(chars.length)])
            }
        }
    }

    companion object {
        private const val DEFAULT_BASE_URL = "https://api.cloudflareclient.com"
        private const val DEFAULT_TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
        private const val CF_CLIENT_VERSION = "a-6.10-2158"
        private const val WARP_USER_AGENT = "okhttp/3.12.1"
        private val API_VERSIONS = listOf("v0a2158", "v0i1909051800")
    }
}
