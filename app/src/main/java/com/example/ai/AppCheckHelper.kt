package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HELPER_PREFS_NAME = "radha_appcheck_init"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "has_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveRecaptchaSiteKey(context)

        if (BuildConfig.DEBUG) {
            val helperPrefs = context.getSharedPreferences(HELPER_PREFS_NAME, Context.MODE_PRIVATE)
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is persisted before provider init.
                prefs.edit(commit = true) {
                    putString(DEBUG_SECRET_KEY, debugToken)
                }
                helperPrefs.edit(commit = true) {
                    putBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, true)
                }
                Log.d(TAG, "App Check debug secret configured successfully.")
                installDebugProvider()
            } else if (helperPrefs.getBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, false)) {
                Log.d(TAG, "Reusing previously configured App Check debug token.")
                installDebugProvider()
            } else if (!siteKey.isNullOrBlank()) {
                // Physical phone running a Debug APK (e.g. from GitHub Actions) has no registered
                // debug token in Intent extras; use reCAPTCHA Enterprise attestation instead of
                // generating an unregistered random debug UUID.
                Log.i(TAG, "No intent debug token; installing RecaptchaAppCheckProviderFactory for device.")
                installRecaptchaProvider(siteKey)
            } else {
                Log.w(TAG, "No debug token or recaptcha_site_key found; installing DebugAppCheckProviderFactory.")
                installDebugProvider()
            }
        } else {
            if (!siteKey.isNullOrBlank()) {
                installRecaptchaProvider(siteKey)
            } else {
                Log.e(TAG, "recaptcha_site_key resource string is missing or blank.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
}

private fun installDebugProvider() {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
}

private fun installRecaptchaProvider(siteKey: String) {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
}
