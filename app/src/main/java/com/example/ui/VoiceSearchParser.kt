package com.example.ui

import com.example.model.AppItem

data class ParsedVoiceQuery(
    val rawQuery: String,
    val cleanQuery: String,
    val isDirectLaunchCommand: Boolean,
    val isContentSearchCommand: Boolean
)

object VoiceSearchParser {

    private val launchPrefixes = listOf(
        "buka aplikasi ",
        "open app ",
        "jalankan aplikasi ",
        "buka ",
        "open ",
        "jalankan ",
        "launch ",
        "start "
    )

    private val contentPrefixes = listOf(
        "cari konten ",
        "search for ",
        "cari ",
        "search ",
        "putar ",
        "play ",
        "tonton ",
        "watch "
    )

    fun parse(rawQuery: String): ParsedVoiceQuery {
        val trimmed = rawQuery.trim()
        val lower = trimmed.lowercase()

        for (prefix in launchPrefixes) {
            if (lower.startsWith(prefix) && trimmed.length > prefix.length) {
                return ParsedVoiceQuery(
                    rawQuery = trimmed,
                    cleanQuery = trimmed.substring(prefix.length).trim(),
                    isDirectLaunchCommand = true,
                    isContentSearchCommand = false
                )
            }
        }

        for (prefix in contentPrefixes) {
            if (lower.startsWith(prefix) && trimmed.length > prefix.length) {
                return ParsedVoiceQuery(
                    rawQuery = trimmed,
                    cleanQuery = trimmed.substring(prefix.length).trim(),
                    isDirectLaunchCommand = false,
                    isContentSearchCommand = true
                )
            }
        }

        return ParsedVoiceQuery(
            rawQuery = trimmed,
            cleanQuery = trimmed,
            isDirectLaunchCommand = false,
            isContentSearchCommand = false
        )
    }

    fun filterApps(apps: List<AppItem>, query: String): List<AppItem> {
        val clean = parse(query).cleanQuery.lowercase()
        if (clean.isBlank()) return apps

        return apps
            .mapNotNull { app ->
                val labelLower = app.label.lowercase()
                val pkgLower = app.packageName.lowercase()
                val score = when {
                    labelLower == clean -> 0
                    labelLower.startsWith(clean) -> 1
                    labelLower.split(' ', '-', '_').any { it.startsWith(clean) } -> 2
                    labelLower.contains(clean) -> 3
                    pkgLower.contains(clean) -> 4
                    else -> -1
                }
                if (score >= 0) score to app else null
            }
            .sortedWith(compareBy<Pair<Int, AppItem>> { it.first }.thenBy { it.second.label.lowercase() })
            .map { it.second }
    }

    fun findBestAutoLaunchCandidate(
        parsed: ParsedVoiceQuery,
        matches: List<AppItem>
    ): AppItem? {
        if (!parsed.isDirectLaunchCommand || parsed.cleanQuery.isBlank() || matches.isEmpty()) {
            return null
        }
        val cleanLower = parsed.cleanQuery.lowercase()
        val exactMatch = matches.firstOrNull { it.label.lowercase() == cleanLower }
        if (exactMatch != null) return exactMatch
        return if (matches.size == 1) matches.first() else null
    }
}
