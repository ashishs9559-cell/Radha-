package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HELPER_PREFS_NAME = "radha_appcheck_init"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "has_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckLock = Any()

@Volatile
private var isProviderInstalled = false

@Volatile
private var lastInstalledDebugToken: String? = null

@Volatile
var activeAppCheckProvider: String = "Uninitialized"
    private set

@Volatile
var lastAppCheckInitError: String? = null
    private set

@Volatile
private var cachedSigningSha256: String? = null

/**
 * Configures Firebase App Check exactly once per process (except when a new Debug Intent token
 * arrives in Debug builds). Always uses reCAPTCHA Enterprise in Release builds — never Debug.
 *
 * Background service note: WakeWordService does not call this helper because launch Intent extras
 * are only available in MainActivity.onCreate(). Callers should pass application-safe context.
 */
@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val appContext = context.applicationContext
    synchronized(appCheckLock) {
        try {
            if (cachedSigningSha256 == null) {
                cachedSigningSha256 = resolveSigningSha256(appContext)
                Log.i(TAG, "APK signing SHA-256: ${cachedSigningSha256 ?: "unavailable"}")
            }

            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }

            val siteKey = resolveRecaptchaSiteKey(appContext)

            if (BuildConfig.DEBUG) {
                val helperPrefs = appContext.getSharedPreferences(HELPER_PREFS_NAME, Context.MODE_PRIVATE)
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

                if (!debugToken.isNullOrEmpty()) {
                    if (isProviderInstalled && debugToken == lastInstalledDebugToken) {
                        Log.d(TAG, "App Check already initialized with matching debug token; skipping duplicate init.")
                        return
                    }
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = appContext.getSharedPreferences(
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
                    lastInstalledDebugToken = debugToken
                    lastAppCheckInitError = null
                    Log.d(TAG, "App Check debug secret configured successfully.")
                    installDebugProvider("Debug(Intent)")
                } else {
                    if (isProviderInstalled) {
                        Log.d(TAG, "App Check provider already installed ($activeAppCheckProvider); skipping duplicate init.")
                        return
                    }
                    lastAppCheckInitError = null
                    if (helperPrefs.getBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, false)) {
                        Log.d(TAG, "Reusing previously configured App Check debug token.")
                        installDebugProvider("Debug(Saved)")
                    } else if (!siteKey.isNullOrBlank()) {
                        // Physical phone running a Debug APK without an emulator Intent debug token:
                        // use reCAPTCHA Enterprise instead of generating an unregistered random UUID.
                        Log.i(TAG, "No intent debug token; installing RecaptchaAppCheckProviderFactory for device.")
                        installRecaptchaProvider(siteKey, "reCAPTCHA(DebugFallback)")
                    } else {
                        Log.w(TAG, "No debug token or recaptcha_site_key found; installing DebugAppCheckProviderFactory.")
                        installDebugProvider("Debug(NoKey)")
                    }
                }
            } else {
                // Release build: strictly reCAPTCHA Enterprise only — NEVER DebugProvider.
                if (isProviderInstalled) {
                    Log.d(TAG, "App Check provider already installed ($activeAppCheckProvider); skipping duplicate init.")
                    return
                }
                lastAppCheckInitError = null
                if (!siteKey.isNullOrBlank()) {
                    installRecaptchaProvider(siteKey, "reCAPTCHA(Release)")
                } else {
                    lastAppCheckInitError = "recaptcha_site_key missing"
                    activeAppCheckProvider = "MissingSiteKey"
                    Log.e(TAG, "recaptcha_site_key resource string is missing or blank.")
                }
            }
        } catch (e: Exception) {
            lastAppCheckInitError = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
            if (!isProviderInstalled) {
                activeAppCheckProvider = "InitError"
            }
            Log.e(TAG, "Failed to initialize Firebase App Check", e)
        }
    }
}

/**
 * Fetches an App Check token diagnostic summary only after an App Check failure so the real
 * underlying provider error (e.g. HTTP 403 App attestation failed), active provider, and actual
 * APK signing SHA-256 are clearly visible.
 */
suspend fun fetchAppCheckTokenDiagnostic(): String {
    val initErr = lastAppCheckInitError?.let { ", initErr=$it" }.orEmpty()
    val provider = activeAppCheckProvider
    val sha256 = cachedSigningSha256 ?: "unavailable"
    val initNote = if (!isProviderInstalled) ", warning=provider_not_installed_in_process" else ""
    val tokenResult = withTimeoutOrNull(8_000L) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false)
                    .addOnSuccessListener { token ->
                        val preview = if (token.token.isNotBlank()) "tokenOk(len=${token.token.length})" else "emptyToken"
                        if (cont.isActive) cont.resume(preview)
                    }
                    .addOnFailureListener { err ->
                        val rawMsg = err.message.orEmpty()
                        val hint = when {
                            rawMsg.contains("403", ignoreCase = true) ||
                                rawMsg.contains("attestation failed", ignoreCase = true) ->
                                " [HTTP_403_ATTESTATION_FAILED]"
                            rawMsg.contains("network", ignoreCase = true) ->
                                " [NETWORK_ERROR]"
                            else -> ""
                        }
                        val detail = "${err.javaClass.simpleName}: ${rawMsg.take(140)}$hint"
                        if (cont.isActive) cont.resume(detail)
                    }
            } catch (e: Exception) {
                val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(140)}"
                if (cont.isActive) cont.resume(detail)
            }
        }
    } ?: "tokenFetchTimeout"
    return "provider=$provider, sha256=$sha256$initNote$initErr, $tokenResult"
}

private fun resolveSigningSha256(context: Context): String? {
    return try {
        val pm = context.packageManager
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val signingInfo = info.signingInfo ?: return null
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signers?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNATURES
            )
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null

        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        digest.joinToString(":") { byte -> "%02X".format(byte) }
    } catch (e: Exception) {
        Log.w(TAG, "Unable to read APK signing SHA-256", e)
        null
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

private fun installDebugProvider(label: String) {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    isProviderInstalled = true
    activeAppCheckProvider = label
    Log.d(TAG, "DebugAppCheckProviderFactory installed ($label).")
}

private fun installRecaptchaProvider(siteKey: String, label: String) {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    isProviderInstalled = true
    activeAppCheckProvider = label
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed ($label).")
}
