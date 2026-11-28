package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class TvChannelCategory {
    HARAMAIN,
    NASIONAL
}

data class LiveTvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val category: TvChannelCategory,
    val groupTitle: String,
    val fallbackWebUrl: String? = null,
    val userAgent: String? = null,
    val referrer: String? = null,
    val alternateUrls: List<String> = emptyList()
)

object M3uParser {
    private val groupRegex = Regex("""group-title="([^"]*)"""")
    private val uaAttrRegex = Regex("""http-user-agent="([^"]*)"""")
    private val refAttrRegex = Regex("""http-referrer="([^"]*)"""")

    fun parse(
        m3uText: String,
        defaultCategory: TvChannelCategory
    ): List<LiveTvChannel> {
        val lines = m3uText.lines()
        val channels = mutableListOf<LiveTvChannel>()
        var pendingName: String? = null
        var pendingGroup = ""
        var pendingUserAgent: String? = null
        var pendingReferrer: String? = null

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(",").trim()
                    pendingGroup = groupRegex.find(line)?.groupValues?.getOrNull(1).orEmpty()
                    pendingUserAgent = uaAttrRegex.find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                    pendingReferrer = refAttrRegex.find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":", "").trim()
                    if (opt.startsWith("http-user-agent=", ignoreCase = true)) {
                        pendingUserAgent = opt.substringAfter("=").trim().takeIf { it.isNotBlank() }
                    } else if (opt.startsWith("http-referrer=", ignoreCase = true)) {
                        pendingReferrer = opt.substringAfter("=").trim().takeIf { it.isNotBlank() }
                    }
                }
                !line.startsWith("#") && pendingName != null -> {
                    val url = line
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        val name = pendingName.ifBlank { "TV Channel" }
                        channels.add(
                            LiveTvChannel(
                                id = "${defaultCategory.name}_${name}_${url.hashCode()}",
                                name = name,
                                streamUrl = url,
                                category = defaultCategory,
                                groupTitle = pendingGroup.ifBlank {
                                    if (defaultCategory == TvChannelCategory.HARAMAIN) {
                                        "Haramain & Saudi TV"
                                    } else {
                                        "TV Nasional"
                                    }
                                },
                                userAgent = pendingUserAgent,
                                referrer = pendingReferrer
                            )
                        )
                    }
                    pendingName = null
                    pendingGroup = ""
                    pendingUserAgent = null
                    pendingReferrer = null
                }
            }
        }
        return channels
    }
}

class LiveTvRepository {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun loadChannels(): Result<List<LiveTvChannel>> = withContext(Dispatchers.IO) {
        try {
            val saudiPlaylist = fetchText("https://iptv-org.github.io/iptv/countries/sa.m3u")
            val idPlaylist = fetchText("https://iptv-org.github.io/iptv/countries/id.m3u")

            val haramainAndSaudi = mergeMirrors(
                M3uParser.parse(saudiPlaylist, TvChannelCategory.HARAMAIN)
            )
                .sortedWith(
                    compareByDescending<LiveTvChannel> { !it.name.contains("geo-blocked", ignoreCase = true) }
                        .thenByDescending { ch ->
                            val n = ch.name.lowercase()
                            when {
                                n.contains("quran") || n.contains("makkah") || n.contains("mecca") -> 3
                                n.contains("sunnah") || n.contains("madinah") || n.contains("medina") -> 2
                                n.contains("saudi") || n.contains("al ekhbariya") -> 1
                                else -> 0
                            }
                        }
                )
                .take(16)
                .map { ch ->
                    val n = ch.name.lowercase()
                    when {
                        n.contains("quran") || n.contains("makkah") -> ch.copy(
                            fallbackWebUrl = "https://www.youtube.com/@AlQuranAlKareemTV/live"
                        )
                        n.contains("sunnah") || n.contains("madinah") -> ch.copy(
                            fallbackWebUrl = "https://www.youtube.com/@AlSunnahAlNabawiyyahTV/live"
                        )
                        else -> ch
                    }
                }

            val nationalChannels = mergeMirrors(
                M3uParser.parse(idPlaylist, TvChannelCategory.NASIONAL)
            )
                .sortedWith(
                    compareByDescending<LiveTvChannel> { !it.name.contains("geo-blocked", ignoreCase = true) }
                        .thenByDescending { ch ->
                            val n = ch.name.lowercase()
                            n.contains("tvri") || n.contains("kompas") || n.contains("metro") ||
                                n.contains("cnn") || n.contains("cnbc") || n.contains("rcti") ||
                                n.contains("sctv") || n.contains("indosiar") || n.contains("trans") ||
                                n.contains("tvone") || n.contains("net") || n.contains("antv")
                        }
                        .thenBy { it.name.lowercase() }
                )
                .take(40)

            val combined = haramainAndSaudi + nationalChannels
            if (combined.isEmpty()) {
                Result.failure(IllegalStateException("Empty channel list"))
            } else {
                Result.success(combined)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mergeMirrors(channels: List<LiveTvChannel>): List<LiveTvChannel> {
        return channels
            .groupBy { normalizeChannelKey(it.name) }
            .values
            .map { group ->
                val primary = group.firstOrNull { !it.name.contains("geo-blocked", ignoreCase = true) }
                    ?: group.first()
                val mirrors = group.map { it.streamUrl }.filter { it != primary.streamUrl }.distinct()
                primary.copy(alternateUrls = mirrors)
            }
    }

    private fun normalizeChannelKey(name: String): String {
        return name.replace(Regex("""\s*\[.*?]"""), "").trim().lowercase()
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            return response.body()?.string().orEmpty()
        }
    }
}
