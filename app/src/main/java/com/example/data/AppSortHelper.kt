package com.example.data

import com.example.model.AppItem
import com.example.model.AppSortOption
import java.util.Locale

object AppSortHelper {

    fun hydrateLaunchCounts(
        apps: List<AppItem>,
        launchCounts: Map<String, Int>
    ): List<AppItem> {
        if (launchCounts.isEmpty()) return apps
        return apps.map { app ->
            val count = launchCounts[app.packageName] ?: 0
            if (count == app.launchCount) app else app.copy(launchCount = count)
        }
    }

    fun sortApps(
        apps: List<AppItem>,
        sortOption: AppSortOption
    ): List<AppItem> {
        return when (sortOption) {
            AppSortOption.ALPHABETICAL -> apps.sortedWith(
                compareBy<AppItem> { it.label.lowercase(Locale.getDefault()) }
                    .thenBy { it.packageName }
            )
            AppSortOption.MOST_USED -> apps.sortedWith(
                compareByDescending<AppItem> { it.launchCount }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
                    .thenBy { it.packageName }
            )
            AppSortOption.INSTALLATION_DATE -> apps.sortedWith(
                compareByDescending<AppItem> { it.firstInstallTime }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
                    .thenBy { it.packageName }
            )
        }
    }
}
