package com.example.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R

enum class WallpaperKind {
    BUILTIN_DRAWABLE,
    LIVE_ANIMATED,
    CUSTOM_FILE
}

data class WallpaperOption(
    val id: String,
    @StringRes val titleRes: Int,
    val kind: WallpaperKind,
    @DrawableRes val drawableRes: Int = 0,
    val customFilePath: String? = null
)

object WallpaperPresets {
    const val ID_AURORA = "aurora"
    const val ID_NEBULA = "nebula"
    const val ID_OBSIDIAN = "obsidian"
    const val ID_OCEAN = "ocean"
    const val ID_EMBER = "ember"
    const val ID_EMERALD = "emerald"
    const val ID_LIVE_AURORA = "live_aurora"
    const val ID_LIVE_COSMOS = "live_cosmos"
    const val ID_LIVE_HARAMAIN = "live_haramain"
    const val ID_LIVE_WAVE = "live_wave"
    const val ID_CUSTOM = "custom"

    val builtInPresets: List<WallpaperOption> = listOf(
        WallpaperOption(
            id = ID_LIVE_AURORA,
            titleRes = R.string.wallpaper_live_aurora,
            kind = WallpaperKind.LIVE_ANIMATED,
            drawableRes = R.drawable.img_wallpaper_aurora
        ),
        WallpaperOption(
            id = ID_LIVE_COSMOS,
            titleRes = R.string.wallpaper_live_cosmos,
            kind = WallpaperKind.LIVE_ANIMATED,
            drawableRes = R.drawable.img_wallpaper_nebula
        ),
        WallpaperOption(
            id = ID_LIVE_HARAMAIN,
            titleRes = R.string.wallpaper_live_haramain,
            kind = WallpaperKind.LIVE_ANIMATED,
            drawableRes = R.drawable.bg_wallpaper_emerald
        ),
        WallpaperOption(
            id = ID_LIVE_WAVE,
            titleRes = R.string.wallpaper_live_wave,
            kind = WallpaperKind.LIVE_ANIMATED,
            drawableRes = R.drawable.bg_wallpaper_ocean
        ),
        WallpaperOption(
            id = ID_AURORA,
            titleRes = R.string.wallpaper_aurora,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.img_wallpaper_aurora
        ),
        WallpaperOption(
            id = ID_NEBULA,
            titleRes = R.string.wallpaper_nebula,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.img_wallpaper_nebula
        ),
        WallpaperOption(
            id = ID_OBSIDIAN,
            titleRes = R.string.wallpaper_obsidian,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.bg_wallpaper_obsidian
        ),
        WallpaperOption(
            id = ID_OCEAN,
            titleRes = R.string.wallpaper_ocean,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.bg_wallpaper_ocean
        ),
        WallpaperOption(
            id = ID_EMBER,
            titleRes = R.string.wallpaper_ember,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.bg_wallpaper_ember
        ),
        WallpaperOption(
            id = ID_EMERALD,
            titleRes = R.string.wallpaper_emerald,
            kind = WallpaperKind.BUILTIN_DRAWABLE,
            drawableRes = R.drawable.bg_wallpaper_emerald
        )
    )

    fun isLiveWallpaper(id: String): Boolean {
        return id == ID_LIVE_AURORA ||
            id == ID_LIVE_COSMOS ||
            id == ID_LIVE_HARAMAIN ||
            id == ID_LIVE_WAVE
    }

    fun buildOptions(customPath: String?): List<WallpaperOption> {
        val list = builtInPresets.toMutableList()
        if (!customPath.isNullOrBlank()) {
            list.add(
                WallpaperOption(
                    id = ID_CUSTOM,
                    titleRes = R.string.wallpaper_custom,
                    kind = WallpaperKind.CUSTOM_FILE,
                    customFilePath = customPath
                )
            )
        }
        return list
    }

    fun findBuiltInDrawable(id: String): Int {
        return builtInPresets.firstOrNull { it.id == id }?.drawableRes
            ?: R.drawable.img_wallpaper_aurora
    }
}
