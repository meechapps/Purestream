package com.example.assistant

import com.example.R
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.TimeoutCancellationException

const val ASSISTANT_LOG_TAG = "PureStreamAssistant"

enum class AssistantErrorCategory {
    APP_CHECK,
    API_NOT_ENABLED,
    MODEL_NOT_FOUND,
    QUOTA_EXCEEDED,
    PERMISSION_DENIED,
    NO_NETWORK,
    TIMEOUT,
    GENERIC,
}

data class MappedAssistantError(
    val category: AssistantErrorCategory,
    val messageResId: Int,
    val safeDetails: String,
)

private val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
private val GOOGLE_API_KEY_REGEX = Regex("AIza[0-9A-Za-z_-]{16,}")
private val BEARER_TOKEN_REGEX = Regex("Bearer\\s+[A-Za-z0-9._~+/=-]+", RegexOption.IGNORE_CASE)
private val JWT_REGEX = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)?")
private val QUERY_SECRET_REGEX = Regex(
    "(?i)\\b(api_?key|key|access_token|id_token|token|secret|password|auth)\\s*=\\s*[^&\\s,;)]+",
)
private val APP_CHECK_HEADER_REGEX = Regex(
    "(?i)(x-firebase-appcheck(?:-[a-z-]+)?\\s*[:=]\\s*)\\S+",
)

private const val MAX_DETAILS_LENGTH = 400

fun mapAssistantError(error: Throwable): MappedAssistantError {
    val category = classifyAssistantError(error)
    val messageResId = when (category) {
        AssistantErrorCategory.APP_CHECK -> R.string.assistant_error_app_check
        AssistantErrorCategory.API_NOT_ENABLED -> R.string.assistant_error_api_not_enabled
        AssistantErrorCategory.MODEL_NOT_FOUND -> R.string.assistant_error_model_not_found
        AssistantErrorCategory.QUOTA_EXCEEDED -> R.string.assistant_error_quota
        AssistantErrorCategory.PERMISSION_DENIED -> R.string.assistant_error_permission_denied
        AssistantErrorCategory.NO_NETWORK -> R.string.assistant_error_no_internet
        AssistantErrorCategory.TIMEOUT -> R.string.assistant_error_timeout
        AssistantErrorCategory.GENERIC -> R.string.assistant_error_generic
    }
    return MappedAssistantError(
        category = category,
        messageResId = messageResId,
        safeDetails = formatSafeErrorDetails(error),
    )
}

