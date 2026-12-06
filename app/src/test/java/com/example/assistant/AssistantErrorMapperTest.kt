package com.example.assistant

import com.example.R
import java.net.ConnectException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantErrorMapperTest {

    private class FakeFirebaseAppCheckException(message: String) : Exception(message)

    private class FakeServerException(message: String) : Exception(message)

    @Test
    fun mapsAppCheckTokenFailureBeforePermissionDenied() {
        val error = FakeServerException(
            "Error returned from API. code: 403 body: PERMISSION_DENIED: To access this model, you must enforce Firebase App Check. Learn more: https://firebase.google.com/docs/ai-logic/app-check",
        )
        val mapped = mapAssistantError(error)
        assertEquals(AssistantErrorCategory.APP_CHECK, mapped.category)
        assertEquals(R.string.assistant_error_app_check, mapped.messageResId)
        assertFalse(mapped.safeDetails.contains("https://"))
    }

    @Test
    fun mapsWrappedAppCheckCause() {
        val wrapped = RuntimeException(
            "Something unexpected happened.",
            FakeFirebaseAppCheckException("Too many attempts."),
        )
        val mapped = mapAssistantError(wrapped)
        assertEquals(AssistantErrorCategory.APP_CHECK, mapped.category)
        assertEquals(R.string.assistant_error_app_check, mapped.messageResId)
        assertTrue(mapped.safeDetails.contains("FakeFirebaseAppCheckException"))
    }

    @Test
    fun mapsApiNotEnabledBeforePermissionDenied() {
        val error = FakeServerException(
            "PERMISSION_DENIED (403): Firebase AI Logic API has not been used in project 324920695061 before or it is disabled. Enable it by visiting https://console.developers.google.com/apis/api/firebasevertexai.googleapis.com/overview?project=324920695061",
        )
        val mapped = mapAssistantError(error)
        assertEquals(AssistantErrorCategory.API_NOT_ENABLED, mapped.category)
        assertEquals(R.string.assistant_error_api_not_enabled, mapped.messageResId)
        assertFalse(mapped.safeDetails.contains("https://"))
    }

    @Test
    fun mapsModelNotFound() {
        val error = FakeServerException(
            "404 NOT_FOUND: models/unknown-model is not found for API version v1beta",
        )
        val mapped = mapAssistantError(error)
        assertEquals(AssistantErrorCategory.MODEL_NOT_FOUND, mapped.category)
        assertEquals(R.string.assistant_error_model_not_found, mapped.messageResId)
    }

    @Test
    fun mapsQuotaExceeded() {
        val error = FakeServerException("429 RESOURCE_EXHAUSTED: Quota exceeded for quota metric")
        val mapped = mapAssistantError(error)
        assertEquals(AssistantErrorCategory.QUOTA_EXCEEDED, mapped.category)
        assertEquals(R.string.assistant_error_quota, mapped.messageResId)
    }

    @Test
    fun mapsPermissionDenied() {
        val error = FakeServerException("403 PERMISSION_DENIED: Caller does not have permission.")
        val mapped = mapAssistantError(error)
        assertEquals(AssistantErrorCategory.PERMISSION_DENIED, mapped.category)
        assertEquals(R.string.assistant_error_permission_denied, mapped.messageResId)
    }

    @Test
    fun mapsWrappedNoNetworkErrors() {
        val wrappedUnknownHost = RuntimeException(
            "Something unexpected happened.",
            UnknownHostException("Unable to resolve host \"firebasevertexai.googleapis.com\": No address associated with hostname"),
        )
        val mappedHost = mapAssistantError(wrappedUnknownHost)
        assertEquals(AssistantErrorCategory.NO_NETWORK, mappedHost.category)
        assertEquals(R.string.assistant_error_no_internet, mappedHost.messageResId)

        val wrappedConnect = RuntimeException("Failed", ConnectException("Failed to connect to /0.0.0.0:443"))
        assertEquals(AssistantErrorCategory.NO_NETWORK, mapAssistantError(wrappedConnect).category)
    }

    @Test
    fun redactsUrlsKeysAndTokensFromDiagnosticDetails() {
        val raw = RuntimeException(
            "Request to https://firebasevertexai.googleapis.com/v1/models/gemini?key=AIzaSyDummyKey123456789012345 " +
                "failed with Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.abc.def and x-firebase-appcheck: secret-jwt-value token=mySecretToken123",
        )
        val details = formatSafeErrorDetails(raw)
        assertFalse(details.contains("https://"))
        assertFalse(details.contains("http://"))
        assertFalse(details.contains("AIzaSyDummy"))
        assertFalse(details.contains("eyJhbGciOi"))
        assertFalse(details.contains("secret-jwt-value"))
        assertFalse(details.contains("mySecretToken123"))
        assertTrue(details.startsWith("RuntimeException:"))
    }
}
