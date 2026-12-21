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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HELPER_PREFS_NAME = "radha_appcheck_init"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "has_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
var activeAppCheckProvider: String = "Uninitialized"
    private set

@Volatile
var lastAppCheckInitError: String? = null
    private set

@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        lastAppCheckInitError = null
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
                installDebugProvider("Debug(Intent)")
            } else if (helperPrefs.getBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, false)) {
                Log.d(TAG, "Reusing previously configured App Check debug token.")
                installDebugProvider("Debug(Saved)")
            } else if (!siteKey.isNullOrBlank()) {
                // Physical phone running a Debug APK (e.g. from GitHub Actions) has no registered
                // debug token in Intent extras; use reCAPTCHA Enterprise attestation instead of
                // generating an unregistered random debug UUID.
                Log.i(TAG, "No intent debug token; installing RecaptchaAppCheckProviderFactory for device.")
                installRecaptchaProvider(siteKey, "reCAPTCHA(DebugFallback)")
            } else {
                Log.w(TAG, "No debug token or recaptcha_site_key found; installing DebugAppCheckProviderFactory.")
                installDebugProvider("Debug(NoKey)")
            }
        } else {
            if (!siteKey.isNullOrBlank()) {
                installRecaptchaProvider(siteKey, "reCAPTCHA(Release)")
            } else {
                lastAppCheckInitError = "recaptcha_site_key missing"
                activeAppCheckProvider = "MissingSiteKey"
                Log.e(TAG, "recaptcha_site_key resource string is missing or blank.")
            }
        }
    } catch (e: Exception) {
        lastAppCheckInitError = e.message ?: e.javaClass.simpleName
        activeAppCheckProvider = "InitError"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Fetches an App Check token diagnostic summary only after an App Check failure so the real
 * underlying provider error (e.g. reCAPTCHA, attestation 403, missing provider) is visible.
 */
suspend fun fetchAppCheckTokenDiagnostic(): String {
    val initErr = lastAppCheckInitError?.let { ", initErr=$it" }.orEmpty()
    val provider = activeAppCheckProvider
    val tokenResult = withTimeoutOrNull(8_000L) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false)
                    .addOnSuccessListener { token ->
                        val preview = if (token.token.isNotBlank()) "tokenOk(len=${token.token.length})" else "emptyToken"
                        if (cont.isActive) cont.resume(preview)
                    }
                    .addOnFailureListener { err ->
                        val detail = "${err.javaClass.simpleName}: ${err.message.orEmpty().take(120)}"
                        if (cont.isActive) cont.resume(detail)
                    }
            } catch (e: Exception) {
                val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(120)}"
                if (cont.isActive) cont.resume(detail)
            }
        }
    } ?: "tokenFetchTimeout"
    return "provider=$provider$initErr, $tokenResult"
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

private fun installDebugProvider(label: String) {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    activeAppCheckProvider = label
    Log.d(TAG, "DebugAppCheckProviderFactory installed ($label).")
}

private fun installRecaptchaProvider(siteKey: String, label: String) {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    activeAppCheckProvider = label
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed ($label).")
}
