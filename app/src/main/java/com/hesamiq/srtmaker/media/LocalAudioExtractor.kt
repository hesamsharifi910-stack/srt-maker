package com.hesamiq.srtmaker.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.hesamiq.srtmaker.core.engine.ChunkPlanner
import com.hesamiq.srtmaker.core.model.ChunkWindow
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

sealed class MediaExtractionException(message: String, cause: Throwable? = null) :
  Exception(message, cause) {
  class NoAudioTrack : MediaExtractionException("No readable audio track found in video")

  class UnsupportedCodec(mime: String) :
    MediaExtractionException("Unsupported audio codec: $mime")

  class CorruptOrUnreadable(detail: String, cause: Throwable? = null) :
    MediaExtractionException(detail, cause)

  class ChunkTooLarge(byteSize: Long) :
    MediaExtractionException("Extracted audio chunk exceeded inline limit ($byteSize bytes)")
}

data class ExtractedAudioChunk(
  val chunkIndex: Int,
  val startOffsetMs: Long,
  val endOffsetMs: Long,
  val overlapBeforeMs: Long,
  val overlapAfterMs: Long,
  val file: File,
  val mimeType: String,
  val byteSize: Long,
)

data class ExtractionOutcome(
  val totalDurationMs: Long,
  val sourceMime: String,
  val sampleRate: Int,
  val channelCount: Int,
  val chunks: List<ExtractedAudioChunk>,
)

/**
 * Extracts ONLY the audio track locally on device using bounded buffers.
 * Never decodes video frames, never modifies the source video, and never uploads the video file.
 */
