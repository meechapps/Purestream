package com.example.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@SuppressLint("ApplySharedPref", "DiscouragedApi")
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
        } else {
            runCatching { FirebaseApp.getInstance() }.getOrNull()
        }

        if (app == null) {
            Log.i(TAG, "FirebaseApp is not configured. Skipping App Check.")
            return
        }

        if (BuildConfig.DEBUG) {
            val persistenceKey = app.persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE,
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() ensures the debug secret is persisted before provider init.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured from launch intent.")
            } else {
                Log.d(TAG, "No debug token in launch intent; using DebugAppCheckProvider stored/generated secret.")
            }

            val appCheck = FirebaseAppCheck.getInstance()
            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.i(
                ASSISTANT_LOG_TAG,
                "Firebase project=${app.options.projectId.orEmpty()} | App Check provider=DebugAppCheckProviderFactory",
            )

            // Trigger debug provider initialization so it generates/persists its debug secret
            // and prints it to Logcat immediately rather than waiting for the first chat message.
            appCheck.getAppCheckToken(false)
                .addOnSuccessListener {
                    val storedSecret = prefs.getString(DEBUG_SECRET_KEY, null)
                    if (!storedSecret.isNullOrBlank()) {
                        Log.i(
                            ASSISTANT_LOG_TAG,
                            "App Check debug token verified. Debug secret (allowlist in Firebase Console): $storedSecret",
                        )
                    } else {
                        Log.i(ASSISTANT_LOG_TAG, "App Check debug token obtained successfully.")
                    }
                }
                .addOnFailureListener { error ->
                    val storedSecret = prefs.getString(DEBUG_SECRET_KEY, null)
                    if (!storedSecret.isNullOrBlank()) {
                        Log.w(
                            ASSISTANT_LOG_TAG,
                            "App Check debug secret (add to Firebase Console -> App Check allowlist): $storedSecret",
                        )
                    }
                    Log.e(
                        ASSISTANT_LOG_TAG,
                        "App Check debug token fetch failed (${error::class.simpleName}): ${error.message}",
                        error,
                    )
                }
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(ASSISTANT_LOG_TAG, "Failed to initialize Firebase App Check", e)
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
