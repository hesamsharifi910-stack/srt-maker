package com.hesamiq.srtmaker.core.engine

import com.hesamiq.srtmaker.core.model.ChunkTranscriptResult
import com.hesamiq.srtmaker.core.model.SubtitleCue

class TranscriptMerger {
  data class MergedTranscript(
    val cues: List<SubtitleCue>,
    val detectedLanguage: String?,
  )

  fun merge(chunks: List<ChunkTranscriptResult>): MergedTranscript {
    val orderedChunks = chunks.sortedBy { it.chunkIndex }
    val globalCues = mutableListOf<SubtitleCue>()
    val languageVotes = mutableMapOf<String, Int>()

    for (chunk in orderedChunks) {
      chunk.detectedLanguage?.trim()?.takeIf { it.isNotEmpty() }?.let { lang ->
        languageVotes[lang] = (languageVotes[lang] ?: 0) + 1
      }
      val chunkDurationMs = (chunk.endOffsetMs - chunk.startOffsetMs).coerceAtLeast(0L)
      val localSegments =
        chunk.segments
          .filter { it.text.trim().isNotEmpty() }
          .mapNotNull { seg ->
            val clampedStart = seg.localStartMs.coerceIn(0L, chunkDurationMs.coerceAtLeast(seg.localStartMs))
            val rawEnd = seg.localEndMs.coerceAtLeast(clampedStart + 100L)
            val clampedEnd =
              if (chunkDurationMs > 0L) rawEnd.coerceAtMost(chunkDurationMs + 1_500L) else rawEnd
            val globalStart = chunk.startOffsetMs + clampedStart
            val globalEnd = (chunk.startOffsetMs + clampedEnd).coerceAtLeast(globalStart + 100L)
            Triple(globalStart, globalEnd, normalizeWhitespace(seg.text))
          }
          .sortedBy { it.first }

      val overlapBoundaryEnd = chunk.startOffsetMs + chunk.overlapBeforeMs + 800L

      for ((gStart, gEnd, cleanText) in localSegments) {
        val last = globalCues.lastOrNull()
        if (last != null && gStart <= overlapBoundaryEnd && isDuplicateOverlap(last, gStart, gEnd, cleanText)) {
          // Prefer keeping the cue with slightly longer/more complete text in the overlap region
          if (cleanText.length > last.text.length && gEnd >= last.endTimeMs) {
            globalCues[globalCues.lastIndex] =
              last.copy(
                endTimeMs = maxOf(last.endTimeMs, gEnd),
                text = cleanText,
              )
          }
          continue
        }
        val safeStart =
          if (last != null && gStart < last.startTimeMs) {
            last.startTimeMs + 100L
          } else if (last != null && gStart < last.endTimeMs) {
            // Trim tiny boundary overlap cleanly so players never flicker overlapping cues
            if (last.endTimeMs - gStart <= 600L) {
              val adjustedPrevEnd = (gStart - 10L).coerceAtLeast(last.startTimeMs + 100L)
              globalCues[globalCues.lastIndex] = last.copy(endTimeMs = adjustedPrevEnd)
              gStart
            } else {
              last.endTimeMs + 10L
            }
          } else {
            gStart
          }
        val safeEnd = gEnd.coerceAtLeast(safeStart + 100L)
        globalCues.add(
          SubtitleCue(
            cueId = "",
            sequenceNumber = 0,
            startTimeMs = safeStart,
            endTimeMs = safeEnd,
            text = cleanText,
            sourceChunkId = chunk.chunkId,
          )
        )
      }
    }

    val reindexed =
      globalCues.mapIndexed { idx, cue ->
        val seq = idx + 1
        cue.copy(
          cueId = "cue_%04d".format(seq),
          sequenceNumber = seq,
        )
      }

    val winningLanguage = languageVotes.maxByOrNull { it.value }?.key
    return MergedTranscript(cues = reindexed, detectedLanguage = winningLanguage)
  }

  private fun isDuplicateOverlap(
    previous: SubtitleCue,
    startMs: Long,
    endMs: Long,
    text: String,
  ): Boolean {
    val normPrev = normalizeForCompare(previous.text)
    val normCurr = normalizeForCompare(text)
    if (normPrev.isEmpty() || normCurr.isEmpty()) return false
    if (normPrev == normCurr && startMs <= previous.endTimeMs + 1_200L) return true
    val overlapsInTime = startMs < previous.endTimeMs + 400L && endMs > previous.startTimeMs
    if (!overlapsInTime) return false
    if (normPrev.contains(normCurr) || normCurr.contains(normPrev)) return true
    return tokenJaccard(normPrev, normCurr) >= 0.72
  }

  private fun normalizeWhitespace(value: String): String =
    value.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

  private fun normalizeForCompare(value: String): String =
    value.lowercase().replace(Regex("[\\p{Punct}\\u060C\\u061B\\u061F]+"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()

  private fun tokenJaccard(a: String, b: String): Double {
    val setA = a.split(' ').filter { it.isNotEmpty() }.toSet()
    val setB = b.split(' ').filter { it.isNotEmpty() }.toSet()
    if (setA.isEmpty() || setB.isEmpty()) return 0.0
    val inter = setA.intersect(setB).size.toDouble()
    val union = setA.union(setB).size.toDouble()
    return inter / union
  }
}
