package com.hesamiq.srtmaker.data.ai

import android.util.Base64
import com.hesamiq.srtmaker.core.engine.ChunkPlanner
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.model.RawTranscriptSegment
import com.hesamiq.srtmaker.core.model.TranslationCueOutput
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct REST adapter for Google Gemini API (v1beta).
 * Never logs API keys or audio bytes.
 */
class GeminiRestProvider(
  private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .writeTimeout(90, TimeUnit.SECONDS)
      .retryOnConnectionFailure(true)
      .build(),
) : SubtitleAiProvider {
  override val providerName: String = "Google Gemini"
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  private data class TimedWord(val text: String, val startMs: Long, val endMs: Long)

  override suspend fun listAvailableModels(apiKey: String): Result<List<DiscoveredModel>> =
    withContext(Dispatchers.IO) {
      val cleanKey = sanitizeApiKey(apiKey)
      if (cleanKey.isEmpty()) {
        return@withContext Result.failure(ProviderError.InvalidApiKey("Please enter a valid Gemini API key."))
      }
      if (!isValidHeaderKey(cleanKey)) {
        return@withContext Result.failure(
          ProviderError.InvalidApiKey("API key contains unsupported characters. Please copy and paste it again.")
        )
      }

      val models = mutableListOf<DiscoveredModel>()
      var pageToken: String? = null
      var guardPages = 0

      try {
        do {
          guardPages++
          val urlBuilder =
            "$baseUrl/models"
              .toHttpUrl()
              .newBuilder()
              .addQueryParameter("pageSize", "100")
          if (!pageToken.isNullOrBlank()) {
            urlBuilder.addQueryParameter("pageToken", pageToken)
          }
          val request =
            Request.Builder()
              .url(urlBuilder.build())
              .addHeader("x-goog-api-key", cleanKey)
              .addHeader("Accept", "application/json")
              .get()
              .build()
          httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
              if (models.isNotEmpty()) {
                // Keep models already discovered on earlier pages instead of failing entirely.
                pageToken = null
                return@use
              }
              return@withContext Result.failure(mapHttpError(response.code, body, cleanKey))
            }
            val parsed = parseModelsResponse(body)
            models.addAll(parsed.first)
            pageToken = parsed.second
          }
        } while (!pageToken.isNullOrBlank() && guardPages < 5)

        val sorted =
          models.distinctBy { it.modelId }.sortedWith(
            compareByDescending<DiscoveredModel> { it.modelId.contains("flash", ignoreCase = true) }
              .thenByDescending { it.modelId.contains("pro", ignoreCase = true) }
              .thenBy { it.modelId }
          )
        Result.success(sorted)
      } catch (e: IOException) {
        if (models.isNotEmpty()) {
          Result.success(models.distinctBy { it.modelId })
        } else {
          Result.failure(ProviderError.NetworkUnavailable(formatIoError(e, cleanKey), e))
        }
      } catch (e: Exception) {
        Result.failure(ProviderError.MalformedOutput(scrubSecret(e.message ?: "Failed to parse model list", cleanKey)))
      }
    }

  override suspend fun validateModels(
    apiKey: String,
    transcriptionModelId: String,
    translationModelId: String,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      val listResult = listAvailableModels(apiKey)
      listResult.fold(
        onSuccess = { models ->
          val ids = models.map { it.modelId }.toSet()
          if (transcriptionModelId !in ids) {
            return@withContext Result.failure(
              ProviderError.ModelUnavailable("Transcription model '$transcriptionModelId' is unavailable")
            )
          }
          if (translationModelId !in ids) {
            return@withContext Result.failure(
              ProviderError.ModelUnavailable("Translation model '$translationModelId' is unavailable")
            )
          }
          Result.success(Unit)
        },
        onFailure = { Result.failure(it) },
      )
    }

  override suspend fun transcribeAudioChunk(
    apiKey: String,
    request: TranscriptionRequest,
  ): Result<TranscriptionResponse> =
    withContext(Dispatchers.IO) {
      val cleanKey = sanitizeApiKey(apiKey)
      if (cleanKey.isEmpty() || !isValidHeaderKey(cleanKey)) {
        return@withContext Result.failure(ProviderError.InvalidApiKey())
      }
      if (!request.audioFile.exists() || request.audioFile.length() <= 0L) {
        return@withContext Result.failure(ProviderError.MalformedOutput("Audio chunk file is missing or empty"))
      }
      if (request.audioFile.length() > ChunkPlanner.MAX_INLINE_AUDIO_BYTES) {
        return@withContext Result.failure(
          ProviderError.HttpFailure(413, "Audio chunk exceeds inline upload limit", retryable = false)
        )
      }

      try {
        val audioBytes = request.audioFile.readBytes()
        val encoded = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
        val durationLabel = SubtitleTime.formatSrtMs(request.chunkDurationMs)

        val prompt =
          """
          Transcribe ALL spoken words in this audio chunk accurately in their ORIGINAL spoken language.
          Do NOT translate the speech into another language.
          Chunk duration is approximately $durationLabel.
          Split natural subtitle cues (typically 1-2 short sentences or phrases, readable pacing).
          Return start_time and end_time relative to the START of this audio chunk using HH:MM:SS,mmm format (for example 00:00:02,400).
          Keep detected_language as a concise ISO language code when recognizable (e.g. en, fa, ar, es) or empty string if uncertain.
          If there is genuinely no speech in this chunk, return an empty segments array.
          """.trimIndent()

        val schema =
          JSONObject().apply {
            put("type", "OBJECT")
            put(
              "properties",
              JSONObject().apply {
                put("detected_language", JSONObject().put("type", "STRING"))
                put(
                  "segments",
                  JSONObject().apply {
                    put("type", "ARRAY")
                    put(
                      "items",
                      JSONObject().apply {
                        put("type", "OBJECT")
                        put(
                          "properties",
                          JSONObject().apply {
                            put("start_time", JSONObject().put("type", "STRING"))
                            put("end_time", JSONObject().put("type", "STRING"))
                            put("text", JSONObject().put("type", "STRING"))
                          },
                        )
                        put("required", JSONArray(listOf("start_time", "end_time", "text")))
                      },
                    )
                  },
                )
              },
            )
            put("required", JSONArray(listOf("detected_language", "segments")))
          }

        val nativeTranscriptionModel = usesNativeAudioTranscriptionConfig(request.modelId)
        val contentParts =
          JSONArray().put(
            JSONObject().put(
              "inlineData",
              JSONObject().apply {
                put("mimeType", request.mimeType)
                put("data", encoded)
              },
            )
          )
        // Gemini Transcribe models expose their own timestamped ASR response. They do not
        // accept JSON response mode/schema; configure their native transcription feature.
        if (!nativeTranscriptionModel) {
          contentParts.put(JSONObject().put("text", prompt))
        }

        val generationConfig =
          JSONObject().apply {
            if (nativeTranscriptionModel) {
              put(
                "audioTranscriptionConfig",
                JSONObject().apply {
                  put("wordTimestamp", true)
                  put("mode", "VERBATIM")
                },
              )
            } else {
              put("temperature", 0.0)
              put("responseMimeType", "application/json")
              put("responseSchema", schema)
            }
          }

        val payload =
          JSONObject().apply {
            put(
              "contents",
              JSONArray().put(JSONObject().put("parts", contentParts)),
            )
            put("generationConfig", generationConfig)
          }

        val url =
          baseUrl
            .toHttpUrl()
            .newBuilder()
            .addPathSegment("models")
            .addPathSegment("${request.modelId}:generateContent")
            .build()
        val httpReq =
          Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", cleanKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(httpReq).execute().use { response ->
          val body = response.body?.string().orEmpty()
          val reqId = response.header("x-request-id") ?: response.header("x-goog-trace-id")
          if (!response.isSuccessful) {
            return@withContext Result.failure(mapHttpError(response.code, body, cleanKey))
          }
          val parsed =
            if (nativeTranscriptionModel) {
              parseNativeTranscriptionResponse(body, request.chunkDurationMs)
            } else {
              val textJson = extractCandidateText(body)
                ?: return@withContext Result.failure(ProviderError.MalformedOutput("Empty candidate text"))
              parseTranscriptionJson(textJson)
            }
          val normalizedRawJson = serializeTranscriptionJson(parsed.first, parsed.second)
          Result.success(
            TranscriptionResponse(
              detectedLanguage = parsed.first,
              segments = parsed.second,
              requestId = reqId,
              rawJson = normalizedRawJson,
            )
          )
        }
      } catch (e: IOException) {
        Result.failure(ProviderError.NetworkUnavailable(formatIoError(e, cleanKey), e))
      } catch (e: Exception) {
        Result.failure(ProviderError.MalformedOutput(scrubSecret(e.message ?: "Malformed transcription output", cleanKey)))
      }
    }

  override suspend fun translateSubtitleBatch(
    apiKey: String,
    request: TranslationBatchRequest,
  ): Result<TranslationBatchResponse> =
    withContext(Dispatchers.IO) {
      val cleanKey = sanitizeApiKey(apiKey)
      if (cleanKey.isEmpty() || !isValidHeaderKey(cleanKey)) {
        return@withContext Result.failure(ProviderError.InvalidApiKey())
      }

      try {
        val inputArray = JSONArray()
        request.items.forEach { item ->
          inputArray.put(
            JSONObject().apply {
              put("cue_id", item.cueId)
              put("text", item.text)
            }
          )
        }
        val sourceHint =
          if (!request.sourceLanguageHint.isNullOrBlank()) {
            "from ${request.sourceLanguageHint} "
          } else ""
        val prompt =
          """
          Translate every subtitle cue text below ${sourceHint}into natural, accurate ${request.targetLanguageName} (${request.targetLanguageCode}).
          STRICT RULES:
          1. Return EXACTLY the same cue_id values — do NOT drop, duplicate, rename, merge, split, or add any cue_id.
          2. Translate ONLY the text field. Preserve natural subtitle conciseness and punctuation for ${request.targetLanguageName}.
          3. Preserve line breaks inside a cue if appropriate.
          Input cues:
          $inputArray
          """.trimIndent()

        val schema =
          JSONObject().apply {
            put("type", "OBJECT")
            put(
              "properties",
              JSONObject().apply {
                put(
                  "translations",
                  JSONObject().apply {
                    put("type", "ARRAY")
                    put(
                      "items",
                      JSONObject().apply {
                        put("type", "OBJECT")
                        put(
                          "properties",
                          JSONObject().apply {
                            put("cue_id", JSONObject().put("type", "STRING"))
                            put("text", JSONObject().put("type", "STRING"))
                          },
                        )
                        put("required", JSONArray(listOf("cue_id", "text")))
                      },
                    )
                  },
                )
              },
            )
            put("required", JSONArray(listOf("translations")))
          }

        val payload =
          JSONObject().apply {
            put(
              "contents",
              JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
              ),
            )
            put(
              "generationConfig",
              JSONObject().apply {
                put("temperature", 0.2)
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
              },
            )
          }

        val url =
          baseUrl
            .toHttpUrl()
            .newBuilder()
            .addPathSegment("models")
            .addPathSegment("${request.modelId}:generateContent")
            .build()
        val httpReq =
          Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", cleanKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(httpReq).execute().use { response ->
          val body = response.body?.string().orEmpty()
          val reqId = response.header("x-request-id") ?: response.header("x-goog-trace-id")
          if (!response.isSuccessful) {
            return@withContext Result.failure(mapHttpError(response.code, body, cleanKey))
          }
          val textJson = extractCandidateText(body)
            ?: return@withContext Result.failure(ProviderError.MalformedOutput("Empty translation output"))
          val items = parseTranslationJson(textJson)
          Result.success(TranslationBatchResponse(items = items, requestId = reqId, rawJson = textJson))
        }
      } catch (e: IOException) {
        Result.failure(ProviderError.NetworkUnavailable(formatIoError(e, cleanKey), e))
      } catch (e: Exception) {
        Result.failure(ProviderError.MalformedOutput(scrubSecret(e.message ?: "Malformed translation output", cleanKey)))
      }
    }

  internal fun parseModelsResponse(body: String): Pair<List<DiscoveredModel>, String?> {
    val root = JSONObject(body)
    val modelsArr = root.optJSONArray("models") ?: JSONArray()
    val nextPageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() }
    val list = mutableListOf<DiscoveredModel>()
    val excludedSubstrings = listOf("embedding", "imagen", "veo", "aqa", "tts", "audio-only-live")

    for (i in 0 until modelsArr.length()) {
      val obj = modelsArr.optJSONObject(i) ?: continue
      val rawName = obj.optString("name")
      val modelId = rawName.removePrefix("models/").trim()
      if (modelId.isBlank()) continue
      val methods = obj.optJSONArray("supportedGenerationMethods") ?: JSONArray()
      var supportsGenerate = false
      for (m in 0 until methods.length()) {
        if (methods.optString(m) == "generateContent") {
          supportsGenerate = true
          break
        }
      }
      if (!supportsGenerate) continue
      val lowerId = modelId.lowercase()
      if (excludedSubstrings.any { lowerId.contains(it) }) continue

      list.add(
        DiscoveredModel(
          modelId = modelId,
          displayName = obj.optString("displayName").ifBlank { modelId },
          description = obj.optString("description"),
          inputTokenLimit = obj.optInt("inputTokenLimit", 0),
          outputTokenLimit = obj.optInt("outputTokenLimit", 0),
          supportsGenerateContent = true,
        )
      )
    }
    return list to nextPageToken
  }

  /**
   * Parses the native response format produced by Gemini Transcribe models.
   * Their GenerateContent response uses Part.audioTranscription + WordInfo timestamps,
   * rather than a model-generated JSON object.
   */
  internal fun parseNativeTranscriptionResponse(
    responseBody: String,
    chunkDurationMs: Long,
  ): Pair<String?, List<RawTranscriptSegment>> {
    val root = JSONObject(responseBody)
    val candidates = root.optJSONArray("candidates")
      ?: throw IllegalArgumentException("Gemini Transcribe returned no candidates")
    if (candidates.length() == 0) {
      throw IllegalArgumentException("Gemini Transcribe returned an empty candidate list")
    }
    val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
      ?: throw IllegalArgumentException("Gemini Transcribe response did not contain content parts")

    val words = mutableListOf<TimedWord>()
    val languageVotes = mutableMapOf<String, Int>()
    for (index in 0 until parts.length()) {
      val part = parts.optJSONObject(index) ?: continue
      val transcription = part.optJSONObject("audioTranscription") ?: continue
      transcription.optString("languageCode")
        .trim()
        .takeIf { it.isNotEmpty() && it != "null" }
        ?.let { languageVotes[it] = (languageVotes[it] ?: 0) + 1 }

      val wordArray = transcription.optJSONArray("words") ?: continue
      for (wordIndex in 0 until wordArray.length()) {
        val wordObject = wordArray.optJSONObject(wordIndex) ?: continue
        val wordText = wordObject.optString("word").trim()
        if (wordText.isEmpty() || wordText == "null") continue
        val startMs = parseGoogleDurationMs(wordObject.optString("startOffset")) ?: continue
        val endMs = parseGoogleDurationMs(wordObject.optString("endOffset")) ?: continue
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart + 50L)
        val maxEnd = if (chunkDurationMs > 0L) chunkDurationMs + 1_500L else safeEnd
        if (safeStart <= maxEnd) {
          words.add(TimedWord(wordText, safeStart, safeEnd.coerceAtMost(maxEnd)))
        }
      }
    }

    if (words.isEmpty()) {
      throw IllegalArgumentException(
        "Gemini Transcribe returned no word timestamps. Confirm that wordTimestamp is enabled and the model supports timestamped transcription."
      )
    }

    val sortedWords = words.sortedWith(compareBy<TimedWord> { it.startMs }.thenBy { it.endMs })
    val segments = groupTimestampedWords(sortedWords)
    if (segments.isEmpty()) {
      throw IllegalArgumentException("Gemini Transcribe returned timestamps but no usable transcript text")
    }
    val detectedLanguage = languageVotes.maxByOrNull { it.value }?.key
    return detectedLanguage to segments
  }

  private fun groupTimestampedWords(words: List<TimedWord>): List<RawTranscriptSegment> {
    val result = mutableListOf<RawTranscriptSegment>()
    var currentText = StringBuilder()
    var currentStartMs = 0L
    var currentEndMs = 0L
    var currentWordCount = 0

    fun flush() {
      val text = currentText.toString().trim()
      if (text.isNotEmpty()) {
        result.add(
          RawTranscriptSegment(
            localStartMs = currentStartMs,
            localEndMs = currentEndMs.coerceAtLeast(currentStartMs + 100L),
            text = text,
          )
        )
      }
      currentText = StringBuilder()
      currentStartMs = 0L
      currentEndMs = 0L
      currentWordCount = 0
    }

    for (word in words) {
      val token = word.text.trim()
      if (token.isEmpty()) continue
      val startsWithPunctuation =
        token.firstOrNull()?.let {
          it in setOf(',', '.', ';', ':', '!', '?', '؟', '،', '؛', '…', '%', ')', ']', '}', '»', '”', '’')
        } == true
      val candidateText =
        if (currentText.isEmpty() || startsWithPunctuation) currentText.toString() + token
        else currentText.toString() + " " + token
      val gapMs = if (currentText.isEmpty()) 0L else word.startMs - currentEndMs
      val shouldBreakBefore =
        currentText.isNotEmpty() &&
          (gapMs > 700L ||
            word.endMs - currentStartMs > 5_000L ||
            currentWordCount >= 13 ||
            candidateText.length > 84)
      if (shouldBreakBefore) flush()

      if (currentText.isEmpty()) {
        currentStartMs = word.startMs
        currentText.append(token)
      } else if (startsWithPunctuation) {
        currentText.append(token)
      } else {
        currentText.append(' ').append(token)
      }
      currentEndMs = maxOf(currentEndMs, word.endMs)
      currentWordCount++

      val terminalCharacter = token.trimEnd('"', '\'', '»', '”', '’', ')', ']').lastOrNull()
      val endsSentence = terminalCharacter?.let { it in setOf('.', '!', '?', '؟', '。', '…') } == true
      if (endsSentence && word.endMs - currentStartMs >= 900L) flush()
    }
    flush()
    return result
  }

  private fun parseGoogleDurationMs(raw: String): Long? {
    val value = raw.trim()
    if (value.isEmpty() || value == "null") return null
    val secondsText = value.removeSuffix("s")
    return try {
      BigDecimal(secondsText)
        .multiply(BigDecimal("1000"))
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()
        .takeIf { it >= 0L }
    } catch (_: Exception) {
      SubtitleTime.parseFlexibleTimestamp(value)
    }
  }

  private fun serializeTranscriptionJson(
    detectedLanguage: String?,
    segments: List<RawTranscriptSegment>,
  ): String =
    JSONObject().apply {
      put("detected_language", detectedLanguage ?: "")
      put(
        "segments",
        JSONArray().apply {
          segments.forEach { segment ->
            put(
              JSONObject().apply {
                put("start_time", SubtitleTime.formatSrtMs(segment.localStartMs))
                put("end_time", SubtitleTime.formatSrtMs(segment.localEndMs))
                put("text", segment.text)
              }
            )
          }
        },
      )
    }.toString()

  internal fun usesNativeAudioTranscriptionConfig(modelId: String): Boolean {
    val normalized = modelId.substringAfterLast('/').lowercase()
    return normalized.contains("transcribe")
  }

  internal fun parseTranscriptionJson(rawJson: String): Pair<String?, List<RawTranscriptSegment>> {
    val clean = stripJsonFences(rawJson)
    val obj = JSONObject(clean)
    val detected = obj.optString("detected_language").trim().takeIf { it.isNotEmpty() }
    val segArr = obj.optJSONArray("segments")
      ?: throw IllegalArgumentException("Missing segments array")
    val segments = mutableListOf<RawTranscriptSegment>()
    for (i in 0 until segArr.length()) {
      val seg = segArr.optJSONObject(i) ?: continue
      val startMs = SubtitleTime.parseFlexibleTimestamp(seg.optString("start_time")) ?: continue
      val endMs = SubtitleTime.parseFlexibleTimestamp(seg.optString("end_time")) ?: (startMs + 2_000L)
      val text = seg.optString("text").trim()
      if (text.isEmpty()) continue
      segments.add(
        RawTranscriptSegment(
          localStartMs = startMs.coerceAtLeast(0L),
          localEndMs = endMs.coerceAtLeast(startMs + 100L),
          text = text,
        )
      )
    }
    return detected to segments
  }

  internal fun parseTranslationJson(rawJson: String): List<TranslationCueOutput> {
    val clean = stripJsonFences(rawJson)
    val obj = JSONObject(clean)
    val arr = obj.optJSONArray("translations")
      ?: throw IllegalArgumentException("Missing translations array")
    val list = mutableListOf<TranslationCueOutput>()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val cueId = item.optString("cue_id").trim()
      val text = item.optString("text").trim()
      if (cueId.isNotEmpty()) {
        list.add(TranslationCueOutput(cueId = cueId, translatedText = text))
      }
    }
    return list
  }

  private fun extractCandidateText(responseBody: String): String? {
    val root = JSONObject(responseBody)
    val candidates = root.optJSONArray("candidates") ?: return null
    if (candidates.length() == 0) return null
    val parts =
      candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
    val sb = StringBuilder()
    for (i in 0 until parts.length()) {
      val part = parts.optJSONObject(i) ?: continue
      if (part.has("text")) sb.append(part.optString("text"))
    }
    return sb.toString().takeIf { it.isNotBlank() }
  }

  private fun stripJsonFences(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.startsWith("```")) {
      trimmed.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    } else {
      trimmed
    }
  }

  internal fun mapHttpError(code: Int, body: String, apiKey: String = ""): ProviderError {
    val apiMessage =
      scrubSecret(
        try {
          JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
          ""
        }.ifBlank { "HTTP $code" },
        apiKey,
      )
    val lowerMsg = apiMessage.lowercase()
    val looksLikeInvalidKey =
      lowerMsg.contains("api key") || lowerMsg.contains("api_key_invalid") || lowerMsg.contains("unauthenticated")

    return when {
      code == 401 || code == 403 -> ProviderError.InvalidApiKey(apiMessage)
      code == 400 && looksLikeInvalidKey -> ProviderError.InvalidApiKey(apiMessage)
      code == 400 -> ProviderError.HttpFailure(code, apiMessage, retryable = false)
      code == 404 -> ProviderError.ModelUnavailable(apiMessage)
      code == 429 -> ProviderError.RateLimited(apiMessage)
      code in 500..599 -> ProviderError.HttpFailure(code, apiMessage, retryable = true)
      else -> ProviderError.HttpFailure(code, apiMessage, retryable = false)
    }
  }

  private fun formatIoError(e: IOException, apiKey: String): String {
    val raw =
      when (e) {
        is UnknownHostException -> "Cannot reach generativelanguage.googleapis.com. Check your internet, DNS, or VPN."
        is SocketTimeoutException -> "Connection to the Gemini API timed out. Please try again."
        is SSLException -> "Secure connection (TLS/SSL) failed: ${e.message ?: "certificate or network error"}"
        else -> e.message ?: "Network error while contacting the Gemini API."
      }
    return scrubSecret(raw, apiKey)
  }

  companion object {
    private val INVISIBLE_OR_WHITESPACE_REGEX =
      Regex("[\\s\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]+")

    fun sanitizeApiKey(raw: String): String =
      raw.replace(INVISIBLE_OR_WHITESPACE_REGEX, "")

    fun isValidHeaderKey(sanitizedKey: String): Boolean =
      sanitizedKey.isNotEmpty() && sanitizedKey.all { it.code in 0x21..0x7E }

    fun scrubSecret(message: String, apiKey: String): String {
      if (apiKey.isBlank()) return message
      return message.replace(apiKey, "***")
    }
  }
}
