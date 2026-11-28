package com.example.model

import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.annotation.StringRes
import com.example.R

enum class AppCategory(@StringRes val labelRes: Int) {
    ALL(R.string.category_all),
    MEDIA(R.string.category_media),
    GAMES(R.string.category_games),
    UTILITIES(R.string.category_utilities),
    OTHER(R.string.category_other)
}

enum class AppSortOption(@StringRes val labelRes: Int) {
    ALPHABETICAL(R.string.sort_alphabetical),
    MOST_USED(R.string.sort_most_used),
    INSTALLATION_DATE(R.string.sort_install_date)
}

data class AppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val banner: Drawable?,
    val launchIntent: Intent?,
    val isTvApp: Boolean,
    val category: AppCategory = AppCategory.OTHER,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val isManuallyHidden: Boolean = false,
    val firstInstallTime: Long = 0L,
    val launchCount: Int = 0
)