fun classifyAssistantError(error: Throwable): AssistantErrorCategory {
    val chain = generateSequence(error) { it.cause }.take(12).toList()
    val combinedLower = chain.joinToString("\n") { throwable ->
        "${throwable::class.simpleName.orEmpty()}: ${throwable.message.orEmpty()}"
    }.lowercase()

    // 1. Network connectivity failures (including wrapped UnknownHostException / ConnectException)
    val hasNetworkException = chain.any {
        it is UnknownHostException ||
            it is ConnectException ||
            it is NoRouteToHostException ||
            it is SocketException
    }
    val hasNetworkMessage = "unable to resolve host" in combinedLower ||
        "no address associated with hostname" in combinedLower ||
        "failed to connect" in combinedLower ||
        "network is unreachable" in combinedLower ||
        "software caused connection abort" in combinedLower ||
        "connection refused" in combinedLower ||
        "connection reset" in combinedLower ||
        "no internet" in combinedLower
    if (hasNetworkException || hasNetworkMessage) {
        return AssistantErrorCategory.NO_NETWORK
    }

    // 2. Timeouts
    val hasTimeoutException = chain.any {
        it is TimeoutCancellationException ||
            it is RequestTimeoutException ||
            it is SocketTimeoutException
    }
    if (hasTimeoutException || "deadline exceeded" in combinedLower || "timed out" in combinedLower) {
        return AssistantErrorCategory.TIMEOUT
    }

    // 3. App Check token / attestation failures (must run before generic 403 / permission denied)
    val isAppCheckFailure = chain.any {
        val simpleName = it::class.simpleName.orEmpty().lowercase()
        "appcheck" in simpleName
    } ||
        "app check" in combinedLower ||
        "appcheck" in combinedLower ||
        "app attestation" in combinedLower ||
        "attestation failed" in combinedLower ||
        "debug secret" in combinedLower ||
        "debug token" in combinedLower ||
        ("too many attempts" in combinedLower && "quota" !in combinedLower)
    if (isAppCheckFailure) {
        return AssistantErrorCategory.APP_CHECK
    }

    // 4. Firebase AI Logic API not enabled / deactivated (must run before generic 403 / permission denied)
    val hasServiceDisabled = chain.any { it is ServiceDisabledException }
    val hasApiDisabledMessage = "service_disabled" in combinedLower ||
        "service disabled" in combinedLower ||
        "api has not been used in project" in combinedLower ||
        "or it is disabled" in combinedLower ||
        "firebase ai logic has been deactivated" in combinedLower ||
        ("firebase ai logic" in combinedLower &&
            ("not enabled" in combinedLower || "disabled" in combinedLower)) ||
        (("firebasevertexai" in combinedLower || "generativelanguage" in combinedLower) &&
            ("not enabled" in combinedLower || "disabled" in combinedLower))
    if (hasServiceDisabled || hasApiDisabledMessage) {
        return AssistantErrorCategory.API_NOT_ENABLED
    }

    // 5. Model not found (404 / unsupported model)
    val hasModelNotFound = "404" in combinedLower ||
        "not_found" in combinedLower ||
        "model not found" in combinedLower ||
        "is not found" in combinedLower ||
        "not supported for generatecontent" in combinedLower ||
        "unknown model" in combinedLower
    if (hasModelNotFound) {
        return AssistantErrorCategory.MODEL_NOT_FOUND
    }

    // 6. Quota / rate limit exceeded (429 / ResourceExhausted)
    val hasQuotaException = chain.any { it is QuotaExceededException }
    val hasQuotaMessage = "429" in combinedLower ||
        "quota" in combinedLower ||
        "resource_exhausted" in combinedLower ||
        "resource exhausted" in combinedLower ||
        "rate limit" in combinedLower ||
        "too many requests" in combinedLower
    if (hasQuotaException || hasQuotaMessage) {
        return AssistantErrorCategory.QUOTA_EXCEEDED
    }

    // 7. Permission denied / invalid credentials (403 / 401 / InvalidAPIKeyException)
    val hasInvalidKeyException = chain.any { it is InvalidAPIKeyException }
    val hasPermissionDenied = "permission_denied" in combinedLower ||
        "permission denied" in combinedLower ||
        "caller does not have permission" in combinedLower ||
        "api key not valid" in combinedLower ||
        "api_key_invalid" in combinedLower ||
        "unauthorized" in combinedLower ||
        "unauthenticated" in combinedLower ||
        "forbidden" in combinedLower ||
        Regex("\\b(?:401|403)\\b").containsMatchIn(combinedLower)
    if (hasInvalidKeyException || hasPermissionDenied) {
        return AssistantErrorCategory.PERMISSION_DENIED
    }

    // Fallback check for generic IOException / ServerException unavailable
    if (chain.any { it is IOException } ||
        (chain.any { it is ServerException } && "unavailable" in combinedLower && "503" !in combinedLower)
    ) {
        return AssistantErrorCategory.NO_NETWORK
    }

    return AssistantErrorCategory.GENERIC
}

fun formatSafeErrorDetails(error: Throwable): String {
    val chain = generateSequence(error) { it.cause }.take(12).toList()
    val primary = chain.first()
    val primaryType = primary::class.simpleName ?: "Exception"
    val primaryMsg = sanitizeDiagnosticText(primary.message)

    val parts = mutableListOf<String>()
    parts += if (primaryMsg.isNotBlank()) "$primaryType: $primaryMsg" else primaryType

    val distinctCause = chain.drop(1).lastOrNull { cause ->
        val causeMsg = sanitizeDiagnosticText(cause.message)
        causeMsg.isNotBlank() && causeMsg != primaryMsg
    } ?: chain.drop(1).lastOrNull()

    if (distinctCause != null && distinctCause !== primary) {
        val causeType = distinctCause::class.simpleName ?: "Throwable"
        val causeMsg = sanitizeDiagnosticText(distinctCause.message)
        val causeSummary = if (causeMsg.isNotBlank()) "$causeType: $causeMsg" else causeType
        if (causeSummary != parts.first()) {
            parts += "Caused by $causeSummary"
        }
    }

    val combined = parts.joinToString(" | ")
    return if (combined.length > MAX_DETAILS_LENGTH) {
        combined.take(MAX_DETAILS_LENGTH - 1).trimEnd() + "…"
    } else {
        combined
    }
}

internal fun sanitizeDiagnosticText(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
        .replace(URL_REGEX, "[URL redacted]")
        .replace(GOOGLE_API_KEY_REGEX, "[REDACTED]")
        .replace(BEARER_TOKEN_REGEX, "Bearer [REDACTED]")
        .replace(JWT_REGEX, "[REDACTED]")
        .replace(QUERY_SECRET_REGEX) { match -> "${match.groupValues[1]}=[REDACTED]" }
        .replace(APP_CHECK_HEADER_REGEX) { match -> "${match.groupValues[1]}[REDACTED]" }
        .replace(Regex("\\s+"), " ")
        .trim()
}
