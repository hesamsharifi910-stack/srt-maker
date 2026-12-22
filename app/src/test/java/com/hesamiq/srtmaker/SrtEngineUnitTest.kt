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
  fun geminiTranscribe1_parsesNativeWordTimestampsIntoSubtitleCues() {
    val provider = GeminiRestProvider()
    val response =
      """
      {
        "candidates": [
          {
            "content": {
              "parts": [
                {
                  "audioTranscription": {
                    "text": "Hello there. How are you?",
                    "languageCode": "en-US",
                    "words": [
                      {"word": "Hello", "startOffset": "0s", "endOffset": "0.5s"},
                      {"word": "there.", "startOffset": "0.6s", "endOffset": "1.2s"},
                      {"word": "How", "startOffset": "1.5s", "endOffset": "1.8s"},
                      {"word": "are", "startOffset": "1.9s", "endOffset": "2.1s"},
                      {"word": "you?", "startOffset": "2.2s", "endOffset": "2.7s"}
                    ]
                  }
                }
              ]
            }
          }
        ]
      }
      """.trimIndent()

    val (language, segments) = provider.parseNativeTranscriptionResponse(response, 3_000L)

    assertEquals("en-US", language)
    assertEquals(2, segments.size)
    assertEquals("Hello there.", segments[0].text)
    assertEquals(0L, segments[0].localStartMs)
    assertEquals(1_200L, segments[0].localEndMs)
    assertEquals("How are you?", segments[1].text)
    assertEquals(1_500L, segments[1].localStartMs)
    assertEquals(2_700L, segments[1].localEndMs)
    assertTrue(provider.usesNativeAudioTranscriptionConfig("gemini-transcribe-1"))
    assertTrue(provider.usesNativeAudioTranscriptionConfig("gemini-3.5-transcribe"))
  }

  @Test
  fun geminiTranscribe1_requestUsesNativeTimestampConfigWithoutJsonMode() = kotlinx.coroutines.test.runTest {
    val audio = java.io.File.createTempFile("srt-maker-audio", ".wav")
    audio.writeBytes(byteArrayOf(1, 2, 3, 4))
    var capturedPayload: org.json.JSONObject? = null
    val responseBody =
      """
      {
        "candidates": [{
          "content": {"parts": [{"audioTranscription": {
            "text": "Test speech.",
            "languageCode": "en-US",
            "words": [
              {"word": "Test", "startOffset": "0s", "endOffset": "0.4s"},
              {"word": "speech.", "startOffset": "0.5s", "endOffset": "1.1s"}
            ]
          }}]}
        }]
      }
      """.trimIndent()
    val fakeClient =
      okhttp3.OkHttpClient.Builder()
        .addInterceptor { chain ->
          val req = chain.request()
          val buffer = okio.Buffer()
          req.body?.writeTo(buffer)
          capturedPayload = org.json.JSONObject(buffer.readUtf8())
          okhttp3.Response.Builder()
            .request(req)
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(okhttp3.ResponseBody.create(null, responseBody))
            .build()
        }
        .build()

    try {
      val result =
        GeminiRestProvider(httpClient = fakeClient).transcribeAudioChunk(
          apiKey = "test-api-key",
          request =
            com.hesamiq.srtmaker.data.ai.TranscriptionRequest(
              modelId = "gemini-transcribe-1",
              audioFile = audio,
              mimeType = "audio/wav",
              chunkDurationMs = 2_000L,
            ),
        )

      assertTrue(result.isSuccess)
      val generationConfig = capturedPayload!!.getJSONObject("generationConfig")
      assertTrue(generationConfig.getJSONObject("audioTranscriptionConfig").getBoolean("wordTimestamp"))
      assertEquals("VERBATIM", generationConfig.getJSONObject("audioTranscriptionConfig").getString("mode"))
      assertTrue(!generationConfig.has("responseMimeType"))
      assertTrue(!generationConfig.has("responseSchema"))
      val parts = capturedPayload!!.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
      assertEquals(1, parts.length())
      assertTrue(parts.getJSONObject(0).has("inlineData"))
      assertTrue(!parts.getJSONObject(0).has("text"))
      assertEquals("Test speech.", result.getOrThrow().segments.single().text)
    } finally {
      audio.delete()
    }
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

  @Test
  fun translationQueue_drainsMultipleRequestsAndCancelPreservesOriginalSrt() = kotlinx.coroutines.runBlocking {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val db =
      androidx.room.Room.inMemoryDatabaseBuilder(
          context,
          com.hesamiq.srtmaker.data.local.SrtMakerDatabase::class.java,
        )
        .allowMainThreadQueries()
        .build()
    val prefs = com.hesamiq.srtmaker.data.preferences.AppPreferences(context)
    prefs.saveModelSettings(
      transcriptionModelId = "gemini-2.5-flash",
      transcriptionModelLabel = "Gemini 2.5 Flash",
      translationModelId = "gemini-2.5-flash",
      translationModelLabel = "Gemini 2.5 Flash",
      verified = true,
      keyHash = "hash",
    )
    val vault =
      object : com.hesamiq.srtmaker.data.security.ApiKeyVault(context) {
        private var stored: String? = "AIzaSyFakeKeyForQueueTest123"
        override fun hasStoredKey(): Boolean = !stored.isNullOrBlank()
        override fun saveKey(rawKey: String) {
          stored = rawKey
        }
        override fun readKey(): String? = stored
      }
    val storage = com.hesamiq.srtmaker.data.storage.WorkspaceStorageManager(context)
    val extractor = com.hesamiq.srtmaker.media.LocalAudioExtractor(context)

    val translatedLangs = java.util.Collections.synchronizedList(mutableListOf<String>())
    val fakeProvider =
      object : com.hesamiq.srtmaker.data.ai.SubtitleAiProvider {
        override val providerName: String = "FakeGemini"

        override suspend fun listAvailableModels(apiKey: String) = Result.success(emptyList<com.hesamiq.srtmaker.data.ai.DiscoveredModel>())

        override suspend fun validateModels(apiKey: String, transcriptionModelId: String, translationModelId: String) =
          Result.success(Unit)

        override suspend fun transcribeAudioChunk(
          apiKey: String,
          request: com.hesamiq.srtmaker.data.ai.TranscriptionRequest,
        ) = Result.failure<com.hesamiq.srtmaker.data.ai.TranscriptionResponse>(IllegalStateException("unused"))

        override suspend fun translateSubtitleBatch(
          apiKey: String,
          request: com.hesamiq.srtmaker.data.ai.TranslationBatchRequest,
        ): Result<com.hesamiq.srtmaker.data.ai.TranslationBatchResponse> {
          kotlinx.coroutines.delay(150L)
          translatedLangs.add(request.targetLanguageCode)
          return Result.success(
            com.hesamiq.srtmaker.data.ai.TranslationBatchResponse(
              items =
                request.items.map { item ->
                  TranslationCueOutput(item.cueId, "${request.targetLanguageCode}:${item.text}")
                },
              rawJson = "{}",
              requestId = "req_${request.targetLanguageCode}",
            )
          )
        }
      }

    val projectId = "proj_queue_test"
    db.projectDao().upsert(
      com.hesamiq.srtmaker.data.local.ProjectEntity(
        id = projectId,
        name = "Queue Test",
        folderName = "Queue_Test",
        sourceVideoUri = "content://test/audio.mp3",
        sourceFileName = "audio.mp3",
        sourceSizeBytes = 1024L,
        durationMs = 5_000L,
        detectedLanguage = "English",
        detectedLanguageCode = "en",
        originalSrtUri = "file:///tmp/original.srt",
        originalSrtFileName = "original.srt",
        cueCount = 1,
        taskState = com.hesamiq.srtmaker.core.model.TaskState.COMPLETED.wireName,
        createdAtMs = 1L,
        updatedAtMs = 1L,
      )
    )
    db.subtitleCueDao().replaceTrackCues(
      projectId,
      "original",
      listOf(
        com.hesamiq.srtmaker.data.local.SubtitleCueEntity(
          id = "${projectId}_orig_cue_0001",
          projectId = projectId,
          trackLanguageCode = "original",
          cueId = "cue_0001",
          sequenceNumber = 1,
          startTimeMs = 0L,
          endTimeMs = 2_000L,
          text = "Hello",
        )
      ),
    )

    val orchestrator =
      com.hesamiq.srtmaker.pipeline.SubtitlePipelineOrchestrator(
        context = context,
        database = db,
        preferences = prefs,
        apiKeyVault = vault,
        storage = storage,
        extractor = extractor,
        aiProvider = fakeProvider,
      )

    // Enqueue Persian first, then quickly enqueue Spanish while Persian is active
    orchestrator.startTranslationJob(projectId, listOf("fa"))
    kotlinx.coroutines.delay(50L)
    orchestrator.startTranslationJob(projectId, listOf("es"))

    val deadline = System.currentTimeMillis() + 5_000L
    while (System.currentTimeMillis() < deadline) {
      val tracks = db.translationDao().getTracks(projectId)
      if (tracks.size == 2 && tracks.all { it.status == "completed" }) break
      kotlinx.coroutines.delay(50L)
    }

    val tracks = db.translationDao().getTracks(projectId)
    assertEquals(2, tracks.size)
    assertTrue("Expected both fa and es completed, got: $tracks", tracks.all { it.status == "completed" })
    assertEquals(listOf("fa", "es"), translatedLangs)
    assertEquals(
      com.hesamiq.srtmaker.core.model.TaskState.COMPLETED.wireName,
      db.projectDao().getProject(projectId)?.taskState,
    )

    // Now test translation-only cancel preserves COMPLETED project & completed tracks!
    orchestrator.startTranslationJob(projectId, listOf("fr"))
    kotlinx.coroutines.delay(30L)
    orchestrator.cancelAndCleanupProject(projectId)
    val projAfterCancel = db.projectDao().getProject(projectId)
    assertEquals(com.hesamiq.srtmaker.core.model.TaskState.COMPLETED.wireName, projAfterCancel?.taskState)
    val tracksAfterCancel = db.translationDao().getTracks(projectId)
    assertTrue(tracksAfterCancel.none { it.languageCode == "fr" })
    assertTrue(tracksAfterCancel.any { it.languageCode == "fa" && it.status == "completed" })
    db.close()
  }
}
