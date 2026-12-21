package com.hesamiq.srtmaker.core.engine

import com.hesamiq.srtmaker.core.model.SubtitleCue
import com.hesamiq.srtmaker.core.model.ValidationResult

object SrtCodec {
  private val timingLineRegex = Regex("^(\\d{2,}:[0-5]\\d:[0-5]\\d,\\d{3})\\s*-->\\s*(\\d{2,}:[0-5]\\d:[0-5]\\d,\\d{3})$")

  /**
   * Serializes subtitle cues into standard UTF-8 SubRip format (no BOM).
   */
  fun serialize(cues: List<SubtitleCue>): String {
    if (cues.isEmpty()) return ""
    val ordered = cues.sortedWith(compareBy({ it.startTimeMs }, { it.sequenceNumber }))
    val sb = StringBuilder()
    ordered.forEachIndexed { index, cue ->
      if (index > 0) sb.append("\n")
      sb.append(index + 1).append('\n')
      sb.append(SubtitleTime.formatSrtMs(cue.startTimeMs))
        .append(" --> ")
        .append(SubtitleTime.formatSrtMs(cue.endTimeMs))
        .append('\n')
      sb.append(cue.text.trim()).append('\n')
    }
    return sb.toString()
  }

  /**
   * Parses UTF-8 SRT content back into canonical SubtitleCues.
   * Strips optional UTF-8 BOM if present in external inputs.
   */
  fun parse(srtContent: String): List<SubtitleCue> {
    val clean = srtContent.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
    if (clean.isEmpty()) return emptyList()

    val blocks = clean.split(Regex("\n{2,}"))
    val result = mutableListOf<SubtitleCue>()
    for (block in blocks) {
      val lines = block.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
      if (lines.size < 2) continue
      val timingLineIdx = if (lines[0].trim().all { it.isDigit() } && lines.size >= 3) 1 else 0
      val match = timingLineRegex.matchEntire(lines[timingLineIdx].trim()) ?: continue
      val startMs = SubtitleTime.parseSrtStrict(match.groupValues[1]) ?: continue
      val endMs = SubtitleTime.parseSrtStrict(match.groupValues[2]) ?: continue
      val text = lines.drop(timingLineIdx + 1).joinToString("\n").trim()
      if (text.isEmpty() || startMs < 0L || endMs < startMs) continue
      val seq = result.size + 1
      result.add(
        SubtitleCue(
          cueId = "cue_%04d".format(seq),
          sequenceNumber = seq,
          startTimeMs = startMs,
          endTimeMs = endMs,
          text = text,
        )
      )
    }
    return result
  }

  fun validateCues(cues: List<SubtitleCue>): ValidationResult {
    val reasons = mutableListOf<String>()
    if (cues.isEmpty()) {
      reasons.add("Subtitle track has no cues")
      return ValidationResult.Invalid(reasons)
    }
    var prevStart = -1L
    cues.forEachIndexed { idx, cue ->
      val label = "Cue #${idx + 1}"
      if (cue.startTimeMs < 0L) reasons.add("$label has negative start timestamp")
      if (cue.endTimeMs <= cue.startTimeMs) reasons.add("$label end time must exceed start time")
      if (cue.text.isBlank()) reasons.add("$label has empty text")
      if (cue.startTimeMs < prevStart) reasons.add("$label is out of chronological order")
      prevStart = cue.startTimeMs
    }
    return if (reasons.isEmpty()) ValidationResult.Valid(cues.size) else ValidationResult.Invalid(reasons)
  }

  fun validateRoundTrip(expected: List<SubtitleCue>, savedSrtContent: String): ValidationResult {
    val parsed = parse(savedSrtContent)
    val reasons = mutableListOf<String>()
    if (parsed.size != expected.size) {
      reasons.add("Cue count mismatch: expected ${expected.size}, parsed ${parsed.size}")
    } else {
      for (i in expected.indices) {
        val exp = expected[i]
        val got = parsed[i]
        if (exp.startTimeMs != got.startTimeMs || exp.endTimeMs != got.endTimeMs) {
          reasons.add("Timing mismatch at cue #${i + 1}")
        }
        if (exp.text.trim() != got.text.trim()) {
          reasons.add("Text mismatch at cue #${i + 1}")
        }
      }
    }
    return if (reasons.isEmpty()) ValidationResult.Valid(parsed.size) else ValidationResult.Invalid(reasons)
  }
}
