package com.hesamiq.srtmaker.core.model

enum class TaskState(val wireName: String) {
  QUEUED("queued"),
  EXTRACTING("extracting"),
  CHUNKING("chunking"),
  TRANSCRIBING("transcribing"),
  MERGING("merging"),
  VALIDATING("validating"),
  SAVING_ORIGINAL_SRT("saving_original_srt"),
  AWAITING_TRANSLATION_CHOICE("awaiting_translation_choice"),
  SELECTING_LANGUAGES("selecting_languages"),
  TRANSLATING("translating"),
  SAVING_TRANSLATION("saving_translation"),
  COMPLETED("completed"),
  PAUSED("paused"),
  RETRYABLE_FAILURE("retryable_failure"),
  CANCELLED("cancelled");

  val isActiveWork: Boolean
    get() =
      this in
        setOf(
          QUEUED,
          EXTRACTING,
          CHUNKING,
          TRANSCRIBING,
          MERGING,
          VALIDATING,
          SAVING_ORIGINAL_SRT,
          TRANSLATING,
          SAVING_TRANSLATION,
        )

  val isTranslationWork: Boolean
    get() = this == TRANSLATING || this == SAVING_TRANSLATION

  val isResumable: Boolean
    get() = this == PAUSED || this == RETRYABLE_FAILURE

  companion object {
    fun fromWire(value: String): TaskState =
      entries.firstOrNull { it.wireName == value } ?: QUEUED
  }
}

enum class ChunkStatus(val wireName: String) {
  WAITING("waiting"),
  UPLOADING("uploading"),
  PROCESSING("processing"),
  COMPLETED("completed"),
  RETRYING("retrying"),
  PAUSED("paused"),
  FAILED("failed");

  companion object {
    fun fromWire(value: String): ChunkStatus =
      entries.firstOrNull { it.wireName == value } ?: WAITING
  }
}

enum class TrackStatus(val wireName: String) {
  QUEUED("queued"),
  TRANSLATING("translating"),
  PAUSED("paused"),
  COMPLETED("completed"),
  FAILED("failed");

  companion object {
    fun fromWire(value: String): TrackStatus =
      entries.firstOrNull { it.wireName == value } ?: QUEUED
  }
}

data class SubtitleCue(
  val cueId: String,
  val sequenceNumber: Int,
  val startTimeMs: Long,
  val endTimeMs: Long,
  val text: String,
  val sourceChunkId: String? = null,
)

data class ChunkWindow(
  val chunkIndex: Int,
  val startOffsetMs: Long,
  val endOffsetMs: Long,
  val overlapBeforeMs: Long,
  val overlapAfterMs: Long,
) {
  val durationMs: Long
    get() = (endOffsetMs - startOffsetMs).coerceAtLeast(0L)
}

data class RawTranscriptSegment(
  val localStartMs: Long,
  val localEndMs: Long,
  val text: String,
)

data class ChunkTranscriptResult(
  val chunkId: String,
  val chunkIndex: Int,
  val startOffsetMs: Long,
  val endOffsetMs: Long,
  val overlapBeforeMs: Long,
  val detectedLanguage: String?,
  val segments: List<RawTranscriptSegment>,
  val timingPrecision: String = "segment",
)

data class TranslationCueInput(
  val cueId: String,
  val sequenceNumber: Int,
  val text: String,
)

data class TranslationCueOutput(
  val cueId: String,
  val translatedText: String,
)

data class TargetLanguageOption(
  val code: String,
  val englishName: String,
  val nativeName: String,
  val isRtl: Boolean = false,
)

object SupportedLanguages {
  val catalog: List<TargetLanguageOption> =
    listOf(
      TargetLanguageOption("en", "English", "English", false),
      TargetLanguageOption("fa", "Persian", "فارسی", true),
      TargetLanguageOption("ar", "Arabic", "العربية", true),
      TargetLanguageOption("es", "Spanish", "Español", false),
      TargetLanguageOption("fr", "French", "Français", false),
      TargetLanguageOption("de", "German", "Deutsch", false),
      TargetLanguageOption("it", "Italian", "Italiano", false),
      TargetLanguageOption("pt", "Portuguese", "Português", false),
      TargetLanguageOption("ru", "Russian", "Русский", false),
      TargetLanguageOption("tr", "Turkish", "Türkçe", false),
      TargetLanguageOption("zh", "Chinese", "中文", false),
      TargetLanguageOption("ja", "Japanese", "日本語", false),
      TargetLanguageOption("ko", "Korean", "한국어", false),
      TargetLanguageOption("hi", "Hindi", "हिन्दी", false),
      TargetLanguageOption("ur", "Urdu", "اردو", true),
      TargetLanguageOption("nl", "Dutch", "Nederlands", false),
      TargetLanguageOption("pl", "Polish", "Polski", false),
      TargetLanguageOption("sv", "Swedish", "Svenska", false),
    )

  fun findByCodeOrName(value: String?): TargetLanguageOption? {
    if (value.isNullOrBlank()) return null
    val normalized = value.trim().lowercase()
    return catalog.firstOrNull {
      it.code.lowercase() == normalized ||
        it.englishName.lowercase() == normalized ||
        it.nativeName.lowercase() == normalized
    }
  }
}

sealed class ValidationResult {
  data class Valid(val cueCount: Int) : ValidationResult()

  data class Invalid(val reasons: List<String>) : ValidationResult()
}
