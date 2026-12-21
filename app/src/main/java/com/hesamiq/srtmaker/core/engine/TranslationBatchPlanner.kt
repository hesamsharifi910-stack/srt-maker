package com.hesamiq.srtmaker.core.engine

import com.hesamiq.srtmaker.core.model.SubtitleCue
import com.hesamiq.srtmaker.core.model.TranslationCueInput
import com.hesamiq.srtmaker.core.model.TranslationCueOutput

class TranslationBatchPlanner(
  private val batchSize: Int = DEFAULT_BATCH_SIZE,
) {
  init {
    require(batchSize > 0) { "Batch size must be positive" }
  }

  data class BatchPlan(
    val batchIndex: Int,
    val items: List<TranslationCueInput>,
  )

  fun createBatches(cues: List<SubtitleCue>): List<BatchPlan> =
    cues
      .sortedBy { it.sequenceNumber }
      .chunked(batchSize)
      .mapIndexed { idx, slice ->
        BatchPlan(
          batchIndex = idx,
          items = slice.map { TranslationCueInput(it.cueId, it.sequenceNumber, it.text) },
        )
      }

  /**
   * Validates that the returned batch matches the exact submitted cue ID set
   * with no missing, duplicated, or unexpected IDs.
   */
  fun validateAndMapBatch(
    expectedIds: List<String>,
    returned: List<TranslationCueOutput>,
  ): Result<Map<String, String>> {
    val expectedSet = expectedIds.toSet()
    val seen = mutableSetOf<String>()
    val mapping = mutableMapOf<String, String>()

    for (entry in returned) {
      val id = entry.cueId.trim()
      if (id !in expectedSet) {
        return Result.failure(IllegalArgumentException("Unexpected cue ID in translation: $id"))
      }
      if (!seen.add(id)) {
        return Result.failure(IllegalArgumentException("Duplicate cue ID in translation: $id"))
      }
      val text = entry.translatedText.trim()
      if (text.isEmpty()) {
        return Result.failure(IllegalArgumentException("Blank translation for cue ID: $id"))
      }
      mapping[id] = text
    }

    val missing = expectedSet - seen
    if (missing.isNotEmpty()) {
      return Result.failure(
        IllegalArgumentException("Missing ${missing.size} cue ID(s) in translation response")
      )
    }
    return Result.success(mapping)
  }

  /**
   * Applies validated translated text map onto the original cues while strictly preserving
   * every cue ID, sequence number, startTimeMs, and endTimeMs.
   */
  fun applyTranslationsPreservingTiming(
    originalCues: List<SubtitleCue>,
    translatedTextByCueId: Map<String, String>,
  ): Result<List<SubtitleCue>> {
    val result = mutableListOf<SubtitleCue>()
    for (cue in originalCues.sortedBy { it.sequenceNumber }) {
      val translated = translatedTextByCueId[cue.cueId]?.trim()
      if (translated.isNullOrEmpty()) {
        return Result.failure(
          IllegalStateException("Missing translation text for cue ${cue.cueId}")
        )
      }
      result.add(
        cue.copy(
          cueId = cue.cueId,
          sequenceNumber = cue.sequenceNumber,
          startTimeMs = cue.startTimeMs,
          endTimeMs = cue.endTimeMs,
          text = translated,
        )
      )
    }
    return Result.success(result)
  }

  companion object {
    const val DEFAULT_BATCH_SIZE = 25
  }
}
