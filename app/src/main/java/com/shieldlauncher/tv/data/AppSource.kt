package com.shieldlauncher.tv.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import com.shieldlauncher.tv.model.AppEntry

/** Reads launchable apps and reports installs, updates and removals. */
class AppSource(private val context: Context, private val onChange: () -> Unit) {
    private val pm: PackageManager = context.packageManager

    fun watch() {
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        launcherApps.registerCallback(
            object : LauncherApps.Callback() {
                override fun onPackageAdded(name: String, user: UserHandle) = onChange()
                override fun onPackageRemoved(name: String, user: UserHandle) = onChange()
                override fun onPackageChanged(name: String, user: UserHandle) = onChange()
                override fun onPackagesAvailable(names: Array<String>, user: UserHandle, replacing: Boolean) = onChange()
                override fun onPackagesUnavailable(names: Array<String>, user: UserHandle, replacing: Boolean) = onChange()
            },
            Handler(Looper.getMainLooper()),
        )
    }

    fun load(): List<AppEntry> {
        val tv = query(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val other = query(Intent.CATEGORY_LAUNCHER)
        val tvPackages = tv.mapTo(HashSet()) { it.activityInfo.packageName }
        return (tv + other)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                val activity = info.activityInfo
                val application = activity.applicationInfo
                AppEntry(
                    key = activity.packageName,
                    label = info.loadLabel(pm).toString().trim().ifEmpty { activity.packageName },
                    activity = activity.name,
                    isTv = activity.packageName in tvPackages,
                    isGame = application.category == ApplicationInfo.CATEGORY_GAME,
                    updated = lastUpdate(activity.packageName),
                    category = application.category,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun query(category: String): List<ResolveInfo> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

    private fun lastUpdate(name: String): Long = try {
        pm.getPackageInfo(name, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) {
        0 // removed while we were reading the list
    }
}
