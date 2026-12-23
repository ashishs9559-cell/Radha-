package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.math.ceil

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HELPER_PREFS_NAME = "radha_appcheck_init"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "has_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val DIAGNOSTIC_TIMEOUT_MS = 8_000L
private const val MAX_CONSECUTIVE_FAILURES = 4

// Cooldown schedules (in milliseconds) to prevent triggering / extending Firebase SDK
// "Too many attempts" throttling during repeated failures.
private val THROTTLE_COOLDOWN_MS = longArrayOf(60_000L, 120_000L, 300_000L)
private val ATTESTATION_COOLDOWN_MS = longArrayOf(30_000L, 60_000L, 120_000L)
private const val GENERIC_ERROR_COOLDOWN_MS = 15_000L

private val appCheckLock = Any()
private val diagnosticMutex = Mutex()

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

@Volatile
private var cooldownUntilElapsedMs: Long = 0L

@Volatile
private var consecutiveFailureCount: Int = 0

@Volatile
private var lastFailureSummary: String? = null

@Volatile
private var lastFailureKind: AppCheckFailureKind = AppCheckFailureKind.NONE

enum class AppCheckFailureKind {
    NONE,
    THROTTLED_TOO_MANY_ATTEMPTS,
    ATTESTATION_FAILED_403,
    NETWORK,
    OTHER
}

/**
 * Configures Firebase App Check exactly once per process (except when a new Debug Intent token
 * arrives in Debug builds). Always uses reCAPTCHA Enterprise in Release builds — never Debug.
 *
 * Call from MainActivity.onCreate() before setContent, ViewModels, or any Firebase operation.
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
                installReleaseRecaptchaIfNeeded(siteKey)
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
 * Ensures Release builds always have reCAPTCHA Enterprise App Check configured when a background
 * component (e.g. WakeWordService) starts in a fresh process before MainActivity.
 * Intentionally a no-op in Debug builds so MainActivity's launch Intent debug token flow is preserved.
 */
