package com.hesamiq.srtmaker.data.ai

import com.hesamiq.srtmaker.core.model.RawTranscriptSegment
import com.hesamiq.srtmaker.core.model.TranslationCueInput
import com.hesamiq.srtmaker.core.model.TranslationCueOutput
import java.io.File

data class DiscoveredModel(
  val modelId: String,
  val displayName: String,
  val description: String,
  val inputTokenLimit: Int,
  val outputTokenLimit: Int,
  val supportsGenerateContent: Boolean,
)

data class TranscriptionRequest(
  val modelId: String,
  val audioFile: File,
  val mimeType: String,
  val chunkDurationMs: Long,
)

data class TranscriptionResponse(
  val detectedLanguage: String?,
  val segments: List<RawTranscriptSegment>,
  val requestId: String?,
  val rawJson: String,
)

data class TranslationBatchRequest(
  val modelId: String,
  val sourceLanguageHint: String?,
  val targetLanguageName: String,
  val targetLanguageCode: String,
  val items: List<TranslationCueInput>,
)

data class TranslationBatchResponse(
  val items: List<TranslationCueOutput>,
  val requestId: String?,
  val rawJson: String,
)

sealed class ProviderError(message: String, val isRetryable: Boolean, cause: Throwable? = null) :
  Exception(message, cause) {
  class InvalidApiKey(message: String = "API key rejected or unauthorized") :
    ProviderError(message, isRetryable = false)

  class RateLimited(message: String = "Rate limit exceeded") :
    ProviderError(message, isRetryable = true)

  class NetworkUnavailable(message: String = "Network unavailable", cause: Throwable? = null) :
    ProviderError(message, isRetryable = true, cause = cause)

  class ModelUnavailable(message: String) : ProviderError(message, isRetryable = false)

  class MalformedOutput(message: String) : ProviderError(message, isRetryable = true)

  class HttpFailure(val code: Int, message: String, retryable: Boolean) :
    ProviderError(message, isRetryable = retryable)
}

interface SubtitleAiProvider {
  val providerName: String

  suspend fun listAvailableModels(apiKey: String): Result<List<DiscoveredModel>>

  suspend fun validateModels(
    apiKey: String,
    transcriptionModelId: String,
    translationModelId: String,
  ): Result<Unit>

  suspend fun transcribeAudioChunk(
    apiKey: String,
    request: TranscriptionRequest,
  ): Result<TranscriptionResponse>

  suspend fun translateSubtitleBatch(
    apiKey: String,
    request: TranslationBatchRequest,
  ): Result<TranslationBatchResponse>
}
