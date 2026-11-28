package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.SimpleTimeZone
import java.util.TimeZone
import kotlin.math.abs

object LocationTimeHelper {

    fun resolveTimeZone(
        timezoneId: String?,
        utcOffsetSeconds: Int?
    ): TimeZone {
        val trimmedId = timezoneId?.trim().orEmpty()
        if (trimmedId.isNotEmpty()) {
            val tz = TimeZone.getTimeZone(trimmedId)
            val isExplicitGmt = trimmedId.equals("GMT", ignoreCase = true) ||
                trimmedId.equals("UTC", ignoreCase = true) ||
                trimmedId.startsWith("GMT", ignoreCase = true) ||
                trimmedId.startsWith("UTC", ignoreCase = true)
            if (tz.id == trimmedId || isExplicitGmt) {
                return tz
            }
        }
        if (utcOffsetSeconds != null) {
            return SimpleTimeZone(
                utcOffsetSeconds * 1000,
                formatGmtOffsetId(utcOffsetSeconds)
            )
        }
        return TimeZone.getDefault()
    }

    fun formatGmtOffsetId(utcOffsetSeconds: Int): String {
        val sign = if (utcOffsetSeconds >= 0) "+" else "-"
        val absSeconds = abs(utcOffsetSeconds)
        val hours = absSeconds / 3600
        val minutes = (absSeconds % 3600) / 60
        return if (minutes == 0) {
            "GMT$sign$hours"
        } else {
            String.format(Locale.US, "GMT%s%02d:%02d", sign, hours, minutes)
        }
    }

    fun formatClock(
        nowMillis: Long,
        use24Hour: Boolean,
        timeZone: TimeZone,
        includeSeconds: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): String {
        val pattern = when {
            use24Hour && includeSeconds -> "HH:mm:ss"
            use24Hour -> "HH:mm"
            includeSeconds -> "hh:mm:ss a"
            else -> "hh:mm a"
        }
        return SimpleDateFormat(pattern, locale).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))
    }

    fun formatDate(
        nowMillis: Long,
        timeZone: TimeZone,
        locale: Locale = Locale.getDefault()
    ): String {
        return SimpleDateFormat("EEE, dd MMM yyyy", locale).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))
    }

    fun formatTimezoneBadge(
        timezoneId: String?,
        abbreviation: String?,
        utcOffsetSeconds: Int?,
        timeZone: TimeZone,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        when (timezoneId) {
            "Asia/Jakarta", "Asia/Pontianak" -> return "WIB"
            "Asia/Makassar", "Asia/Ujung_Pandang" -> return "WITA"
            "Asia/Jayapura" -> return "WIT"
        }
        val cleanAbbr = abbreviation?.trim().orEmpty()
        if (cleanAbbr.isNotEmpty() && !cleanAbbr.startsWith("GMT", ignoreCase = true)) {
            return cleanAbbr
        }
        val offsetSec = utcOffsetSeconds ?: (timeZone.getOffset(nowMillis) / 1000)
        return formatGmtOffsetId(offsetSec)
    }

    fun cityFallbackFromTimezoneId(timezoneId: String?): String? {
        val raw = timezoneId?.substringAfterLast('/', "")?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("GMT", ignoreCase = true) || raw.equals("UTC", ignoreCase = true)) {
            return null
        }
        return raw.replace('_', ' ')
    }
}
