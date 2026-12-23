package com.example.commands

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.core.net.toUri
import com.example.control.AndroidAppController
import com.example.control.ScreenAutomationCoordinator
import com.example.data.AppControlResult
import com.example.data.AssistantLanguage
import java.net.URLEncoder

/**
 * Single authorized entry point for executing Android system & app actions without duplicating
 * existing [AndroidAppController] or [ScreenAutomationCoordinator] implementations.
 */
class CommandRouter(
    private val context: Context? = null,
    private val appController: AndroidAppController? = null,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null
) {

    suspend fun routeAndExecute(
        rawInput: String,
        preferredLanguage: AssistantLanguage
    ): AppControlResult? {
        val registered = CommandRegistry.resolveCommand(rawInput) ?: return null
        return when (registered) {
            RegisteredCommand.BatteryStatus -> executeBatteryStatus(preferredLanguage)
            is RegisteredCommand.NavigateToPlace -> executeNavigation(registered.destination, preferredLanguage)
            is RegisteredCommand.PrepareMessage -> executePrepareMessage(
                recipient = registered.recipientHint,
                body = registered.messageBody,
                preferredLanguage = preferredLanguage
            )
            RegisteredCommand.DelegatedAppOrScreenControl -> {
                screenAutomationCoordinator?.tryHandleScreenCommand(
                    rawInput = rawInput,
                    preferredLanguage = preferredLanguage
                ) ?: appController?.tryHandleDirectCommand(rawInput)
            }
        }
    }

    fun executeActionTag(actionType: String, target: String): AppControlResult? {
        return appController?.executeActionTag(actionType, target)
    }

    private fun executeBatteryStatus(preferredLanguage: AssistantLanguage): AppControlResult {
        val ctx = context
            ?: return AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = "Battery info is only available on an Android device."
            )
        val manager = ctx.getSystemService(BatteryManager::class.java)
        val pct = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct != null && pct in 0..100) {
            val isCharging = manager.isCharging
            val msg = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                if (isCharging) "Battery is at $pct% and charging." else "Battery is currently at $pct%."
            } else {
                if (isCharging) "फ़ोन की बैटरी अभी $pct% है और चार्ज हो रही है।" else "फ़ोन की बैटरी अभी $pct% है।"
            }
            AppControlResult(handled = true, success = true, feedbackMessage = msg)
        } else {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = "Could not read battery level right now."
            )
        }
    }

    private fun executeNavigation(
        destination: String,
        preferredLanguage: AssistantLanguage
    ): AppControlResult {
        val ctx = context ?: return AppControlResult(
            handled = true,
            success = false,
            feedbackMessage = "Navigation is unavailable right now."
        )
        return try {
            val encoded = URLEncoder.encode(destination, "UTF-8")
            val mapsUri = "https://www.google.com/maps/dir/?api=1&destination=$encoded".toUri()
            val intent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            val msg = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                "Opening directions to $destination."
            } else {
                "$destination का रास्ता Maps में खोल रही हूँ।"
            }
            AppControlResult(handled = true, success = true, feedbackMessage = msg)
        } catch (e: Exception) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = e.localizedMessage ?: "Unable to open navigation for $destination."
            )
        }
    }

    private fun executePrepareMessage(
        recipient: String,
        body: String,
        preferredLanguage: AssistantLanguage
    ): AppControlResult {
        val ctx = context ?: return AppControlResult(
            handled = true,
            success = false,
            feedbackMessage = "Messaging is unavailable right now."
        )
        return try {
            val smsUri = "smsto:${Uri.encode(recipient)}".toUri()
            val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            val msg = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                "Prepared your message draft to $recipient. Tap Send to confirm."
            } else {
                "$recipient के लिए मैसेज तैयार कर दिया है, कृपया भेजने की पुष्टि करें।"
            }
            AppControlResult(handled = true, success = true, feedbackMessage = msg)
        } catch (e: Exception) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = e.localizedMessage ?: "Unable to open SMS app."
            )
        }
    }
}
