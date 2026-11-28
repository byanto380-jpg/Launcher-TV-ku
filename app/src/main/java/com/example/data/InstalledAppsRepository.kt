package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.model.AppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsRepository(private val context: Context) {

    suspend fun loadInstalledApps(): List<AppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val standardIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val leanbackResolved = queryIntentActivitiesCompat(pm, leanbackIntent)
        val standardResolved = queryIntentActivitiesCompat(pm, standardIntent)

        val merged = linkedMapOf<String, AppItem>()

        // 1. Register native TV / Leanback apps first
        for (info in leanbackResolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == selfPackage) continue
            if (merged.containsKey(pkg)) continue

            merged[pkg] = buildAppItem(pm, info, isTvApp = true)
        }

        // 2. Register standard & sideloaded apps that aren't already registered
        for (info in standardResolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == selfPackage) continue
            if (merged.containsKey(pkg)) continue

            merged[pkg] = buildAppItem(pm, info, isTvApp = false)
        }

        merged.values.sortedBy { it.label.lowercase() }
    }

    private fun buildAppItem(
        pm: PackageManager,
        info: ResolveInfo,
        isTvApp: Boolean
    ): AppItem {
        val activityInfo = info.activityInfo
        val pkg = activityInfo.packageName
        val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val icon: Drawable = activityInfo.loadIcon(pm)
            ?: activityInfo.applicationInfo.loadIcon(pm)
        val banner: Drawable? = if (isTvApp) {
            activityInfo.loadBanner(pm) ?: activityInfo.applicationInfo.loadBanner(pm)
        } else {
            null
        }

        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(if (isTvApp) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            component = ComponentName(pkg, activityInfo.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        val category = AppCategoryClassifier.classify(
            appInfo = activityInfo.applicationInfo,
            packageName = pkg,
            label = label
        )

        val firstInstallTime = getFirstInstallTime(pm, pkg)

        return AppItem(
            packageName = pkg,
            label = label,
            icon = icon,
            banner = banner,
            launchIntent = launchIntent,
            isTvApp = isTvApp,
            category = category,
            firstInstallTime = firstInstallTime
        )
    }

    private fun getFirstInstallTime(pm: PackageManager, packageName: String): Long {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            packageInfo.firstInstallTime
        } catch (_: Exception) {
            0L
        }
    }

    private fun queryIntentActivitiesCompat(
        pm: PackageManager,
        intent: Intent
    ): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }
}
