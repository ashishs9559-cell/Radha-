package com.example.ai.providers

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

data class ProviderStreamEvent(
    val accumulatedText: String,
    val providerId: String,
    val isOfflineFallback: Boolean
)

/**
 * Selects the best available [AIProvider] (online primary -> local offline fallback)
 * so Radha AI stays responsive even during connectivity drops.
 */
class ProviderManager(
    private val context: Context? = null,
    private val primaryProvider: AIProvider,
    private val offlineProvider: OfflineAIProvider = OfflineAIProvider(context)
) {

    companion object {
        private const val TAG = "ProviderManager"
    }

    fun isNetworkConnected(): Boolean {
        val ctx = context ?: return true
        if (ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.ACCESS_NETWORK_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        return try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun streamWithFallback(request: AIRequest): Flow<ProviderStreamEvent> = flow {
        val canUsePrimary = primaryProvider.isAvailable() &&
            (!primaryProvider.isOnlineRequired || isNetworkConnected())

        if (!canUsePrimary) {
            offlineProvider.streamReply(request).collect { text ->
                emit(
                    ProviderStreamEvent(
                        accumulatedText = text,
                        providerId = offlineProvider.providerId,
                        isOfflineFallback = true
                    )
                )
            }
            return@flow
        }

        var emittedAnyFromPrimary = false
        try {
            primaryProvider.streamReply(request).collect { chunk ->
                emittedAnyFromPrimary = true
                emit(
                    ProviderStreamEvent(
                        accumulatedText = chunk,
                        providerId = primaryProvider.providerId,
                        isOfflineFallback = false
                    )
                )
            }
        } catch (e: Exception) {
            if (!emittedAnyFromPrimary && isRecoverableConnectivityFailure(e)) {
                runCatching {
                    Log.w(TAG, "Primary provider failed due to network/service issue; using offline fallback: ${e.message}")
                }
                offlineProvider.streamReply(request).collect { offlineText ->
                    emit(
                        ProviderStreamEvent(
                            accumulatedText = offlineText,
                            providerId = offlineProvider.providerId,
                            isOfflineFallback = true
                        )
                    )
                }
            } else {
                throw e
            }
        }
    }

    private fun isRecoverableConnectivityFailure(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is java.net.UnknownHostException ||
                current is java.net.SocketTimeoutException ||
                current is java.net.ConnectException ||
                current is java.nio.channels.UnresolvedAddressException
            ) {
                return true
            }
            val msg = current.message.orEmpty().lowercase()
            if (msg.contains("unable to resolve host") ||
                msg.contains("unknownhost") ||
                msg.contains("failed to connect") ||
                msg.contains("network is unreachable") ||
                msg.contains("software caused connection abort") ||
                msg.contains("timed out")
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}
