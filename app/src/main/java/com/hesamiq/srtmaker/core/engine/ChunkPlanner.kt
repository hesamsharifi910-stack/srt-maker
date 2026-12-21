package com.hesamiq.srtmaker.core.engine

import com.hesamiq.srtmaker.core.model.ChunkWindow

class ChunkPlanner(
  private val targetChunkDurationMs: Long = DEFAULT_CHUNK_DURATION_MS,
  private val overlapMs: Long = DEFAULT_OVERLAP_MS,
  private val minTailChunkMs: Long = DEFAULT_MIN_TAIL_MS,
) {
  init {
    require(targetChunkDurationMs >= 10_000L) { "Chunk duration must be at least 10 seconds" }
    require(overlapMs in 0L..(targetChunkDurationMs / 4L)) {
      "Overlap must be non-negative and at most 25% of chunk duration"
    }
  }

  fun plan(totalDurationMs: Long, initialOffsetMs: Long = 0L): List<ChunkWindow> {
    if (totalDurationMs <= 0L) return emptyList()
    val safeStart = initialOffsetMs.coerceAtLeast(0L)
    val safeEnd = safeStart + totalDurationMs

    if (totalDurationMs <= targetChunkDurationMs + minTailChunkMs) {
      return listOf(
        ChunkWindow(
          chunkIndex = 0,
          startOffsetMs = safeStart,
          endOffsetMs = safeEnd,
          overlapBeforeMs = 0L,
          overlapAfterMs = 0L,
        )
      )
    }

    val windows = mutableListOf<ChunkWindow>()
    var coreStart = safeStart
    var index = 0

    while (coreStart < safeEnd) {
      val nominalEnd = (coreStart + targetChunkDurationMs).coerceAtMost(safeEnd)
      val remainingAfter = safeEnd - nominalEnd
      val isLast = remainingAfter <= minTailChunkMs
      val windowEnd = if (isLast) safeEnd else nominalEnd
      val windowStart = if (index == 0) safeStart else (coreStart - overlapMs).coerceAtLeast(safeStart)
      val overlapBefore = coreStart - windowStart
      val overlapAfter = if (isLast) 0L else overlapMs.coerceAtMost(remainingAfter)

      windows.add(
        ChunkWindow(
          chunkIndex = index,
          startOffsetMs = windowStart,
          endOffsetMs = windowEnd,
          overlapBeforeMs = overlapBefore,
          overlapAfterMs = overlapAfter,
        )
      )

      if (isLast) break
      coreStart = nominalEnd
      index++
    }

    return windows
  }

  companion object {
    const val DEFAULT_CHUNK_DURATION_MS = 120_000L // 2 minutes
    const val DEFAULT_OVERLAP_MS = 2_000L // 2 seconds
    const val DEFAULT_MIN_TAIL_MS = 3_000L // merge tiny trailing audio
    const val MAX_INLINE_AUDIO_BYTES = 14L * 1024L * 1024L // safe margin under 20MB Base64 cap
  }
}
