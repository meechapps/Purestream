package com.example.assistant

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

/**
 * Checks whether Firebase and the assistant backend are available and configured.
 * When google-services.json is absent or Firebase cannot initialize, returns false
 * so the app gracefully operates without Firebase and hides assistant UI affordances.
 */
object AssistantAvailability {
    @Volatile
    private var cachedAvailable: Boolean? = null

    fun isConfigured(context: Context): Boolean {
        cachedAvailable?.let { return it }
        val configured = checkConfigured(context.applicationContext ?: context)
        cachedAvailable = configured
        return configured
    }

    /**
     * Visible for testing to set or reset availability state.
     */
    fun setConfiguredForTesting(configured: Boolean?) {
        cachedAvailable = configured
    }

    private fun checkConfigured(context: Context): Boolean {
        return try {
            val app = if (FirebaseApp.getApps(context).isEmpty()) {
                runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
            } else {
                runCatching { FirebaseApp.getInstance() }.getOrNull()
            }
            if (app == null) {
                Log.i(ASSISTANT_LOG_TAG, "FirebaseApp is not initialized (no google-services.json). Assistant is disabled.")
                return false
            }
            val projectId = app.options.projectId
            val appId = app.options.applicationId
            val apiKey = app.options.apiKey
            if (projectId.isNullOrBlank() || appId.isNullOrBlank() || apiKey.isNullOrBlank() || projectId == "remixed-project-id") {
                Log.i(ASSISTANT_LOG_TAG, "Firebase options are incomplete. Assistant is disabled.")
                return false
            }
            true
        } catch (t: Throwable) {
            Log.i(ASSISTANT_LOG_TAG, "Assistant backend cannot initialize: ${t.message}")
            false
        }
    }
}
