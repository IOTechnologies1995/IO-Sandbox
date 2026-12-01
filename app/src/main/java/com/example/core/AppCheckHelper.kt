package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckInitSnapshot(
    val configured: Boolean = false,
    val providerName: String = "Not configured",
    val debugTokenInjected: Boolean = false,
    val statusDetail: String = "Pending initialization",
    val errorMessage: String? = null,
)

object AppCheckStatusTracker {
    @Volatile
    var snapshot: AppCheckInitSnapshot = AppCheckInitSnapshot()
        internal set
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // 1. Ensure FirebaseApp is initialized
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.AXIS_DISTRIBUTION) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
                configured = true,
                providerName = "Play Integrity (AXIS)",
                statusDetail = "Provider installed; live attestation not yet verified",
            )
            return
        }
        if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from Intent extra
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val tokenInjected = !debugToken.isNullOrEmpty()

            if (tokenInjected) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // CRITICAL: MUST use commit() instead of apply() so the secret is written
                // synchronously before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
                configured = true,
                providerName = "DebugAppCheckProviderFactory (DEBUG)",
                debugTokenInjected = tokenInjected,
                statusDetail = if (tokenInjected) {
                    "Debug provider active with injected launch token"
                } else {
                    "Debug provider active (no launch intent token extra)"
                },
            )
        } else {
            // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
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
                    AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
                        configured = true,
                        providerName = "RecaptchaAppCheckProviderFactory (RELEASE)",
                        debugTokenInjected = false,
                        statusDetail = "reCAPTCHA Enterprise provider active",
                    )
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
                        configured = false,
                        providerName = "reCAPTCHA Enterprise (Misconfigured)",
                        statusDetail = "recaptcha_site_key string resource is blank",
                        errorMessage = "Missing reCAPTCHA Enterprise site key.",
                    )
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
                    configured = false,
                    providerName = "reCAPTCHA Enterprise (Missing)",
                    statusDetail = "recaptcha_site_key string resource not found",
                    errorMessage = "Missing recaptcha_site_key resource.",
                )
            }
        }
    } catch (e: Exception) {
        // Log explicitly to keep App Check attestation failures visible
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        AppCheckStatusTracker.snapshot = AppCheckInitSnapshot(
            configured = false,
            providerName = "Initialization Failed",
            statusDetail = e.localizedMessage ?: "App Check initialization threw an exception",
            errorMessage = e.localizedMessage ?: e.toString(),
        )
    }
}