class LocalAudioExtractor(
  private val context: Context,
  private val chunkPlanner: ChunkPlanner = ChunkPlanner(),
) {
  suspend fun inspectVideoDurationMs(videoUri: Uri): Long =
    withContext(Dispatchers.IO) {
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(context, videoUri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
          ?: 0L
      } catch (_: Exception) {
        0L
      } finally {
        try {
          retriever.release()
        } catch (_: Exception) {}
      }
    }

  suspend fun extractIntoChunks(
    videoUri: Uri,
    outputDir: File,
    onProgress: (Float) -> Unit,
  ): ExtractionOutcome =
    withContext(Dispatchers.IO) {
      outputDir.mkdirs()
      val probeExtractor = MediaExtractor()
      val audioTrackIndex: Int
      val inputFormat: MediaFormat
      val durationUs: Long
      val sourceMime: String
      val sampleRate: Int
      val channelCount: Int
      val initialOffsetUs: Long

      try {
        probeExtractor.setDataSource(context, videoUri, null)
        audioTrackIndex = findAudioTrackIndex(probeExtractor)
        if (audioTrackIndex < 0) throw MediaExtractionException.NoAudioTrack()
        inputFormat = probeExtractor.getTrackFormat(audioTrackIndex)
        sourceMime = inputFormat.getString(MediaFormat.KEY_MIME) ?: ""
        if (sourceMime.isBlank()) throw MediaExtractionException.CorruptOrUnreadable("Missing audio MIME type")
        sampleRate =
          if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          } else 44_100
        channelCount =
          if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
          } else 1
        durationUs =
          if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
            inputFormat.getLong(MediaFormat.KEY_DURATION)
          } else {
            inspectVideoDurationMs(videoUri) * 1_000L
          }
        probeExtractor.selectTrack(audioTrackIndex)
        initialOffsetUs = probeExtractor.sampleTime.coerceAtLeast(0L)
      } catch (e: MediaExtractionException) {
        throw e
      } catch (e: Exception) {
        throw MediaExtractionException.CorruptOrUnreadable(e.message ?: "Unable to read video", e)
      } finally {
        try {
          probeExtractor.release()
        } catch (_: Exception) {}
      }

      val totalDurationMs =
        (durationUs / 1_000L).let { if (it > 0L) it else inspectVideoDurationMs(videoUri) }
      if (totalDurationMs <= 0L) {
        throw MediaExtractionException.CorruptOrUnreadable("Could not determine audio duration")
      }

      val windows = chunkPlanner.plan(totalDurationMs = totalDurationMs, initialOffsetMs = 0L)
      val canDirectMux = sourceMime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true)
      val extractedChunks = mutableListOf<ExtractedAudioChunk>()

      for (window in windows) {
        coroutineContext.ensureActive()
        val chunkFile = File(outputDir, "chunk_%04d.m4a".format(window.chunkIndex))
        if (chunkFile.exists()) chunkFile.delete()

        val success =
          if (canDirectMux) {
            try {
              directMuxChunk(
                videoUri = videoUri,
                window = window,
                initialOffsetUs = initialOffsetUs,
                outputFile = chunkFile,
              )
              chunkFile.exists() && chunkFile.length() > 0L
            } catch (_: Exception) {
              false
            }
          } else {
            false
          }

        if (!success) {
          if (chunkFile.exists()) chunkFile.delete()
          transcodeChunkToAac(
            videoUri = videoUri,
            window = window,
            initialOffsetUs = initialOffsetUs,
            outputFile = chunkFile,
          )
        }

        val size = chunkFile.length()
        if (size <= 0L) {
          throw MediaExtractionException.CorruptOrUnreadable(
            "Extracted chunk ${window.chunkIndex + 1} is empty"
          )
        }
        if (size > ChunkPlanner.MAX_INLINE_AUDIO_BYTES) {
          throw MediaExtractionException.ChunkTooLarge(size)
        }

        extractedChunks.add(
          ExtractedAudioChunk(
            chunkIndex = window.chunkIndex,
            startOffsetMs = window.startOffsetMs,
            endOffsetMs = window.endOffsetMs,
            overlapBeforeMs = window.overlapBeforeMs,
            overlapAfterMs = window.overlapAfterMs,
            file = chunkFile,
            mimeType = "audio/mp4",
            byteSize = size,
          )
        )
        onProgress((window.chunkIndex + 1).toFloat() / windows.size.toFloat())
      }

      ExtractionOutcome(
        totalDurationMs = totalDurationMs,
        sourceMime = sourceMime,
        sampleRate = sampleRate,
        channelCount = channelCount,
        chunks = extractedChunks,
      )
    }

  private fun directMuxChunk(
    videoUri: Uri,
    window: ChunkWindow,
    initialOffsetUs: Long,
    outputFile: File,
  ) {
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    try {
      extractor.setDataSource(context, videoUri, null)
      val trackIdx = findAudioTrackIndex(extractor)
      if (trackIdx < 0) throw MediaExtractionException.NoAudioTrack()
      extractor.selectTrack(trackIdx)
      val format = extractor.getTrackFormat(trackIdx)

      val startUs = initialOffsetUs + (window.startOffsetMs * 1_000L)
      val endUs = initialOffsetUs + (window.endOffsetMs * 1_000L)
      extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val muxTrackIdx = muxer.addTrack(format)
      muxer.start()
      muxerStarted = true

      val buffer = ByteBuffer.allocate(256 * 1024)
      val info = MediaCodec.BufferInfo()
      var basePtsUs = -1L

      while (true) {
        val sampleSize = extractor.readSampleData(buffer, 0)
        if (sampleSize < 0) break
        val sampleTimeUs = extractor.sampleTime
        if (sampleTimeUs > endUs) break
        if (sampleTimeUs >= startUs) {
          if (basePtsUs < 0L) basePtsUs = sampleTimeUs
          info.offset = 0
          info.size = sampleSize
          info.presentationTimeUs = (sampleTimeUs - basePtsUs).coerceAtLeast(0L)
          info.flags = extractor.sampleFlags
          muxer.writeSampleData(muxTrackIdx, buffer, info)
        }
        if (!extractor.advance()) break
      }
    } finally {
      if (muxerStarted) {
        try {
          muxer?.stop()
        } catch (_: Exception) {}
      }
      try {
        muxer?.release()
      } catch (_: Exception) {}
      try {
        extractor.release()
      } catch (_: Exception) {}
    }
  }

  private fun transcodeChunkToAac(
    videoUri: Uri,
    window: ChunkWindow,
    initialOffsetUs: Long,
    outputFile: File,
  ) {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    var muxTrackIndex = -1

    try {
      extractor.setDataSource(context, videoUri, null)
      val trackIdx = findAudioTrackIndex(extractor)
      if (trackIdx < 0) throw MediaExtractionException.NoAudioTrack()
      extractor.selectTrack(trackIdx)
      val inputFormat = extractor.getTrackFormat(trackIdx)
      val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: throw MediaExtractionException.NoAudioTrack()

      val sampleRate =
        if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else 44_100
      val channels =
        if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        } else 1

      decoder =
        try {
          MediaCodec.createDecoderByType(mime).apply {
            configure(inputFormat, null, null, 0)
            start()
          }
        } catch (e: Exception) {
          throw MediaExtractionException.UnsupportedCodec(mime)
        }

      val encFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
      encoder =
        MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
          configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
          start()
        }

      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      val startUs = initialOffsetUs + (window.startOffsetMs * 1_000L)
      val endUs = initialOffsetUs + (window.endOffsetMs * 1_000L)
      extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

      val decInfo = MediaCodec.BufferInfo()
      val encInfo = MediaCodec.BufferInfo()
      var extractorDone = false
      var decoderDone = false
      var encoderDone = false
      var basePtsUs = -1L

      while (!encoderDone) {
        if (!extractorDone) {
          val inIdx = decoder.dequeueInputBuffer(5_000)
          if (inIdx >= 0) {
            val inBuf = decoder.getInputBuffer(inIdx)
            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
            val sampleTime = extractor.sampleTime
            if (sampleSize < 0 || sampleTime > endUs) {
              decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              extractorDone = true
            } else {
              decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
              extractor.advance()
            }
          }
        }

        if (!decoderDone) {
          val outIdx = decoder.dequeueOutputBuffer(decInfo, 5_000)
          if (outIdx >= 0) {
            val decBuf = decoder.getOutputBuffer(outIdx)
            val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
            if (decBuf != null && decInfo.size > 0 && decInfo.presentationTimeUs >= startUs) {
              var offset = decInfo.offset
              var remaining = decInfo.size
              if (basePtsUs < 0L) basePtsUs = decInfo.presentationTimeUs
              val relPtsUs = (decInfo.presentationTimeUs - basePtsUs).coerceAtLeast(0L)
              while (remaining > 0) {
                val encInIdx = encoder.dequeueInputBuffer(10_000)
                if (encInIdx >= 0) {
                  val encInBuf = encoder.getInputBuffer(encInIdx) ?: break
                  encInBuf.clear()
                  val toCopy = remaining.coerceAtMost(encInBuf.remaining())
                  val slice = decBuf.duplicate()
                  slice.position(offset)
                  slice.limit(offset + toCopy)
                  encInBuf.put(slice)
                  encoder.queueInputBuffer(encInIdx, 0, toCopy, relPtsUs, 0)
                  offset += toCopy
                  remaining -= toCopy
                }
              }
            }
            decoder.releaseOutputBuffer(outIdx, false)
            if (isEos) {
              val encInIdx = encoder.dequeueInputBuffer(10_000)
              if (encInIdx >= 0) {
                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              }
              decoderDone = true
            }
          }
        }

        var drain = true
        while (drain) {
          val encOutIdx = encoder.dequeueOutputBuffer(encInfo, 5_000)
          when {
            encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              if (!muxerStarted) {
                muxTrackIndex = muxer.addTrack(encoder.outputFormat)
                muxer.start()
                muxerStarted = true
              }
            }
            encOutIdx >= 0 -> {
              val encOutBuf = encoder.getOutputBuffer(encOutIdx)
              val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
              if (!isConfig && encOutBuf != null && encInfo.size > 0 && muxerStarted) {
                encOutBuf.position(encInfo.offset)
                encOutBuf.limit(encInfo.offset + encInfo.size)
                muxer.writeSampleData(muxTrackIndex, encOutBuf, encInfo)
              }
              encoder.releaseOutputBuffer(encOutIdx, false)
              if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                encoderDone = true
                drain = false
              }
            }
            else -> drain = false
          }
        }
      }
    } finally {
      try {
        decoder?.stop()
      } catch (_: Exception) {}
      try {
        decoder?.release()
      } catch (_: Exception) {}
      try {
        encoder?.stop()
      } catch (_: Exception) {}
      try {
        encoder?.release()
      } catch (_: Exception) {}
      if (muxerStarted) {
        try {
          muxer?.stop()
        } catch (_: Exception) {}
      }
      try {
        muxer?.release()
      } catch (_: Exception) {}
      try {
        extractor.release()
      } catch (_: Exception) {}
    }
  }

  private fun findAudioTrackIndex(extractor: MediaExtractor): Int {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
      if (mime.startsWith("audio/")) return i
    }
    return -1
  }
}