fun ensureReleaseAppCheckConfigured(context: Context) {
    if (BuildConfig.DEBUG) return
    val appContext = context.applicationContext
    synchronized(appCheckLock) {
        if (isProviderInstalled) return
        try {
            if (cachedSigningSha256 == null) {
                cachedSigningSha256 = resolveSigningSha256(appContext)
                Log.i(TAG, "Background APK signing SHA-256: ${cachedSigningSha256 ?: "unavailable"}")
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            val siteKey = resolveRecaptchaSiteKey(appContext)
            installReleaseRecaptchaIfNeeded(siteKey)
        } catch (e: Exception) {
            lastAppCheckInitError = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
            if (!isProviderInstalled) {
                activeAppCheckProvider = "InitError"
            }
            Log.e(TAG, "Failed to initialize Release Firebase App Check from background component", e)
        }
    }
}

private fun installReleaseRecaptchaIfNeeded(siteKey: String?) {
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

fun isAppCheckErrorMessage(message: String?): Boolean {
    if (message.isNullOrBlank()) return false
    val lower = message.lowercase()
    return lower.contains("app check") ||
        lower.contains("appcheck") ||
        lower.contains("app attestation failed") ||
        lower.contains("too many attempts") ||
        lower.contains("attestation failed")
}

fun classifyAppCheckFailure(rawMessage: String?): AppCheckFailureKind {
    if (rawMessage.isNullOrBlank()) return AppCheckFailureKind.OTHER
    val lower = rawMessage.lowercase()
    return when {
        lower.contains("too many attempts") || lower.contains("throttl") || lower.contains("429") ->
            AppCheckFailureKind.THROTTLED_TOO_MANY_ATTEMPTS
        lower.contains("403") || lower.contains("attestation failed") ->
            AppCheckFailureKind.ATTESTATION_FAILED_403
        lower.contains("network") || lower.contains("unable to resolve host") || lower.contains("timeout") ->
            AppCheckFailureKind.NETWORK
        else -> AppCheckFailureKind.OTHER
    }
}

fun isAppCheckInCooldown(): Boolean {
    val until = cooldownUntilElapsedMs
    return until > 0L && SystemClock.elapsedRealtime() < until
}

fun remainingAppCheckCooldownSeconds(): Long {
    val remainingMs = cooldownUntilElapsedMs - SystemClock.elapsedRealtime()
    if (remainingMs <= 0L) return 0L
    return ceil(remainingMs / 1000.0).toLong().coerceAtLeast(1L)
}

fun lastAppCheckFailureKind(): AppCheckFailureKind = lastFailureKind

/**
 * Records an App Check failure and activates an exponential backoff cooldown so callers do not
 * keep hammering reCAPTCHA Enterprise / Firebase App Check and prolonging "Too many attempts".
 */
fun recordAppCheckFailure(rawMessage: String?): Long {
    synchronized(appCheckLock) {
        val kind = classifyAppCheckFailure(rawMessage)
        lastFailureKind = kind
        lastFailureSummary = rawMessage?.take(160)
        consecutiveFailureCount = (consecutiveFailureCount + 1).coerceAtMost(MAX_CONSECUTIVE_FAILURES)

        val idx = (consecutiveFailureCount - 1).coerceAtLeast(0)
        val cooldownMs = when (kind) {
            AppCheckFailureKind.THROTTLED_TOO_MANY_ATTEMPTS ->
                THROTTLE_COOLDOWN_MS[idx.coerceAtMost(THROTTLE_COOLDOWN_MS.lastIndex)]
            AppCheckFailureKind.ATTESTATION_FAILED_403 ->
                ATTESTATION_COOLDOWN_MS[idx.coerceAtMost(ATTESTATION_COOLDOWN_MS.lastIndex)]
            AppCheckFailureKind.NETWORK -> 5_000L
            else -> GENERIC_ERROR_COOLDOWN_MS
        }

        val now = SystemClock.elapsedRealtime()
        val candidateUntil = now + cooldownMs
        if (candidateUntil > cooldownUntilElapsedMs) {
            cooldownUntilElapsedMs = candidateUntil
        }

        val secs = ceil((cooldownUntilElapsedMs - now) / 1000.0).toLong().coerceAtLeast(1L)
        Log.w(TAG, "App Check failure recorded (kind=$kind, count=$consecutiveFailureCount, cooldown=${secs}s): $lastFailureSummary")
        return secs
    }
}

fun clearAppCheckCooldownOnSuccess() {
    synchronized(appCheckLock) {
        if (consecutiveFailureCount > 0 || cooldownUntilElapsedMs > 0L) {
            Log.i(TAG, "App Check token/request succeeded; clearing backoff cooldown.")
        }
        consecutiveFailureCount = 0
        cooldownUntilElapsedMs = 0L
        lastFailureSummary = null
        lastFailureKind = AppCheckFailureKind.NONE
    }
}

/**
 * Returns a safe, rate-limit-aware App Check diagnostic summary.
 * Crucially, if App Check is already in a cooldown window (e.g. after "Too many attempts" or
 * HTTP 403 attestation failure), this method does NOT call getAppCheckToken() again so it never
 * triggers extra network attempts or prolongs Firebase's throttling lockout.
 */
suspend fun fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown: Boolean = true): String {
    return diagnosticMutex.withLock {
        val initErr = lastAppCheckInitError?.let { ", initErr=$it" }.orEmpty()
        val provider = activeAppCheckProvider
        val sha256 = cachedSigningSha256 ?: "unavailable"
        val initNote = if (!isProviderInstalled) ", warning=provider_not_installed_in_process" else ""

        if (skipRemoteProbeIfCoolingDown && isAppCheckInCooldown()) {
            val waitSecs = remainingAppCheckCooldownSeconds()
            val hint = failureHintTag(lastFailureKind)
            val summary = lastFailureSummary?.take(120).orEmpty().ifBlank { "cooldown_active" }
            return@withLock "provider=$provider, sha256=$sha256$initNote$initErr, cachedError=$summary$hint, retryAfter=${waitSecs}s"
        }

        val tokenResult = withTimeoutOrNull(DIAGNOSTIC_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                try {
                    // Use forceRefresh = false so Firebase returns a cached valid token when present.
                    FirebaseAppCheck.getInstance().getAppCheckToken(false)
                        .addOnSuccessListener { token ->
                            if (token.token.isNotBlank()) {
                                clearAppCheckCooldownOnSuccess()
                                if (cont.isActive) cont.resume("tokenOk(len=${token.token.length})")
                            } else {
                                if (cont.isActive) cont.resume("emptyToken")
                            }
                        }
                        .addOnFailureListener { err ->
                            val rawMsg = buildString {
                                append(err.message.orEmpty())
                                val cause = err.cause
                                if (cause != null && !cause.message.isNullOrBlank() &&
                                    !err.message.orEmpty().contains(cause.message.orEmpty())
                                ) {
                                    append(" | cause=${cause.javaClass.simpleName}: ${cause.message}")
                                }
                            }
                            val kind = classifyAppCheckFailure(rawMsg)
                            val waitSecs = recordAppCheckFailure(rawMsg)
                            val hint = failureHintTag(kind)
                            val detail = "${err.javaClass.simpleName}: ${rawMsg.take(220)}$hint, retryAfter=${waitSecs}s"
                            if (cont.isActive) cont.resume(detail)
                        }
                } catch (e: Exception) {
                    val rawMsg = e.message.orEmpty()
                    val waitSecs = recordAppCheckFailure(rawMsg)
                    val detail = "${e.javaClass.simpleName}: ${rawMsg.take(220)}, retryAfter=${waitSecs}s"
                    if (cont.isActive) cont.resume(detail)
                }
            }
        } ?: "tokenFetchTimeout"

        "provider=$provider, sha256=$sha256$initNote$initErr, $tokenResult"
    }
}

private fun failureHintTag(kind: AppCheckFailureKind): String = when (kind) {
    AppCheckFailureKind.THROTTLED_TOO_MANY_ATTEMPTS -> " [THROTTLED_TOO_MANY_ATTEMPTS]"
    AppCheckFailureKind.ATTESTATION_FAILED_403 -> " [HTTP_403_ATTESTATION_FAILED]"
    AppCheckFailureKind.NETWORK -> " [NETWORK_ERROR]"
    else -> ""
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

@SuppressLint("DiscouragedApi")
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
    val appCheck = FirebaseAppCheck.getInstance()
    appCheck.installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    runCatching { appCheck.setTokenAutoRefreshEnabled(true) }
    isProviderInstalled = true
    activeAppCheckProvider = label
    Log.d(TAG, "DebugAppCheckProviderFactory installed ($label).")
}

private fun installReleaseRecaptchaProvider(siteKey: String, label: String) {
    val appCheck = FirebaseAppCheck.getInstance()
    appCheck.installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    runCatching { appCheck.setTokenAutoRefreshEnabled(true) }
    isProviderInstalled = true
    activeAppCheckProvider = label
    Log.i(TAG, "RecaptchaAppCheckProviderFactory installed ($label, keyLen=${siteKey.length}).")
}

private fun installRecaptchaProvider(siteKey: String, label: String) {
    installReleaseRecaptchaProvider(siteKey, label)
}
