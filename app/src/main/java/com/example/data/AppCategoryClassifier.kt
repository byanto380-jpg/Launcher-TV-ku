package com.example.data

import android.content.pm.ApplicationInfo
import android.os.Build
import com.example.model.AppCategory

object AppCategoryClassifier {

    private val gameKeywords = listOf(
        "game", "gaming", "retroarch", "ppsspp", "dolphin", "aethersx",
        "duckstation", "mupen", "minecraft", "roblox", "asphalt", "pubg",
        "fortnite", "arcade", "chess", "puzzle", "emulator", "geforce"
    )

    private val mediaKeywords = listOf(
        "youtube", "netflix", "disney", "primevideo", "amazon.avod", "hbo",
        "spotify", "plex", "kodi", "vlc", "mxtech", "stremio", "twitch",
        "vimeo", "vidio", "viu", "wetv", "iqiyi", "bilibili", "crunchyroll",
        "iptv", "tivimate", "jellyfin", "emby", "livetv", "smarttv", "music",
        "audio", "video", "player", "radio", "podcast", "gallery", "photo",
        "camera", "cinema", "movie", "stream", "sound"
    )

    private val utilityKeywords = listOf(
        "settings", "file", "explorer", "manager", "browser", "chrome",
        "firefox", "tvbro", "puffin", "downloader", "aptoide", "aurora",
        "sendfiles", "localsend", "vpn", "wireguard", "tailscale", "adb",
        "terminal", "termux", "cleaner", "boost", "clock", "calendar",
        "calculator", "keyboard", "input", "update", "backup", "system",
        "wifi", "network", "speedtest", "tools", "utility", "launcher"
    )

    fun classify(appInfo: ApplicationInfo?, packageName: String, label: String): AppCategory {
        if (appInfo != null) {
            @Suppress("DEPRECATION")
            val isLegacyGame = (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            if (isLegacyGame) return AppCategory.GAMES

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                when (appInfo.category) {
                    ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                    ApplicationInfo.CATEGORY_AUDIO,
                    ApplicationInfo.CATEGORY_VIDEO,
                    ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.MEDIA
                    ApplicationInfo.CATEGORY_PRODUCTIVITY,
                    ApplicationInfo.CATEGORY_MAPS,
                    ApplicationInfo.CATEGORY_ACCESSIBILITY -> return AppCategory.UTILITIES
                }
            }
        }

        return classifyByIdentifiers(packageName, label)
    }

    fun classifyByIdentifiers(packageName: String, label: String): AppCategory {
        val haystack = "${packageName.lowercase()} ${label.lowercase()}"
        return when {
            gameKeywords.any { haystack.contains(it) } -> AppCategory.GAMES
            utilityKeywords.any { haystack.contains(it) } -> AppCategory.UTILITIES
            mediaKeywords.any { haystack.contains(it) } -> AppCategory.MEDIA
            else -> AppCategory.OTHER
        }
    }
}
