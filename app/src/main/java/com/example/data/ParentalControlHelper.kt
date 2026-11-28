package com.example.data

import com.example.model.AppCategory
import com.example.model.AppItem
import java.security.MessageDigest

object ParentalControlHelper {

    private const val PIN_SALT = "NovaTV_Parental_Salt_v1:"

    private val matureTokens = setOf(
        "adult", "nsfw", "xxx", "porn", "pornhub", "xvideos", "xnxx", "brazzers",
        "onlyfans", "chaturbate", "stripchat", "erotic", "hentai", "18+",
        "casino", "gambling", "poker", "slots", "roulette", "betting", "sportsbook",
        "tinder", "badoo", "bumble", "grindr", "omegle"
    )

    private val tokenSplitter = Regex("""[^a-z0-9+]+""")

    fun isValidPin(pin: String): Boolean {
        return pin.length == 4 && pin.all { it.isDigit() }
    }

    fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest((PIN_SALT + pin).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (!isValidPin(pin) || storedHash.isBlank()) return false
        val candidate = hashPin(pin)
        return MessageDigest.isEqual(
            candidate.toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun isMatureApp(packageName: String, label: String): Boolean {
        val combined = "${packageName.lowercase()} ${label.lowercase()}"
        if (combined.contains("18+")) return true
        val tokens = combined.split(tokenSplitter).filter { it.isNotBlank() }
        return tokens.any { it in matureTokens }
    }

    fun filterAndDecorateApps(
        apps: List<AppItem>,
        favoriteSet: Set<String>,
        parentalEnabled: Boolean,
        isSessionUnlocked: Boolean,
        hideMatureApps: Boolean,
        lockedCategories: Set<AppCategory>,
        hiddenPackages: Set<String>
    ): List<AppItem> {
        val enforceRestrictions = parentalEnabled && !isSessionUnlocked
        return apps.mapNotNull { app ->
            val manuallyHidden = hiddenPackages.contains(app.packageName)
            val matureFlagged = manuallyHidden || isMatureApp(app.packageName, app.label)
            if (enforceRestrictions && hideMatureApps && matureFlagged) {
                return@mapNotNull null
            }
            val locked = enforceRestrictions && lockedCategories.contains(app.category)
            app.copy(
                isFavorite = favoriteSet.contains(app.packageName),
                isLocked = locked,
                isManuallyHidden = manuallyHidden
            )
        }
    }
}
