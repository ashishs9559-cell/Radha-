package com.example.control

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: Drawable? = null
) {
    val stableKey: String
        get() = "$packageName/$activityName"
}

/**
 * Pure filtering helper so unit tests can verify All Apps Drawer search without Android runtime.
 */
object InstalledAppsFilter {
    fun filter(apps: List<InstalledAppInfo>, rawQuery: String): List<InstalledAppInfo> {
        val query = rawQuery.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return apps
        return apps.filter { app ->
            app.label.lowercase(Locale.ROOT).contains(query) ||
                app.packageName.lowercase(Locale.ROOT).contains(query)
        }.sortedWith(
            compareBy<InstalledAppInfo>(
                { !it.label.lowercase(Locale.ROOT).startsWith(query) },
                { it.label.lowercase(Locale.ROOT) }
            )
        )
    }

    fun findBestMatch(apps: List<InstalledAppInfo>, rawAppName: String): InstalledAppInfo? {
        val key = rawAppName.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return null
        return apps.firstOrNull { it.label.lowercase(Locale.ROOT) == key }
            ?: apps.firstOrNull { it.label.lowercase(Locale.ROOT).startsWith(key) }
            ?: apps.firstOrNull { it.label.lowercase(Locale.ROOT).contains(key) }
            ?: apps.firstOrNull { it.packageName.lowercase(Locale.ROOT).contains(key) }
    }
}

/**
 * Loads and caches all real launchable apps installed on the device via [PackageManager],
 * observes package add/remove/change events, and manages Android Default Launcher checks.
 */
class InstalledAppsRepository(context: Context) {

    companion object {
        private const val TAG = "InstalledAppsRepo"

        fun isDefaultLauncher(context: Context): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val roleManager = context.getSystemService(RoleManager::class.java)
                    if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                        return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
                    }
                }
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                }
                val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.resolveActivity(
                        homeIntent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                }
                resolveInfo?.activityInfo?.packageName == context.packageName
            } catch (e: Exception) {
                Log.w(TAG, "Unable to check default launcher status", e)
                false
            }
        }

        fun createRequestDefaultLauncherIntent(context: Context): Intent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null &&
                    roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
                ) {
                    return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
                }
            }
            return Intent(Settings.ACTION_HOME_SETTINGS)
        }
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _apps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val apps: StateFlow<List<InstalledAppInfo>> = _apps.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _openDrawerEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val openDrawerEvents: SharedFlow<Unit> = _openDrawerEvents.asSharedFlow()

    @Volatile
    private var receiverRegistered = false

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    init {
        registerPackageReceiverIfNeeded()
        refresh()
    }

    private fun registerPackageReceiverIfNeeded() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                appContext,
                packageReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register package change receiver", e)
        }
    }

    fun requestOpenDrawer() {
        _openDrawerEvents.tryEmit(Unit)
    }

    fun refresh() {
        scope.launch {
            _isLoading.value = true
            val loaded = queryLaunchableApps()
            _apps.value = loaded
            _isLoading.value = false
        }
    }

    suspend fun getAppsSnapshot(): List<InstalledAppInfo> {
        val current = _apps.value
        if (current.isNotEmpty()) return current
        return withContext(Dispatchers.IO) {
            queryLaunchableApps().also { _apps.value = it }
        }
    }

    private fun queryLaunchableApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query launchable apps", e)
            emptyList()
        }

        val ownPackage = appContext.packageName
        return resolveInfos.asSequence()
            .filter { it.activityInfo != null && it.activityInfo.packageName != ownPackage }
            .distinctBy { "${it.activityInfo.packageName}/${it.activityInfo.name}" }
            .map { info ->
                val label = runCatching { info.loadLabel(pm).toString().trim() }
                    .getOrNull()
                    .orEmpty()
                    .ifBlank { info.activityInfo.packageName }
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                InstalledAppInfo(
                    label = label,
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                    icon = icon
                )
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .toList()
    }

    fun launchApp(app: InstalledAppInfo): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(app.packageName, app.activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Component launch failed for ${app.packageName}, trying package intent", e)
            try {
                val fallback = appContext.packageManager.getLaunchIntentForPackage(app.packageName)
                    ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    ?: return false
                appContext.startActivity(fallback)
                true
            } catch (err: Exception) {
                Log.w(TAG, "Fallback launch failed for ${app.packageName}", err)
                false
            }
        }
    }

    fun openAppInfo(packageName: String): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:$packageName".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open App Info for $packageName", e)
            false
        }
    }

    fun release() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(packageReceiver) }
            receiverRegistered = false
        }
    }
}
