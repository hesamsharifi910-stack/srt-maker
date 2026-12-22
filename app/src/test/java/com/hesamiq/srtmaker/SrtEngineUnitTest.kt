package com.hesamiq.srtmaker

import com.hesamiq.srtmaker.core.engine.ChunkPlanner
import com.hesamiq.srtmaker.core.engine.SrtCodec
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.engine.TranscriptMerger
import com.hesamiq.srtmaker.core.engine.TranslationBatchPlanner
import com.hesamiq.srtmaker.core.model.ChunkTranscriptResult
import com.hesamiq.srtmaker.core.model.RawTranscriptSegment
import com.hesamiq.srtmaker.core.model.SubtitleCue
import com.hesamiq.srtmaker.core.model.TranslationCueOutput
import com.hesamiq.srtmaker.core.model.ValidationResult
import com.hesamiq.srtmaker.data.ai.GeminiRestProvider
import com.hesamiq.srtmaker.data.security.ApiKeyVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SrtEngineUnitTest {

  @Test
  fun subtitleTime_formatsAndParsesExactMilliseconds() {
    assertEquals("00:00:00,000", SubtitleTime.formatSrtMs(0L))
    assertEquals("01:02:03,456", SubtitleTime.formatSrtMs(3_723_456L))
    assertEquals(3_723_456L, SubtitleTime.parseSrtStrict("01:02:03,456"))
    assertNull(SubtitleTime.parseSrtStrict("1:2:3"))
    assertEquals(12_500L, SubtitleTime.parseFlexibleTimestamp("00:12.5"))
    assertEquals(95_000L, SubtitleTime.parseFlexibleTimestamp("01:35"))
  }

  @Test
  fun chunkPlanner_splitsLongDurationWithOverlapAndNoLostAudio() {
    val planner = ChunkPlanner(targetChunkDurationMs = 120_000L, overlapMs = 2_000L, minTailChunkMs = 3_000L)
    val windows = planner.plan(totalDurationMs = 300_000L)
    assertEquals(3, windows.size)
    assertEquals(0L, windows[0].startOffsetMs)
    assertEquals(120_000L, windows[0].endOffsetMs)
    assertEquals(118_000L, windows[1].startOffsetMs)
    assertEquals(2_000L, windows[1].overlapBeforeMs)
    assertEquals(240_000L, windows[1].endOffsetMs)
    assertEquals(238_000L, windows[2].startOffsetMs)
    assertEquals(300_000L, windows[2].endOffsetMs)
    assertEquals(0L, windows[2].overlapAfterMs)
  }

  @Test
  fun transcriptMerger_restoresGlobalTimelineAndDeduplicatesOverlap() {
    val merger = TranscriptMerger()
    val merged =
      merger.merge(
        listOf(
          ChunkTranscriptResult(
            chunkId = "c0",
            chunkIndex = 0,
            startOffsetMs = 0L,
            endOffsetMs = 120_000L,
            overlapBeforeMs = 0L,
            detectedLanguage = "en",
            segments =
              listOf(
                RawTranscriptSegment(0L, 4_000L, "Hello world"),
                RawTranscriptSegment(118_200L, 120_000L, "See you soon"),
              ),
          ),
          ChunkTranscriptResult(
            chunkId = "c1",
            chunkIndex = 1,
            startOffsetMs = 118_000L,
            endOffsetMs = 240_000L,
            overlapBeforeMs = 2_000L,
            detectedLanguage = "en",
            segments =
              listOf(
                RawTranscriptSegment(200L, 2_000L, "See you soon"),
                RawTranscriptSegment(2_500L, 6_000L, "Next topic begins here"),
              ),
          ),
        )
      )

    assertEquals("en", merged.detectedLanguage)
    assertEquals(3, merged.cues.size)
    assertEquals("cue_0001", merged.cues[0].cueId)
    assertEquals("Hello world", merged.cues[0].text)
    assertEquals("See you soon", merged.cues[1].text)
    assertEquals(120_500L, merged.cues[2].startTimeMs)
    assertEquals("Next topic begins here", merged.cues[2].text)
  }

  @Test
  fun srtCodec_roundTripSupportsPersianAndMultiline() {
    val cues =
      listOf(
        SubtitleCue("cue_0001", 1, 500L, 3_250L, "سلام دنیا\nخوش آمدید"),
        SubtitleCue("cue_0002", 2, 3_600_000L, 3_605_123L, "Testing hour boundary!"),
      )
    val srt = SrtCodec.serialize(cues)
    assertTrue(srt.contains("00:00:00,500 --> 00:00:03,250"))
    assertTrue(srt.contains("01:00:00,000 --> 01:00:05,123"))
    assertTrue(SrtCodec.validateRoundTrip(cues, srt) is ValidationResult.Valid)
    assertTrue(SrtCodec.parse("").isEmpty())
  }

  @Test
  fun translationBatchPlanner_rejectsMissingDuplicateAndUnexpectedIds() {
    val planner = TranslationBatchPlanner(batchSize = 2)
    val originals =
      listOf(
        SubtitleCue("cue_0001", 1, 0L, 2_000L, "One"),
        SubtitleCue("cue_0002", 2, 2_100L, 4_000L, "Two"),
      )
    val batches = planner.createBatches(originals)
    assertEquals(1, batches.size)

    // Missing ID
    assertTrue(
      planner.validateAndMapBatch(
        listOf("cue_0001", "cue_0002"),
        listOf(TranslationCueOutput("cue_0001", "یک")),
      ).isFailure
    )
    // Duplicate ID
    assertTrue(
      planner.validateAndMapBatch(
        listOf("cue_0001", "cue_0002"),
        listOf(
          TranslationCueOutput("cue_0001", "یک"),
          TranslationCueOutput("cue_0001", "دو"),
        ),
      ).isFailure
    )
    // Unexpected ID
    assertTrue(
      planner.validateAndMapBatch(
        listOf("cue_0001", "cue_0002"),
        listOf(
          TranslationCueOutput("cue_0001", "یک"),
          TranslationCueOutput("cue_9999", "دو"),
        ),
      ).isFailure
    )
    // Valid exact match preserves exact millisecond timing
    val validMap =
      planner.validateAndMapBatch(
        listOf("cue_0001", "cue_0002"),
        listOf(
          TranslationCueOutput("cue_0002", "دو"),
          TranslationCueOutput("cue_0001", "یک"),
        ),
      ).getOrThrow()
    val applied = planner.applyTranslationsPreservingTiming(originals, validMap).getOrThrow()
    assertEquals(0L, applied[0].startTimeMs)
    assertEquals(2_000L, applied[0].endTimeMs)
    assertEquals("یک", applied[0].text)
    assertEquals(2_100L, applied[1].startTimeMs)
    assertEquals(4_000L, applied[1].endTimeMs)
    assertEquals("دو", applied[1].text)
  }

  @Test
  fun geminiParser_filtersModelsAndMasksSecrets() {
    val provider = GeminiRestProvider()
    val sampleJson =
      """
      {
        "models": [
          {"name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/text-embedding-004", "displayName": "Embedding", "supportedGenerationMethods": ["embedContent"]},
          {"name": "models/imagen-3.0", "displayName": "Imagen", "supportedGenerationMethods": ["generateContent"]}
        ]
      }
      """.trimIndent()
    val (models, nextToken) = provider.parseModelsResponse(sampleJson)
    assertNull(nextToken)
    assertEquals(1, models.size)
    assertEquals("gemini-2.5-flash", models[0].modelId)

    val masked = ApiKeyVault.maskForLog("AIzaSySecretKey123456")
    assertTrue(!masked.contains("SecretKey"))
    assertNotNull(masked)
  }

  @Test
  fun geminiConnection_sanitizesKeysEncodesPaginationAndPreservesErrors() = kotlinx.coroutines.test.runTest {
    val dirtyKey = " \u200E\uFEFFAIzaSy_Test\u200CKey\n123 \u200B"
    val clean = GeminiRestProvider.sanitizeApiKey(dirtyKey)
    assertEquals("AIzaSy_TestKey123", clean)
    assertTrue(GeminiRestProvider.isValidHeaderKey(clean))
    assertTrue(!GeminiRestProvider.isValidHeaderKey("کلید"))

    val apiErr =
      GeminiRestProvider().mapHttpError(
        code = 400,
        body = """{"error":{"message":"API key not valid: $clean"}}""",
        apiKey = clean,
      )
    assertTrue(apiErr is com.hesamiq.srtmaker.data.ai.ProviderError.InvalidApiKey)
    assertTrue(!apiErr.message.orEmpty().contains(clean))
    assertTrue(apiErr.message.orEmpty().contains("API key not valid"))

    val requestedUrls = mutableListOf<String>()
    val requestedKeys = mutableListOf<String>()
    val fakeClient =
      okhttp3.OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          requestedUrls.add(req.url.toString())
          requestedKeys.add(req.header("x-goog-api-key").orEmpty())
          val body =
            if (requestedUrls.size == 1) {
              """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"]}],"nextPageToken":"ab+c/d=e"}"""
            } else {
              """{"error":{"message":"Transient page 2 error"}}"""
            }
          val code = if (requestedUrls.size == 1) 200 else 500
          okhttp3.Response.Builder()
            .request(req)
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "ERR")
            .body(okhttp3.ResponseBody.create(null, body))
            .build()
        }
        .build()

    val provider = GeminiRestProvider(httpClient = fakeClient)
    val result = provider.listAvailableModels(dirtyKey)
    assertTrue(result.isSuccess)
    assertEquals(1, result.getOrThrow().size)
    assertEquals("gemini-2.5-flash", result.getOrThrow()[0].modelId)
    assertEquals(clean, requestedKeys[0])
    assertTrue(requestedUrls[1].contains("pageToken=ab%2Bc%2Fd%3De"))
  }
}
