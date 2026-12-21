package com.hesamiq.srtmaker.core.engine

object SubtitleTime {
  private val srtTimestampRegex = Regex("^(\\d{2,}):([0-5]\\d):([0-5]\\d),(\\d{3})$")
  private val flexTimestampRegex = Regex("^(?:(\\d{1,}):)?([0-5]?\\d):([0-5]?\\d)(?:[.,](\\d{1,3}))?$")

  fun formatSrtMs(timeMs: Long): String {
    val safe = timeMs.coerceAtLeast(0L)
    val hours = safe / 3_600_000L
    val minutes = (safe % 3_600_000L) / 60_000L
    val seconds = (safe % 60_000L) / 1_000L
    val millis = safe % 1_000L
    return "%02d:%02d:%02d,%03d".format(hours, minutes, seconds, millis)
  }

  fun formatCompactDuration(timeMs: Long): String {
    val safe = timeMs.coerceAtLeast(0L)
    val totalSeconds = safe / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
      "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
      "%02d:%02d".format(minutes, seconds)
    }
  }

  fun parseSrtStrict(value: String): Long? {
    val match = srtTimestampRegex.matchEntire(value.trim()) ?: return null
    val hours = match.groupValues[1].toLongOrNull() ?: return null
    val minutes = match.groupValues[2].toLongOrNull() ?: return null
    val seconds = match.groupValues[3].toLongOrNull() ?: return null
    val millis = match.groupValues[4].toLongOrNull() ?: return null
    return (hours * 3_600_000L) + (minutes * 60_000L) + (seconds * 1_000L) + millis
  }

  fun parseFlexibleTimestamp(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    parseSrtStrict(trimmed)?.let { return it }
    val match = flexTimestampRegex.matchEntire(trimmed)
    if (match != null) {
      val hours = match.groupValues[1].toLongOrNull() ?: 0L
      val minutes = match.groupValues[2].toLongOrNull() ?: return null
      val seconds = match.groupValues[3].toLongOrNull() ?: return null
      val millisRaw = match.groupValues[4]
      val millis =
        when (millisRaw.length) {
          0 -> 0L
          1 -> (millisRaw.toLongOrNull() ?: 0L) * 100L
          2 -> (millisRaw.toLongOrNull() ?: 0L) * 10L
          else -> millisRaw.take(3).toLongOrNull() ?: 0L
        }
      return (hours * 3_600_000L) + (minutes * 60_000L) + (seconds * 1_000L) + millis
    }
    // Numeric fallback (e.g., seconds as "12.5" or integer seconds)
    trimmed.toDoubleOrNull()?.let { num ->
      if (num >= 0.0 && num.isFinite()) return (num * 1000.0).toLong()
    }
    return null
  }
}
